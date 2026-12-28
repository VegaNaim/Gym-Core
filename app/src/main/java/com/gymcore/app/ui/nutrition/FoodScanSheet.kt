package com.gymcore.app.ui.nutrition

import android.content.Context
import android.content.res.Configuration
import android.net.Uri
import android.widget.ImageView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.bitmap.CenterCrop
import com.gymcore.app.nutrition.FoodCatalogItem
import com.gymcore.app.nutrition.FoodCategory
import com.gymcore.app.nutrition.FoodColorProfile
import com.gymcore.app.ui.theme.GymCoreTextStyles
import com.gymcore.app.ui.theme.GymCoreTheme
import com.gymcore.app.ui.theme.LocalGymCoreAccents
import com.gymcore.app.ui.theme.SectionTextSelectionScope
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

interface FoodScanActions {
    fun onChangePhoto()
    fun onRescan()
    fun onSelectFood(item: FoodCatalogItem)
    fun onSearchQueryChanged(query: String)
    fun onSelectPreset(preset: PortionPreset)
    fun onGramsSliderChanged(grams: Int)
    fun onGramsTextChanged(text: String)
    fun onPickDate()
    fun onPickTime()
    fun onSelectMealGroup(groupKey: String)
    fun onToggleMealTag(tagKey: String)
    fun onConfirmSave()
}

object FoodScanComposeHost {
    fun createComposeView(
        context: Context,
        stateFlow: StateFlow<FoodScanUiState>,
        actions: FoodScanActions,
        onScrollTopChanged: (Boolean) -> Unit = {}
    ): ComposeView = ComposeView(context).apply {
        isNestedScrollingEnabled = true
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent {
            GymCoreTheme {
                SectionTextSelectionScope(LocalGymCoreAccents.current.nutrition) {
                    val state by stateFlow.collectAsState()
                    FoodScanSheet(
                        state = state,
                        actions = actions,
                        onScrollTopChanged = onScrollTopChanged
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FoodScanSheet(
    state: FoodScanUiState,
    actions: FoodScanActions,
    modifier: Modifier = Modifier,
    onScrollTopChanged: (Boolean) -> Unit = {}
) {
    val accents = LocalGymCoreAccents.current
    val cs = MaterialTheme.colorScheme
    val english = state.english
    val searchFocusRequester = remember { FocusRequester() }
    val scrollState = rememberScrollState()
    val nestedScrollInterop = rememberNestedScrollInteropConnection()
    val focusManager = LocalFocusManager.current
    val density = LocalDensity.current
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    var wasImeVisible by remember { mutableStateOf(false) }

    LaunchedEffect(imeBottomPx) {
        val visible = imeBottomPx > 0
        if (wasImeVisible && !visible) {
            focusManager.clearFocus(force = true)
        }
        wasImeVisible = visible
    }

    LaunchedEffect(scrollState.isScrollInProgress) {
        if (scrollState.isScrollInProgress) {
            focusManager.clearFocus(force = true)
        }
    }

    LaunchedEffect(scrollState) {
        snapshotFlow { scrollState.value == 0 }
            .collect { atTop -> onScrollTopChanged(atTop) }
    }

    LaunchedEffect(state.phase) {
        if (state.phase == FoodScanPhase.UNCERTAIN) {
            try {
                searchFocusRequester.requestFocus()
            } catch (_: Exception) {
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(cs.surface)
            .navigationBarsPadding()
            .nestedScroll(nestedScrollInterop)
            .verticalScroll(scrollState)
            .padding(horizontal = 20.dp)
            .padding(top = 4.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Header + Engine badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (english) "Nutrition scanner" else "Escáner nutricional",
                style = GymCoreTextStyles.CardTitle.copy(fontSize = 18.sp),
                color = cs.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (state.engineBadgeLabel.isNotBlank()) {
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = accents.nutrition.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = state.engineBadgeLabel,
                        style = GymCoreTextStyles.CaptionMuted.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp
                        ),
                        color = accents.nutrition,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }

        // 2. Photo preview + Change photo / Rescan actions
        PhotoPreviewRow(
            photoUri = state.photoUri,
            isAnalyzing = state.phase == FoodScanPhase.ANALYZING,
            english = english,
            onChangePhoto = actions::onChangePhoto,
            onRescan = actions::onRescan
        )

        // 3. Phase banner (Analyzing / Error / Uncertain)
        when (state.phase) {
            FoodScanPhase.ANALYZING -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.5.dp,
                        color = accents.nutrition
                    )
                    Column {
                        Text(
                            text = if (english) "Identifying dish on device…" else "Identificando platillo en tu dispositivo…",
                            style = GymCoreTextStyles.BodyCompact.copy(fontWeight = FontWeight.SemiBold),
                            color = cs.onSurface
                        )
                        Text(
                            text = if (english) "100% local · no internet required" else "100 % local · sin internet",
                            style = GymCoreTextStyles.CaptionMuted,
                            color = accents.textMuted
                        )
                    }
                }
            }

            FoodScanPhase.ERROR -> {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = cs.error.copy(alpha = 0.10f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = state.errorMessage
                                ?: if (english) "Could not analyze photo. Search the catalog below."
                                else "No se pudo analizar la foto. Busca el platillo abajo.",
                            style = GymCoreTextStyles.BodyCompact,
                            color = cs.error,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (english) "Retry" else "Reintentar",
                            style = GymCoreTextStyles.BodyCompact.copy(fontWeight = FontWeight.Bold),
                            color = accents.nutrition,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { actions.onRescan() }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            FoodScanPhase.UNCERTAIN -> {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = accents.secondaryOrange.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = if (english) {
                            "Not sure what dish this is — choose or search below"
                        } else {
                            "No estoy seguro — elige o busca el platillo"
                        },
                        style = GymCoreTextStyles.BodyCompact.copy(fontWeight = FontWeight.SemiBold),
                        color = accents.secondaryOrange,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)
                    )
                }
            }

            else -> Unit
        }

        // 4. Dish confirmation (Candidates + Live Room Search + Recents)
        if (state.phase != FoodScanPhase.ANALYZING) {
            if (state.candidates.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (english) "Suggested dishes" else "Candidatos detectados",
                        style = GymCoreTextStyles.SectionTitle,
                        color = cs.onSurface
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        for (candidate in state.candidates) {
                            val selected = state.selectedFood?.id == candidate.item.id
                            val baseName = candidate.item.getLocalizedName(english)
                            val label = if (candidate.confidencePercent != null) {
                                "$baseName · ${candidate.confidencePercent}%"
                            } else {
                                baseName
                            }
                            NutritionSelectableChip(
                                text = label,
                                selected = selected,
                                onClick = { actions.onSelectFood(candidate.item) }
                            )
                        }
                    }
                }
            }

            // Room live catalog search
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (english) "Search catalog" else "Buscar en catálogo",
                    style = GymCoreTextStyles.SectionTitle,
                    color = cs.onSurface
                )
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = actions::onSearchQueryChanged,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(searchFocusRequester),
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = if (english) "Search local nutrition table" else "Buscar platillo en tabla local",
                            style = GymCoreTextStyles.BodyCompact,
                            color = accents.textMuted
                        )
                    },
                    textStyle = GymCoreTextStyles.BodyCompact.copy(color = cs.onSurface),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accents.nutrition,
                        unfocusedBorderColor = accents.borderSubtle,
                        cursorColor = accents.nutrition,
                        focusedContainerColor = cs.surfaceVariant.copy(alpha = 0.45f),
                        unfocusedContainerColor = cs.surfaceVariant.copy(alpha = 0.35f)
                    )
                )

                if (state.searchQuery.isNotBlank()) {
                    if (state.searchResults.isEmpty()) {
                        Text(
                            text = if (english) "No matching dishes in local table." else "Sin coincidencias en la tabla local.",
                            style = GymCoreTextStyles.CaptionMuted,
                            color = accents.textMuted,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(cs.surfaceVariant.copy(alpha = 0.35f))
                        ) {
                            state.searchResults.forEachIndexed { idx, item ->
                                if (idx > 0) {
                                    HorizontalDivider(
                                        color = accents.borderSubtle.copy(alpha = 0.55f),
                                        thickness = 0.5.dp
                                    )
                                }
                                SearchResultRow(
                                    item = item,
                                    english = english,
                                    selected = state.selectedFood?.id == item.id,
                                    onClick = { actions.onSelectFood(item) }
                                )
                            }
                        }
                    }
                } else if (state.recentFoods.isNotEmpty()) {
                    Text(
                        text = if (english) "Recent" else "Recientes",
                        style = GymCoreTextStyles.CaptionMuted.copy(fontWeight = FontWeight.SemiBold),
                        color = accents.textMuted
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        for (recent in state.recentFoods) {
                            NutritionSelectableChip(
                                text = recent.getLocalizedName(english),
                                selected = state.selectedFood?.id == recent.id,
                                onClick = { actions.onSelectFood(recent) }
                            )
                        }
                    }
                }
            }

            // 5. Portion selector (only when a real Room dish is selected)
            val selected = state.selectedFood
            if (selected != null) {
                PortionSection(
                    selectedFood = selected,
                    grams = state.grams,
                    gramsInputText = state.gramsInputText,
                    activePreset = state.activePreset,
                    english = english,
                    onSelectPreset = actions::onSelectPreset,
                    onGramsSliderChanged = actions::onGramsSliderChanged,
                    onGramsTextChanged = actions::onGramsTextChanged
                )
            }

            // 6. Deterministic Macro Summary + Traceability + Date/Time + Meal Group + Tag
            MacroSummarySection(
                state = state,
                english = english,
                onPickDate = actions::onPickDate,
                onPickTime = actions::onPickTime,
                onSelectMealGroup = actions::onSelectMealGroup,
                onToggleMealTag = actions::onToggleMealTag
            )

            // 7. Confirm & Save CTA
            Button(
                onClick = actions::onConfirmSave,
                enabled = state.canConfirmSave,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accents.nutrition,
                    contentColor = accents.onNutrition,
                    disabledContainerColor = cs.surfaceVariant,
                    disabledContentColor = accents.textMuted
                )
            ) {
                Text(
                    text = if (english) "Confirm and save" else "Confirmar y guardar",
                    style = GymCoreTextStyles.SectionTitle.copy(fontSize = 15.sp)
                )
            }
        }
    }
}

@Composable
private fun PhotoPreviewRow(
    photoUri: String?,
    isAnalyzing: Boolean,
    english: Boolean,
    onChangePhoto: () -> Unit,
    onRescan: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val inPreview = LocalInspectionMode.current

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(84.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(cs.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            if (!photoUri.isNullOrBlank() && !inPreview) {
                AndroidView(
                    modifier = Modifier.size(84.dp),
                    factory = { ctx ->
                        ImageView(ctx).apply {
                            scaleType = ImageView.ScaleType.CENTER_CROP
                        }
                    },
                    update = { iv ->
                        Glide.with(iv)
                            .load(Uri.parse(photoUri))
                            .transform(CenterCrop())
                            .into(iv)
                    }
                )
            } else {
                Text(
                    text = if (english) "Photo" else "Foto",
                    style = GymCoreTextStyles.CaptionMuted,
                    color = accents.textMuted
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onChangePhoto,
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, accents.borderSubtle),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                ) {
                    Text(
                        text = if (english) "Change photo" else "Cambiar foto",
                        style = GymCoreTextStyles.CaptionMuted.copy(fontWeight = FontWeight.SemiBold),
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = onRescan,
                    enabled = !isAnalyzing && !photoUri.isNullOrBlank(),
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, accents.borderSubtle),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                ) {
                    Text(
                        text = if (english) "Rescan" else "Reescanear",
                        style = GymCoreTextStyles.CaptionMuted.copy(fontWeight = FontWeight.SemiBold),
                        color = accents.nutrition,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun PortionSection(
    selectedFood: FoodCatalogItem,
    grams: Int,
    gramsInputText: String,
    activePreset: PortionPreset?,
    english: Boolean,
    onSelectPreset: (PortionPreset) -> Unit,
    onGramsSliderChanged: (Int) -> Unit,
    onGramsTextChanged: (String) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val maxSlider = max(600, selectedFood.servingGrams * 3).coerceAtMost(1500)
    val sliderVal = grams.coerceIn(10, maxSlider).toFloat()

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (english) "Portion size" else "Porción",
                style = GymCoreTextStyles.SectionTitle,
                color = cs.onSurface
            )
            Text(
                text = formatServingWithoutDuplicateGrams(selectedFood.getLocalizedServing(english), selectedFood.servingGrams),
                style = GymCoreTextStyles.CaptionMuted.copy(fontFeatureSettings = "tnum"),
                color = accents.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val presets = listOf(
                PortionPreset.SMALL to (if (english) "Small 0.7×" else "Pequeña 0.7×"),
                PortionPreset.NORMAL to (if (english) "Regular 1.0×" else "Normal 1.0×"),
                PortionPreset.LARGE to (if (english) "Large 1.4×" else "Grande 1.4×")
            )
            for ((preset, label) in presets) {
                val active = activePreset == preset
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelectPreset(preset) },
                    shape = RoundedCornerShape(12.dp),
                    color = if (active) accents.nutrition else cs.surfaceVariant.copy(alpha = 0.5f)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = label,
                            style = GymCoreTextStyles.CaptionMuted.copy(
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                fontFeatureSettings = "tnum"
                            ),
                            color = if (active) accents.onNutrition else cs.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Slider(
                value = sliderVal,
                onValueChange = { onGramsSliderChanged(it.roundToInt()) },
                valueRange = 10f..maxSlider.toFloat(),
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(
                    thumbColor = accents.nutrition,
                    activeTrackColor = accents.nutrition,
                    inactiveTrackColor = cs.surfaceVariant
                )
            )
            OutlinedTextField(
                value = gramsInputText,
                onValueChange = onGramsTextChanged,
                modifier = Modifier.width(96.dp),
                singleLine = true,
                suffix = {
                    Text(
                        text = "g",
                        style = GymCoreTextStyles.CaptionMuted,
                        color = accents.textMuted
                    )
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                textStyle = GymCoreTextStyles.TabularMetric.copy(color = cs.onSurface),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = accents.nutrition,
                    unfocusedBorderColor = accents.borderSubtle,
                    cursorColor = accents.nutrition
                )
            )
        }
    }
}

@Composable
private fun MacroSummarySection(
    state: FoodScanUiState,
    english: Boolean,
    onPickDate: () -> Unit,
    onPickTime: () -> Unit,
    onSelectMealGroup: (String) -> Unit,
    onToggleMealTag: (String) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val selected = state.selectedFood

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = cs.surfaceVariant.copy(alpha = 0.42f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Dish title + Room traceability badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = selected?.getLocalizedName(english)
                        ?: if (english) "Select a dish to calculate macros" else "Selecciona un platillo para calcular macros",
                    style = GymCoreTextStyles.CardTitle.copy(fontSize = 15.sp),
                    color = if (selected != null) cs.onSurface else accents.textMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            if (state.sourceBadgeLabel.isNotBlank()) {
                Text(
                    text = state.sourceBadgeLabel,
                    style = GymCoreTextStyles.CaptionMuted.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = accents.nutrition
                )
            }

            // Macros grid (tabular numbers)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                MacroMetricColumn(
                    value = "${state.macros.calories}",
                    unit = "kcal",
                    label = if (english) "Calories" else "Calorías",
                    valueColor = accents.nutrition,
                    large = true
                )
                MacroMetricColumn(
                    value = "${formatMacro(state.macros.proteinGrams)} g",
                    unit = null,
                    label = if (english) "Protein" else "Proteína",
                    valueColor = cs.onSurface,
                    large = false
                )
                MacroMetricColumn(
                    value = "${formatMacro(state.macros.carbsGrams)} g",
                    unit = null,
                    label = if (english) "Carbs" else "Carbos",
                    valueColor = cs.onSurface,
                    large = false
                )
                MacroMetricColumn(
                    value = "${formatMacro(state.macros.fatGrams)} g",
                    unit = null,
                    label = if (english) "Fat" else "Grasas",
                    valueColor = cs.onSurface,
                    large = false
                )
            }

            HorizontalDivider(
                color = accents.borderSubtle.copy(alpha = 0.6f),
                thickness = 0.5.dp
            )

            // Date & Time row (only controls with haptics, via DateTimeFormatHelper)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onPickDate() },
                    shape = RoundedCornerShape(10.dp),
                    color = cs.surface
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = state.dateLabel,
                            style = GymCoreTextStyles.CaptionMuted.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = cs.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                    }
                }
                Surface(
                    modifier = Modifier
                        .width(92.dp)
                        .height(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onPickTime() },
                    shape = RoundedCornerShape(10.dp),
                    color = cs.surface
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = state.timeLabel,
                            style = GymCoreTextStyles.TabularMetric.copy(fontSize = 13.sp),
                            color = accents.nutrition,
                            maxLines = 1
                        )
                    }
                }
            }

            // Meal groups
            if (state.mealGroups.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (group in state.mealGroups) {
                        NutritionSelectableChip(
                            text = group.name,
                            selected = group.uuid == state.selectedMealGroupKey,
                            onClick = { onSelectMealGroup(group.uuid) }
                        )
                    }
                }
            }

            // Optional meal tags
            if (state.mealTags.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (tag in state.mealTags) {
                        NutritionSelectableChip(
                            text = tag.label,
                            selected = tag.key == state.selectedMealTagKey,
                            onClick = { onToggleMealTag(tag.key) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MacroMetricColumn(
    value: String,
    unit: String?,
    label: String,
    valueColor: Color,
    large: Boolean
) {
    val accents = LocalGymCoreAccents.current
    Column(horizontalAlignment = Alignment.Start) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                style = if (large) {
                    GymCoreTextStyles.DisplayMetric.copy(fontSize = 22.sp, lineHeight = 26.sp)
                } else {
                    GymCoreTextStyles.TabularMetric
                },
                color = valueColor
            )
            if (unit != null) {
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = unit,
                    style = GymCoreTextStyles.CaptionMuted,
                    color = accents.textMuted
                )
            }
        }
        Text(
            text = label,
            style = GymCoreTextStyles.CaptionMuted.copy(fontSize = 11.sp),
            color = accents.textMuted
        )
    }
}

@Composable
private fun SearchResultRow(
    item: FoodCatalogItem,
    english: Boolean,
    selected: Boolean,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.getLocalizedName(english),
                style = GymCoreTextStyles.BodyCompact.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (selected) accents.nutrition else cs.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = formatServingRowMeta(item.getLocalizedServing(english), item.servingGrams),
                style = GymCoreTextStyles.CaptionMuted.copy(fontFeatureSettings = "tnum"),
                color = accents.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = "${item.calories} kcal",
            style = GymCoreTextStyles.TabularMetric.copy(fontSize = 13.sp),
            color = accents.nutrition
        )
    }
}

@Composable
private fun NutritionSelectableChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(999.dp),
        color = if (selected) accents.nutrition else cs.surfaceVariant.copy(alpha = 0.55f)
    ) {
        Text(
            text = text,
            style = GymCoreTextStyles.CaptionMuted.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                fontFeatureSettings = "tnum"
            ),
            color = if (selected) accents.onNutrition else cs.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        )
    }
}

private fun formatMacro(value: Double): String {
    if (abs(value - Math.rint(value)) < 0.05) {
        return value.roundToInt().toString()
    }
    return String.format(Locale.US, "%.1f", value)
}

private val GRAMS_PAREN_REGEX = Regex("\\(\\s*\\d+\\s*(?:g|gr|ml)\\s*\\)", RegexOption.IGNORE_CASE)

internal fun formatServingWithoutDuplicateGrams(serving: String, grams: Int): String {
    val clean = serving.trim()
    if (clean.isEmpty()) return if (grams > 0) "$grams g" else ""
    if (grams <= 0) return clean
    return if (GRAMS_PAREN_REGEX.containsMatchIn(clean)) {
        GRAMS_PAREN_REGEX.replace(clean, "($grams g)")
    } else {
        "$clean ($grams g)"
    }
}

internal fun formatServingRowMeta(serving: String, grams: Int): String {
    val clean = serving.trim()
    if (clean.isEmpty()) return if (grams > 0) "$grams g" else ""
    if (grams <= 0) return clean
    return if (GRAMS_PAREN_REGEX.containsMatchIn(clean)) {
        clean
    } else {
        "$clean · $grams g"
    }
}

private val previewSampleFood = FoodCatalogItem(
    id = "tacos_al_pastor",
    nameEs = "Tacos al pastor",
    nameEn = "Al pastor tacos",
    category = FoodCategory.MEAL,
    colorProfile = FoodColorProfile.NEUTRAL,
    servingGrams = 180,
    servingEs = "3 tacos",
    servingEn = "3 tacos",
    calories = 420,
    proteinGrams = 24.0,
    carbsGrams = 36.0,
    fatGrams = 19.0,
    labels = listOf("tacos al pastor")
)

private val previewSampleFood2 = FoodCatalogItem(
    id = "chilaquiles_verdes_pollo",
    nameEs = "Chilaquiles verdes con pollo",
    nameEn = "Green chilaquiles with chicken",
    category = FoodCategory.MEAL,
    colorProfile = FoodColorProfile.NEUTRAL,
    servingGrams = 260,
    servingEs = "1 plato",
    servingEn = "1 plate",
    calories = 460,
    proteinGrams = 28.0,
    carbsGrams = 42.0,
    fatGrams = 19.0,
    labels = listOf("chilaquiles")
)

private val previewSampleState = FoodScanUiState(
    photoUri = null,
    phase = FoodScanPhase.RESULT,
    engineBadgeLabel = "LiteRT (IA local)",
    sourceBadgeLabel = "Tabla nutricional local · Room",
    candidates = listOf(
        FoodCandidateUi(previewSampleFood, 84),
        FoodCandidateUi(previewSampleFood2, 11)
    ),
    selectedFood = previewSampleFood,
    grams = 180,
    gramsInputText = "180",
    activePreset = PortionPreset.NORMAL,
    macros = DeterministicMacros(420, 24.0, 36.0, 19.0),
    dateLabel = "26 diciembre 2026",
    timeLabel = "15:10",
    mealGroups = listOf(
        FoodMealGroupOption("DESAYUNO", "Desayuno"),
        FoodMealGroupOption("COMIDA", "Comida"),
        FoodMealGroupOption("CENA", "Cena")
    ),
    selectedMealGroupKey = "COMIDA",
    mealTags = listOf(
        FoodMealTagOption("PRE_WORKOUT", "Pre-entreno"),
        FoodMealTagOption("POST_WORKOUT", "Post-entreno")
    ),
    english = false
)

private val noopFoodScanActions = object : FoodScanActions {
    override fun onChangePhoto() = Unit
    override fun onRescan() = Unit
    override fun onSelectFood(item: FoodCatalogItem) = Unit
    override fun onSearchQueryChanged(query: String) = Unit
    override fun onSelectPreset(preset: PortionPreset) = Unit
    override fun onGramsSliderChanged(grams: Int) = Unit
    override fun onGramsTextChanged(text: String) = Unit
    override fun onPickDate() = Unit
    override fun onPickTime() = Unit
    override fun onSelectMealGroup(groupKey: String) = Unit
    override fun onToggleMealTag(tagKey: String) = Unit
    override fun onConfirmSave() = Unit
}

@Preview(name = "FoodScan Light", uiMode = Configuration.UI_MODE_NIGHT_NO, showBackground = true)
@Composable
private fun FoodScanSheetLightPreview() {
    GymCoreTheme(darkTheme = false) {
        FoodScanSheet(state = previewSampleState, actions = noopFoodScanActions)
    }
}

@Preview(name = "FoodScan Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun FoodScanSheetDarkPreview() {
    GymCoreTheme(darkTheme = true) {
        FoodScanSheet(state = previewSampleState, actions = noopFoodScanActions)
    }
}
