package com.gymcore.app.ui.nutrition

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import com.gymcore.app.data.local.AppDatabase
import com.gymcore.app.data.local.NutritionFoodDao
import com.gymcore.app.nutrition.FoodAnalysisResult
import com.gymcore.app.nutrition.FoodCatalogItem
import com.gymcore.app.nutrition.FoodPhotoAnalyzer
import com.gymcore.app.nutrition.FoodVisionEngine
import com.gymcore.app.nutrition.OfflineFoodMatcher
import com.gymcore.app.util.DateTimeFormatHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Abstraction over Room `NutritionFoodDao` so [FoodScanViewModel] can be tested
 * deterministically on JVM without an Android Context.
 */
interface FoodScanCatalogSource {
    fun search(normalizedQuery: String, limit: Int): List<FoodCatalogItem>
    fun getRecent(limit: Int): List<FoodCatalogItem>
    fun markUsed(foodId: String, timestamp: Long)
}

class RoomFoodScanCatalogSource(
    private val dao: NutritionFoodDao
) : FoodScanCatalogSource {
    override fun search(normalizedQuery: String, limit: Int): List<FoodCatalogItem> =
        dao.searchSync(normalizedQuery, limit).map { it.toFoodCatalogItem() }

    override fun getRecent(limit: Int): List<FoodCatalogItem> =
        dao.getRecentSync(limit).map { it.toFoodCatalogItem() }

    override fun markUsed(foodId: String, timestamp: Long) {
        dao.markUsedSync(foodId, timestamp)
    }
}

class FoodScanViewModel(
    private val analyzerFactory: () -> FoodPhotoAnalyzer = { FoodPhotoAnalyzer() },
    private var catalogSource: FoodScanCatalogSource? = null,
    private var ioExecutor: Executor = AppDatabase.databaseWriteExecutor
) : ViewModel() {

    private var analyzer: FoodPhotoAnalyzer? = null
    private val searchGeneration = AtomicInteger(0)

    private val _uiState = MutableStateFlow(FoodScanUiState())
    val uiState: StateFlow<FoodScanUiState> = _uiState.asStateFlow()

    fun attachRoomCatalog(context: Context) {
        if (catalogSource == null) {
            val dao = AppDatabase.getInstance(context.applicationContext).nutritionFoodDao()
            catalogSource = RoomFoodScanCatalogSource(dao)
        }
    }

    fun initialize(
        photoUri: String?,
        targetDateEpoch: Long,
        mealGroups: List<FoodMealGroupOption>,
        selectedMealGroupKey: String,
        mealTags: List<FoodMealTagOption>,
        english: Boolean
    ) {
        val locale = if (english) Locale.US else Locale("es", "MX")
        val resolvedGroup = if (mealGroups.any { it.uuid == selectedMealGroupKey }) {
            selectedMealGroupKey
        } else {
            mealGroups.firstOrNull()?.uuid ?: selectedMealGroupKey
        }
        _uiState.update { current ->
            current.copy(
                photoUri = photoUri,
                phase = if (photoUri.isNullOrBlank()) FoodScanPhase.PICKING else FoodScanPhase.ANALYZING,
                sourceBadgeLabel = if (english) SOURCE_BADGE_EN else SOURCE_BADGE_ES,
                targetDateEpoch = targetDateEpoch,
                dateLabel = DateTimeFormatHelper.formatDateOnly(targetDateEpoch, locale),
                timeLabel = DateTimeFormatHelper.formatTimeOnly(targetDateEpoch, locale),
                mealGroups = mealGroups,
                selectedMealGroupKey = resolvedGroup,
                mealTags = mealTags,
                english = english
            )
        }
        loadRecentFoods()
    }

    fun updateMealGroups(mealGroups: List<FoodMealGroupOption>) {
        if (mealGroups.isEmpty()) return
        _uiState.update { current ->
            val validSelection = if (mealGroups.any { it.uuid == current.selectedMealGroupKey }) {
                current.selectedMealGroupKey
            } else {
                mealGroups.first().uuid
            }
            current.copy(
                mealGroups = mealGroups,
                selectedMealGroupKey = validSelection
            )
        }
    }

    fun startPhotoAnalysis(context: Context, uri: Uri) {
        attachRoomCatalog(context)
        val photoStr = uri.toString()
        val english = _uiState.value.english
        cancelActiveAnalysis()

        _uiState.update { current ->
            current.copy(
                photoUri = photoStr,
                phase = FoodScanPhase.ANALYZING,
                engineBadgeLabel = if (english) ENGINE_CHECKING_EN else ENGINE_CHECKING_ES,
                candidates = emptyList(),
                selectedFood = null,
                grams = 0,
                gramsInputText = "",
                activePreset = null,
                macros = DeterministicMacros.ZERO,
                errorMessage = null
            )
        }

        val currentAnalyzer = getOrCreateAnalyzer()
        currentAnalyzer.analyzePhoto(
            context.applicationContext,
            uri,
            english,
            object : FoodPhotoAnalyzer.Callback {
                override fun onSuccess(result: FoodAnalysisResult) {
                    onAnalysisSuccess(result)
                }

                override fun onError(error: FoodAnalysisResult.FoodAnalysisException) {
                    val msg = error.message?.takeIf { it.isNotBlank() }
                        ?: if (english) "Could not analyze the photo." else "No se pudo analizar la foto."
                    onAnalysisError(msg)
                }
            }
        )
    }

    fun onAnalysisSuccess(result: FoodAnalysisResult) {
        val english = _uiState.value.english
        val engineBadge = formatEngineBadge(result.engineType, english)
        val confidenceByIndex = parseVisualLabelConfidences(result.visualLabels)

        val candidates = buildCandidates(result, confidenceByIndex)
        val matchedPrimary = result.resolvedItems.firstOrNull { it.matched && it.catalogItem != null }

        val shouldTreatAsUncertain =
            !result.isFood ||
                result.isUncertain ||
                (matchedPrimary == null && candidates.isEmpty())

        if (shouldTreatAsUncertain || matchedPrimary == null) {
            _uiState.update { current ->
                current.copy(
                    phase = FoodScanPhase.UNCERTAIN,
                    engineBadgeLabel = engineBadge,
                    candidates = candidates,
                    selectedFood = null,
                    grams = 0,
                    gramsInputText = "",
                    activePreset = null,
                    macros = DeterministicMacros.ZERO,
                    errorMessage = null
                )
            }
            return
        }

        val primaryItem = matchedPrimary.catalogItem!!
        val initialGrams = if (matchedPrimary.estimatedGrams > 0) {
            min(FoodScanMacroCalculator.MAX_GRAMS, matchedPrimary.estimatedGrams)
        } else {
            primaryItem.servingGrams
        }
        val computed = FoodScanMacroCalculator.compute(primaryItem, initialGrams)
        val inferredPreset = FoodScanMacroCalculator.inferPreset(primaryItem.servingGrams, initialGrams)

        _uiState.update { current ->
            current.copy(
                phase = FoodScanPhase.RESULT,
                engineBadgeLabel = engineBadge,
                candidates = candidates,
                selectedFood = primaryItem,
                grams = initialGrams,
                gramsInputText = initialGrams.toString(),
                activePreset = inferredPreset,
                macros = computed,
                errorMessage = null
            )
        }
    }

    fun onAnalysisError(message: String) {
        _uiState.update { current ->
            current.copy(
                phase = FoodScanPhase.ERROR,
                selectedFood = null,
                grams = 0,
                gramsInputText = "",
                activePreset = null,
                macros = DeterministicMacros.ZERO,
                errorMessage = message
            )
        }
    }

    fun selectFood(item: FoodCatalogItem) {
        val initialGrams = if (item.servingGrams > 0) item.servingGrams else 100
        val macros = FoodScanMacroCalculator.compute(item, initialGrams)
        _uiState.update { current ->
            current.copy(
                phase = FoodScanPhase.RESULT,
                selectedFood = item,
                grams = initialGrams,
                gramsInputText = initialGrams.toString(),
                activePreset = PortionPreset.NORMAL,
                macros = macros,
                searchQuery = "",
                searchResults = emptyList(),
                errorMessage = null
            )
        }
    }

    fun selectPreset(preset: PortionPreset) {
        val item = _uiState.value.selectedFood ?: return
        val newGrams = FoodScanMacroCalculator.gramsForPreset(item.servingGrams, preset)
        val macros = FoodScanMacroCalculator.compute(item, newGrams)
        _uiState.update { current ->
            current.copy(
                grams = newGrams,
                gramsInputText = newGrams.toString(),
                activePreset = preset,
                macros = macros
            )
        }
    }

    fun onGramsSliderChanged(newGrams: Int) {
        val item = _uiState.value.selectedFood ?: return
        val clamped = newGrams.coerceIn(1, FoodScanMacroCalculator.MAX_GRAMS)
        val macros = FoodScanMacroCalculator.compute(item, clamped)
        _uiState.update { current ->
            current.copy(
                grams = clamped,
                gramsInputText = clamped.toString(),
                activePreset = FoodScanMacroCalculator.inferPreset(item.servingGrams, clamped),
                macros = macros
            )
        }
    }

    fun onGramsTextChanged(raw: String) {
        val digitsOnly = raw.filter { it.isDigit() }.take(4)
        val parsed = digitsOnly.toIntOrNull()?.coerceIn(0, FoodScanMacroCalculator.MAX_GRAMS) ?: 0
        val item = _uiState.value.selectedFood
        val macros = FoodScanMacroCalculator.compute(item, parsed)
        val preset = item?.let { FoodScanMacroCalculator.inferPreset(it.servingGrams, parsed) }
        _uiState.update { current ->
            current.copy(
                grams = parsed,
                gramsInputText = digitsOnly,
                activePreset = preset,
                macros = macros
            )
        }
    }

    fun onSearchQueryChanged(query: String) {
        val trimmed = query.trim()
        val generation = searchGeneration.incrementAndGet()
        _uiState.update { current ->
            current.copy(
                searchQuery = query,
                searchResults = if (trimmed.isEmpty()) emptyList() else current.searchResults
            )
        }
        if (trimmed.isEmpty()) return

        val source = catalogSource ?: return
        val normalized = OfflineFoodMatcher.normalize(trimmed)
        if (normalized.isEmpty()) {
            _uiState.update { it.copy(searchResults = emptyList()) }
            return
        }
        ioExecutor.execute {
            val matches = try {
                source.search(normalized, MAX_SEARCH_RESULTS)
            } catch (_: Exception) {
                emptyList()
            }
            if (searchGeneration.get() == generation) {
                _uiState.update { it.copy(searchResults = matches) }
            }
        }
    }

    fun loadRecentFoods() {
        val source = catalogSource ?: return
        ioExecutor.execute {
            val recents = try {
                source.getRecent(MAX_RECENT_ITEMS)
            } catch (_: Exception) {
                emptyList()
            }
            _uiState.update { it.copy(recentFoods = recents) }
        }
    }

    fun updateDateTime(epochMillis: Long) {
        val locale = if (_uiState.value.english) Locale.US else Locale("es", "MX")
        _uiState.update { current ->
            current.copy(
                targetDateEpoch = epochMillis,
                dateLabel = DateTimeFormatHelper.formatDateOnly(epochMillis, locale),
                timeLabel = DateTimeFormatHelper.formatTimeOnly(epochMillis, locale)
            )
        }
    }

    fun selectMealGroup(groupKey: String) {
        _uiState.update { it.copy(selectedMealGroupKey = groupKey) }
    }

    fun toggleMealTag(tagKey: String) {
        _uiState.update { current ->
            val next = if (current.selectedMealTagKey == tagKey) "" else tagKey
            current.copy(selectedMealTagKey = next)
        }
    }

    fun markSelectedFoodUsed() {
        val foodId = _uiState.value.selectedFood?.id ?: return
        val source = catalogSource ?: return
        val now = System.currentTimeMillis()
        ioExecutor.execute {
            try {
                source.markUsed(foodId, now)
            } catch (_: Exception) {
            }
        }
    }

    fun setForegroundActive(active: Boolean) {
        analyzer?.setForegroundActive(active)
    }

    fun cancelActiveAnalysis() {
        analyzer?.cancelActiveAnalysis()
    }

    override fun onCleared() {
        super.onCleared()
        analyzer?.close()
        analyzer = null
    }

    private fun getOrCreateAnalyzer(): FoodPhotoAnalyzer {
        val existing = analyzer
        if (existing != null) return existing
        val created = analyzerFactory()
        analyzer = created
        return created
    }

    private fun buildCandidates(
        result: FoodAnalysisResult,
        visualConfidences: List<Int?>
    ): List<FoodCandidateUi> {
        val seenIds = LinkedHashSet<String>()
        val list = ArrayList<FoodCandidateUi>(MAX_CANDIDATES)

        // Include topMatches preserving order and attaching parsed % if available
        result.topMatches.forEachIndexed { idx, item ->
            if (seenIds.add(item.id) && list.size < MAX_CANDIDATES) {
                val pct = visualConfidences.getOrNull(idx)
                    ?: if (idx == 0) {
                        result.resolvedItems.firstOrNull { it.catalogItem?.id == item.id }
                            ?.confidence?.takeIf { it > 0.0 }?.let { (it * 100.0).roundToInt() }
                    } else null
                list.add(FoodCandidateUi(item = item, confidencePercent = pct))
            }
        }

        // Also include any matched resolved items not already in topMatches
        for (resolved in result.resolvedItems) {
            val item = resolved.catalogItem ?: continue
            if (seenIds.add(item.id) && list.size < MAX_CANDIDATES) {
                val pct = resolved.confidence.takeIf { it > 0.0 }?.let { (it * 100.0).roundToInt() }
                list.add(FoodCandidateUi(item = item, confidencePercent = pct))
            }
        }
        return list
    }

    private fun parseVisualLabelConfidences(visualLabels: List<String>): List<Int?> {
        val regex = Regex("\\((\\d{1,3})%\\)$")
        return visualLabels.map { label ->
            regex.find(label.trim())?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(1, 100)
        }
    }

    private fun formatEngineBadge(engineType: FoodVisionEngine.EngineType, english: Boolean): String =
        when (engineType) {
            FoodVisionEngine.EngineType.VECTOR_FOOD_CLASSIFIER ->
                if (english) "Local vector vision" else "Visión vectorial local"
            FoodVisionEngine.EngineType.LITERT_MEXICAN ->
                if (english) "LiteRT (Local AI)" else "LiteRT (IA local)"
            FoodVisionEngine.EngineType.GEMINI_NANO ->
                if (english) "Local AI" else "IA local"
            FoodVisionEngine.EngineType.LABELING_HSV ->
                if (english) "Standard vision (Offline)" else "Visión estándar (Offline)"
        }

    companion object {
        private const val MAX_CANDIDATES = 5
        private const val MAX_SEARCH_RESULTS = 12
        private const val MAX_RECENT_ITEMS = 6
        private const val SOURCE_BADGE_ES = "Tabla nutricional local · Room"
        private const val SOURCE_BADGE_EN = "Local nutrition table · Room"
        private const val ENGINE_CHECKING_ES = "Analizando en dispositivo…"
        private const val ENGINE_CHECKING_EN = "Analyzing on device…"
    }
}
