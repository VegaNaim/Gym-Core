package com.gymcore.app.ui

import android.content.DialogInterface
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.gymcore.app.NutritionViewModel
import com.gymcore.app.R
import com.gymcore.app.data.local.AppDatabase
import com.gymcore.app.data.local.MealGroupEntity
import com.gymcore.app.data.local.MealType
import com.gymcore.app.nutrition.FoodCatalogItem
import com.gymcore.app.nutrition.GemmaTextMealParser
import com.gymcore.app.nutrition.OfflineFoodMatcher
import com.gymcore.app.nutrition.OnDeviceLlmEngine
import com.gymcore.app.nutrition.OnDeviceModelManager
import com.gymcore.app.ui.components.DatePickerAccent
import com.gymcore.app.ui.nutrition.FoodMealGroupOption
import com.gymcore.app.ui.nutrition.FoodScanMacroCalculator
import com.gymcore.app.ui.nutrition.QuickTextMealActions
import com.gymcore.app.ui.nutrition.QuickTextMealComposeHost
import com.gymcore.app.ui.nutrition.QuickTextMealUiState
import com.gymcore.app.ui.nutrition.RoomFoodScanCatalogSource
import com.gymcore.app.util.DateTimeFormatHelper
import com.gymcore.app.utils.GymBottomSheetHelper
import com.gymcore.app.utils.LocaleHelper
import com.gymcore.app.utils.UiHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Optional BottomSheet host for free-text meal logging powered by on-device Gemma 3 1B
 * (`litertlm-android`) strictly grounded in Room `nutrition_foods`.
 */
class QuickTextMealBottomSheet : BottomSheetDialogFragment() {

    private lateinit var nutritionViewModel: NutritionViewModel
    private lateinit var catalogSource: RoomFoodScanCatalogSource

    private var sheetBehavior: BottomSheetBehavior<View>? = null
    private var isContentAtTop: Boolean = true
    private var dragHandleView: View? = null
    private var llmEngine: OnDeviceLlmEngine? = null

    private val workerExecutor = Executors.newSingleThreadExecutor()
    private val searchGeneration = AtomicInteger(0)
    private val uiState = MutableStateFlow(QuickTextMealUiState())

    override fun getTheme(): Int = R.style.ThemeOverlay_GymCore_BottomSheetDialog

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val context = requireContext()
        val dao = AppDatabase.getInstance(context.applicationContext).nutritionFoodDao()
        catalogSource = RoomFoodScanCatalogSource(dao)

        nutritionViewModel = if (parentFragment != null) {
            ViewModelProvider(requireParentFragment())[NutritionViewModel::class.java]
        } else {
            ViewModelProvider(requireActivity())[NutritionViewModel::class.java]
        }

        val composeView = QuickTextMealComposeHost.createComposeView(
            context = context,
            stateFlow = uiState,
            actions = buildActions(),
            onScrollTopChanged = { atTop ->
                isContentAtTop = atTop
                sheetBehavior?.isDraggable = atTop
            }
        )
        val wrapped = GymBottomSheetHelper.wrapComposeWithDragHandle(context, composeView)
        if (wrapped is ViewGroup && wrapped.childCount > 0) {
            dragHandleView = wrapped.getChildAt(0).also { handle ->
                handle.setOnTouchListener { _, event ->
                    when (event.actionMasked) {
                        android.view.MotionEvent.ACTION_DOWN,
                        android.view.MotionEvent.ACTION_MOVE -> {
                            sheetBehavior?.isDraggable = true
                        }
                        android.view.MotionEvent.ACTION_UP,
                        android.view.MotionEvent.ACTION_CANCEL -> {
                            sheetBehavior?.isDraggable = isContentAtTop
                        }
                    }
                    false
                }
            }
        }
        return wrapped
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val context = requireContext()
        val english = LocaleHelper.isEnglish(context)
        val locale = if (english) Locale.US else Locale.forLanguageTag("es-MX")
        val initialDay = arguments?.getLong(ARG_DATE_EPOCH, System.currentTimeMillis())
            ?: System.currentTimeMillis()
        val targetEpoch = DateTimeFormatHelper.mergeDayWithCurrentTime(initialDay)
        val modelManager = OnDeviceModelManager.getInstance(context, english)
        val capability = modelManager.getCapability()

        if (modelManager.isModelReadyOnDisk() && capability.supported) {
            llmEngine = OnDeviceLlmEngine(
                context = context,
                modelFile = modelManager.modelFile,
                capability = capability
            )
        }

        val initialGroups = toMealGroupOptions(nutritionViewModel.mealGroups.value)
        val defaultGroup = defaultMealTypeForCurrentHour().name
        val resolvedGroup = if (initialGroups.any { it.uuid == defaultGroup }) {
            defaultGroup
        } else {
            initialGroups.firstOrNull()?.uuid ?: defaultGroup
        }

        uiState.value = QuickTextMealUiState(
            backendBadge = "Gemma 3 1B · ${capability.recommendedBackend.name}",
            sourceBadge = if (english) "Local nutrition table · Room" else "Tabla nutricional local · Room",
            targetDateEpoch = targetEpoch,
            dateLabel = DateTimeFormatHelper.formatDateOnly(targetEpoch, locale),
            timeLabel = DateTimeFormatHelper.formatTimeOnly(targetEpoch, locale),
            mealGroups = initialGroups,
            selectedMealGroupKey = resolvedGroup,
            english = english
        )

        nutritionViewModel.mealGroups.observe(viewLifecycleOwner) { groups ->
            val opts = toMealGroupOptions(groups)
            uiState.update { cur ->
                val valid = if (opts.any { it.uuid == cur.selectedMealGroupKey }) {
                    cur.selectedMealGroupKey
                } else {
                    opts.firstOrNull()?.uuid ?: cur.selectedMealGroupKey
                }
                cur.copy(mealGroups = opts, selectedMealGroupKey = valid)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        GymBottomSheetHelper.configure(dialog, null)
        val bsd = dialog as? BottomSheetDialog
        val sheet = bsd?.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
        if (sheet != null) {
            sheetBehavior = BottomSheetBehavior.from(sheet).also { behavior ->
                behavior.skipCollapsed = true
                behavior.state = BottomSheetBehavior.STATE_EXPANDED
                behavior.isDraggable = isContentAtTop
            }
        }
    }

    private fun hideKeyboardSoftly() {
        val v = view ?: dialog?.currentFocus ?: return
        v.post {
            try {
                val imm = v.context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE)
                    as? android.view.inputmethod.InputMethodManager
                imm?.hideSoftInputFromWindow(v.windowToken, 0)
                v.clearFocus()
            } catch (_: Exception) {
            }
        }
    }

    override fun onCancel(dialog: DialogInterface) {
        llmEngine?.cancelActiveRequest()
        super.onCancel(dialog)
    }

    override fun onDestroy() {
        super.onDestroy()
        llmEngine?.close()
        llmEngine = null
        workerExecutor.shutdownNow()
    }

    private fun buildActions(): QuickTextMealActions = object : QuickTextMealActions {
        override fun onInputTextChanged(text: String) {
            uiState.update { it.copy(inputText = text, errorMessage = null) }
        }

        override fun onAnalyzeClick() {
            runLocalAnalysis()
        }

        override fun onItemGramsChanged(itemId: String, rawGrams: String) {
            val digits = rawGrams.filter { it.isDigit() }.take(4)
            val grams = digits.toIntOrNull()?.coerceIn(0, GemmaTextMealParser.MAX_GRAMS) ?: 0
            uiState.update { cur ->
                val updated = cur.items.map { item ->
                    if (item.id == itemId) {
                        val macros = FoodScanMacroCalculator.compute(item.catalogItem, grams)
                        item.copy(grams = grams, macros = macros)
                    } else {
                        item
                    }
                }
                cur.copy(items = updated)
            }
        }

        override fun onStartReplaceItem(itemId: String) {
            uiState.update {
                it.copy(replacingItemId = itemId, replaceSearchQuery = "", replaceSearchResults = emptyList())
            }
        }

        override fun onCancelReplace() {
            uiState.update {
                it.copy(replacingItemId = null, replaceSearchQuery = "", replaceSearchResults = emptyList())
            }
        }

        override fun onReplaceSearchChanged(query: String) {
            val trimmed = query.trim()
            val gen = searchGeneration.incrementAndGet()
            uiState.update {
                it.copy(
                    replaceSearchQuery = query,
                    replaceSearchResults = if (trimmed.isEmpty()) emptyList() else it.replaceSearchResults
                )
            }
            if (trimmed.isEmpty()) return
            val normalized = OfflineFoodMatcher.normalize(trimmed)
            if (normalized.isEmpty()) return
            AppDatabase.databaseWriteExecutor.execute {
                val results = try {
                    catalogSource.search(normalized, 10)
                } catch (_: Exception) {
                    emptyList()
                }
                if (searchGeneration.get() == gen) {
                    uiState.update { it.copy(replaceSearchResults = results) }
                }
            }
        }

        override fun onApplyReplacement(itemId: String, replacement: FoodCatalogItem) {
            uiState.update { cur ->
                val updated = cur.items.map { item ->
                    if (item.id == itemId) {
                        val grams = if (item.grams > 0) item.grams else replacement.servingGrams
                        item.copy(
                            catalogItem = replacement,
                            grams = grams,
                            macros = FoodScanMacroCalculator.compute(replacement, grams)
                        )
                    } else {
                        item
                    }
                }
                cur.copy(
                    items = updated,
                    replacingItemId = null,
                    replaceSearchQuery = "",
                    replaceSearchResults = emptyList()
                )
            }
        }

        override fun onRemoveItem(itemId: String) {
            uiState.update { cur ->
                cur.copy(
                    items = cur.items.filterNot { it.id == itemId },
                    replacingItemId = if (cur.replacingItemId == itemId) null else cur.replacingItemId
                )
            }
        }

        override fun onPickDate() {
            if (!isAdded) return
            val english = uiState.value.english
            val locale = if (english) Locale.US else Locale.forLanguageTag("es-MX")
            DateTimeFormatHelper.showDatePicker(
                requireContext(),
                uiState.value.targetDateEpoch,
                DatePickerAccent.NUTRITION
            ) { updated ->
                uiState.update {
                    it.copy(
                        targetDateEpoch = updated,
                        dateLabel = DateTimeFormatHelper.formatDateOnly(updated, locale),
                        timeLabel = DateTimeFormatHelper.formatTimeOnly(updated, locale)
                    )
                }
            }
        }

        override fun onPickTime() {
            if (!isAdded) return
            val english = uiState.value.english
            val locale = if (english) Locale.US else Locale.forLanguageTag("es-MX")
            DateTimeFormatHelper.showTimePicker(
                requireContext(),
                uiState.value.targetDateEpoch,
                DatePickerAccent.NUTRITION
            ) { updated ->
                uiState.update {
                    it.copy(
                        targetDateEpoch = updated,
                        dateLabel = DateTimeFormatHelper.formatDateOnly(updated, locale),
                        timeLabel = DateTimeFormatHelper.formatTimeOnly(updated, locale)
                    )
                }
            }
        }

        override fun onSelectMealGroup(groupKey: String) {
            uiState.update { it.copy(selectedMealGroupKey = groupKey) }
        }

        override fun onConfirmSave() {
            confirmAndSave()
        }
    }

    private fun runLocalAnalysis() {
        val state = uiState.value
        val text = state.inputText.trim()
        if (text.length < 2) return
        val engine = llmEngine
        if (engine == null) {
            uiState.update {
                it.copy(
                    errorMessage = if (state.english) {
                        "Local AI model is not ready. Download it in Account first."
                    } else {
                        "El modelo de IA local no está listo. Descárgalo primero en Cuenta."
                    }
                )
            }
            return
        }

        uiState.update { it.copy(isAnalyzing = true, errorMessage = null) }
        workerExecutor.execute {
            when (val outcome = engine.extractMealDishesJson(text, state.english)) {
                is OnDeviceLlmEngine.LlmOutcome.Success -> {
                    val raw = outcome.rawJsonText
                    android.util.Log.i(
                        "OnDeviceLlmEngine",
                        "Parsing Gemma output for \"$text\" (backend=${outcome.backendUsed}, len=${raw.length}): $raw"
                    )
                    var extracted = GemmaTextMealParser.parseRawJson(raw)
                    var usedCatalogFallback = false
                    if (extracted.isEmpty()) {
                        android.util.Log.w(
                            "OnDeviceLlmEngine",
                            "Parser discarded empty/unparseable output for \"$text\"; trying local catalog fallback."
                        )
                        extracted = GemmaTextMealParser.extractFallbackDishesFromUserText(text, catalogSource)
                        usedCatalogFallback = extracted.isNotEmpty()
                    }
                    var resolved = GemmaTextMealParser.resolveDishes(extracted, catalogSource)
                    if (resolved.none { it.isMatched } && !usedCatalogFallback) {
                        val fallbackDishes = GemmaTextMealParser.extractFallbackDishesFromUserText(text, catalogSource)
                        if (fallbackDishes.isNotEmpty()) {
                            android.util.Log.w(
                                "OnDeviceLlmEngine",
                                "Gemma items had no Room match for \"$text\"; using direct local catalog fallback."
                            )
                            resolved = GemmaTextMealParser.resolveDishes(fallbackDishes, catalogSource)
                            usedCatalogFallback = true
                        }
                    }
                    if (resolved.isEmpty()) {
                        android.util.Log.w(
                            "OnDeviceLlmEngine",
                            "No dishes resolved (Gemma + local fallback empty) for \"$text\"."
                        )
                        uiState.update {
                            it.copy(
                                isAnalyzing = false,
                                backendBadge = "Gemma 3 1B · ${outcome.backendUsed}",
                                errorMessage = if (state.english) {
                                    "No dishes could be extracted. Try describing each food clearly."
                                } else {
                                    "No se pudieron extraer platillos. Intenta describir cada alimento claramente."
                                }
                            )
                        }
                    } else {
                        val badge = if (usedCatalogFallback) {
                            if (state.english) "Local catalog · fallback" else "Catálogo local · respaldo"
                        } else {
                            "Gemma 3 1B · ${outcome.backendUsed}"
                        }
                        uiState.update {
                            it.copy(
                                isAnalyzing = false,
                                backendBadge = badge,
                                items = resolved,
                                errorMessage = null
                            )
                        }
                        hideKeyboardSoftly()
                    }
                }

                is OnDeviceLlmEngine.LlmOutcome.Failure -> {
                    uiState.update {
                        it.copy(
                            isAnalyzing = false,
                            errorMessage = outcome.message
                        )
                    }
                }
            }
        }
    }

    private fun confirmAndSave() {
        if (!isAdded) return
        val state = uiState.value
        val validItems = state.items.filter { it.isMatched }
        if (validItems.isEmpty()) return

        val now = System.currentTimeMillis()
        for (item in validItems) {
            val food = item.catalogItem ?: continue
            val loggedName = "${food.getLocalizedName(state.english)} (${item.grams} g)"
            nutritionViewModel.addMeal(
                state.selectedMealGroupKey,
                loggedName,
                item.macros.calories.toDouble(),
                item.macros.proteinGrams,
                item.macros.carbsGrams,
                item.macros.fatGrams,
                state.targetDateEpoch,
                ""
            )
            AppDatabase.databaseWriteExecutor.execute {
                try {
                    catalogSource.markUsed(food.id, now)
                } catch (_: Exception) {
                }
            }
        }
        nutritionViewModel.setSelectedDate(state.targetDateEpoch)
        UiHelper.showToast(
            requireContext(),
            if (validItems.size == 1) {
                getString(R.string.food_scan_saved_toast, validItems[0].catalogItem!!.getLocalizedName(state.english))
            } else {
                getString(R.string.food_scan_saved_multi_toast, validItems.size)
            }
        )
        dismiss()
    }

    private fun toMealGroupOptions(groups: List<MealGroupEntity>?): List<FoodMealGroupOption> {
        if (!groups.isNullOrEmpty()) {
            return groups.map { FoodMealGroupOption(uuid = it.uuid, name = it.name) }
        }
        return MealType.values().map { FoodMealGroupOption(uuid = it.name, name = it.label) }
    }

    companion object {
        private const val ARG_DATE_EPOCH = "arg_date_epoch"

        @JvmStatic
        fun newInstance(dateEpochMillis: Long): QuickTextMealBottomSheet =
            QuickTextMealBottomSheet().apply {
                arguments = Bundle().apply {
                    putLong(ARG_DATE_EPOCH, dateEpochMillis)
                }
            }

        private fun defaultMealTypeForCurrentHour(): MealType {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            return when {
                hour < 11 -> MealType.DESAYUNO
                hour < 16 -> MealType.COMIDA
                hour < 19 -> MealType.SNACK
                else -> MealType.CENA
            }
        }
    }
}
