package com.gymcore.app.ui.nutrition

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gymcore.app.nutrition.FoodCatalogItem
import com.gymcore.app.nutrition.FoodCategory
import com.gymcore.app.nutrition.FoodColorProfile
import com.gymcore.app.nutrition.GemmaTextMealParser
import com.gymcore.app.ui.theme.GymCoreTextStyles
import com.gymcore.app.ui.theme.GymCoreTheme
import com.gymcore.app.ui.theme.LocalGymCoreAccents
import com.gymcore.app.ui.theme.SectionTextSelectionScope
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Immutable
data class QuickTextMealUiState(
    val inputText: String = "",
    val isAnalyzing: Boolean = false,
    val backendBadge: String = "",
    val sourceBadge: String = "Tabla nutricional local · Room",
    val items: List<GemmaTextMealParser.ResolvedTextMealItem> = emptyList(),
    val replacingItemId: String? = null,
    val replaceSearchQuery: String = "",
    val replaceSearchResults: List<FoodCatalogItem> = emptyList(),
    val targetDateEpoch: Long = 0L,
    val dateLabel: String = "",
    val timeLabel: String = "",
    val mealGroups: List<FoodMealGroupOption> = emptyList(),
    val selectedMealGroupKey: String = "",
    val errorMessage: String? = null,
    val english: Boolean = false
) {
    val validItemsCount: Int
        get() = items.count { it.isMatched }

    val canConfirmSave: Boolean
        get() = !isAnalyzing && validItemsCount > 0

    val totalCalories: Int
        get() = items.sumOf { it.macros.calories }

    val totalProtein: Double
        get() = items.sumOf { it.macros.proteinGrams }

    val totalCarbs: Double
        get() = items.sumOf { it.macros.carbsGrams }

    val totalFat: Double
        get() = items.sumOf { it.macros.fatGrams }
}

interface QuickTextMealActions {
    fun onInputTextChanged(text: String)
    fun onAnalyzeClick()
    fun onItemGramsChanged(itemId: String, rawGrams: String)
    fun onStartReplaceItem(itemId: String)
    fun onCancelReplace()
    fun onReplaceSearchChanged(query: String)
    fun onApplyReplacement(itemId: String, replacement: FoodCatalogItem)
    fun onRemoveItem(itemId: String)
    fun onPickDate()
    fun onPickTime()
    fun onSelectMealGroup(groupKey: String)
    fun onConfirmSave()
}

object QuickTextMealComposeHost {
    fun createComposeView(
        context: Context,
        stateFlow: StateFlow<QuickTextMealUiState>,
        actions: QuickTextMealActions,
        onScrollTopChanged: (Boolean) -> Unit = {}
    ): ComposeView = ComposeView(context).apply {
        isNestedScrollingEnabled = true
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent {
            GymCoreTheme {
                SectionTextSelectionScope(LocalGymCoreAccents.current.nutrition) {
                    val state by stateFlow.collectAsState()
                    QuickTextMealSheet(
                        state = state,
                        actions = actions,
                        onScrollTopChanged = onScrollTopChanged
                    )
                }
            }
        }
    }
}

@Composable
fun QuickTextMealSheet(
    state: QuickTextMealUiState,
    actions: QuickTextMealActions,
    modifier: Modifier = Modifier,
    onScrollTopChanged: (Boolean) -> Unit = {}
) {
    val cs = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val selectionColors = LocalTextSelectionColors.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val english = state.english

    val scrollState = rememberScrollState()
    val nestedScrollInterop = rememberNestedScrollInteropConnection()
    val density = LocalDensity.current
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    var wasImeVisible by remember { mutableStateOf(false) }

    // Clear focus when IME closes so the green CursorHandle disappears cleanly
    LaunchedEffect(imeBottomPx) {
        val visible = imeBottomPx > 0
        if (wasImeVisible && !visible) {
            focusManager.clearFocus(force = true)
        }
        wasImeVisible = visible
    }

    // Clear focus immediately when the user starts scrolling so CursorHandle never floats over content
    LaunchedEffect(scrollState.isScrollInProgress) {
        if (scrollState.isScrollInProgress) {
            focusManager.clearFocus(force = true)
        }
    }

    // Keep TextFieldValue local so cursor position & selection never jump or reset on recomposition
    var inputFieldValue by remember {
        mutableStateOf(
            TextFieldValue(
                text = state.inputText,
                selection = TextRange(state.inputText.length)
            )
        )
    }
    LaunchedEffect(state.inputText) {
        if (state.inputText != inputFieldValue.text) {
            val clampedOffset = inputFieldValue.selection.end.coerceIn(0, state.inputText.length)
            inputFieldValue = TextFieldValue(
                text = state.inputText,
                selection = TextRange(clampedOffset)
            )
        }
    }

    LaunchedEffect(scrollState) {
        snapshotFlow { scrollState.value == 0 }
            .collect { atTop -> onScrollTopChanged(atTop) }
    }

    // Smoothly dismiss IME when AI results appear so macros and Confirm & save are unobstructed
    LaunchedEffect(state.items.size, state.isAnalyzing) {
        if (!state.isAnalyzing && state.items.isNotEmpty()) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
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
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (english) "Log meal by text (AI)" else "Registrar por texto (IA)",
                style = GymCoreTextStyles.CardTitle.copy(fontSize = 18.sp),
                color = cs.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (state.backendBadge.isNotBlank()) {
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = accents.nutrition.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = state.backendBadge,
                        style = GymCoreTextStyles.CaptionMuted.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp
                        ),
                        color = accents.nutrition,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }

        // Natural language input (stable TextFieldValue preserves cursor when editing in-place)
        OutlinedTextField(
            value = inputFieldValue,
            onValueChange = { next ->
                inputFieldValue = next
                if (next.text != state.inputText) {
                    actions.onInputTextChanged(next.text)
                }
            },
            modifier = Modifier.fillMaxWidth(),
            minLines = 2,
            maxLines = 4,
            placeholder = {
                Text(
                    text = if (english) "Describe what you ate" else "Describe lo que comiste",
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
                selectionColors = selectionColors,
                focusedContainerColor = cs.surfaceVariant.copy(alpha = 0.45f),
                unfocusedContainerColor = cs.surfaceVariant.copy(alpha = 0.35f)
            )
        )

        // Analyze button: clear focus & hide keyboard immediately so CursorHandle vanishes before resize
        Button(
            onClick = {
                focusManager.clearFocus(force = true)
                keyboardController?.hide()
                actions.onAnalyzeClick()
            },
            enabled = !state.isAnalyzing && state.inputText.trim().length >= 2,
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = accents.nutrition,
                contentColor = accents.onNutrition,
                disabledContainerColor = cs.surfaceVariant,
                disabledContentColor = accents.textMuted
            )
        ) {
            if (state.isAnalyzing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = accents.nutrition
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (english) "Analyzing locally…" else "Analizando en dispositivo…",
                    style = GymCoreTextStyles.BodyCompact.copy(fontWeight = FontWeight.SemiBold)
                )
            } else {
                Text(
                    text = if (english) "Analyze with local AI" else "Analizar con IA local",
                    style = GymCoreTextStyles.SectionTitle
                )
            }
        }

        if (!state.errorMessage.isNullOrBlank()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = cs.error.copy(alpha = 0.10f)
            ) {
                Text(
                    text = state.errorMessage,
                    style = GymCoreTextStyles.BodyCompact,
                    color = cs.error,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                )
            }
        }

        // Resolved items from Room
        if (state.items.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (english) "Detected dishes" else "Platillos detectados",
                    style = GymCoreTextStyles.SectionTitle,
                    color = cs.onSurface
                )
                Text(
                    text = state.sourceBadge,
                    style = GymCoreTextStyles.CaptionMuted.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = accents.nutrition
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (item in state.items) {
                    ResolvedTextMealCard(
                        item = item,
                        isReplacing = state.replacingItemId == item.id,
                        replaceQuery = state.replaceSearchQuery,
                        replaceResults = state.replaceSearchResults,
                        english = english,
                        onGramsChanged = { actions.onItemGramsChanged(item.id, it) },
                        onStartReplace = { actions.onStartReplaceItem(item.id) },
                        onCancelReplace = actions::onCancelReplace,
                        onReplaceSearchChanged = actions::onReplaceSearchChanged,
                        onApplyReplacement = { actions.onApplyReplacement(item.id, it) },
                        onRemove = { actions.onRemoveItem(item.id) }
                    )
                }
            }

            // Totals + Date/Time + Meal group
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Column {
                            Text(
                                text = "${state.totalCalories} kcal",
                                style = GymCoreTextStyles.DisplayMetric.copy(fontSize = 20.sp, lineHeight = 24.sp),
                                color = accents.nutrition
                            )
                            Text(
                                text = if (english) "Total" else "Total",
                                style = GymCoreTextStyles.CaptionMuted.copy(fontSize = 11.sp),
                                color = accents.textMuted
                            )
                        }
                        Text(
                            text = "P ${fmtMacro(state.totalProtein)} g · C ${fmtMacro(state.totalCarbs)} g · G ${fmtMacro(state.totalFat)} g",
                            style = GymCoreTextStyles.TabularMetric.copy(fontSize = 12.5.sp),
                            color = cs.onSurface
                        )
                    }

                    HorizontalDivider(color = accents.borderSubtle.copy(alpha = 0.6f), thickness = 0.5.dp)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { actions.onPickDate() },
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
                                .clickable { actions.onPickTime() },
                            shape = RoundedCornerShape(10.dp),
                            color = cs.surface
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = state.timeLabel,
                                    style = GymCoreTextStyles.TabularMetric.copy(fontSize = 13.sp),
                                    color = accents.nutrition
                                )
                            }
                        }
                    }

                    if (state.mealGroups.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            for (group in state.mealGroups) {
                                val selected = group.uuid == state.selectedMealGroupKey
                                Surface(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .clickable { actions.onSelectMealGroup(group.uuid) },
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (selected) accents.nutrition else cs.surface
                                ) {
                                    Text(
                                        text = group.name,
                                        style = GymCoreTextStyles.CaptionMuted.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = if (selected) accents.onNutrition else cs.onSurface,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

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
private fun ResolvedTextMealCard(
    item: GemmaTextMealParser.ResolvedTextMealItem,
    isReplacing: Boolean,
    replaceQuery: String,
    replaceResults: List<FoodCatalogItem>,
    english: Boolean,
    onGramsChanged: (String) -> Unit,
    onStartReplace: () -> Unit,
    onCancelReplace: () -> Unit,
    onReplaceSearchChanged: (String) -> Unit,
    onApplyReplacement: (FoodCatalogItem) -> Unit,
    onRemove: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val matched = item.catalogItem

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = cs.surfaceVariant.copy(alpha = 0.38f),
        border = BorderStroke(
            width = 1.dp,
            color = if (matched == null) accents.secondaryOrange.copy(alpha = 0.6f) else accents.borderSubtle
        )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = matched?.getLocalizedName(english) ?: item.rawTerm,
                        style = GymCoreTextStyles.BodyCompact.copy(fontWeight = FontWeight.Bold),
                        color = cs.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (matched == null) {
                        Text(
                            text = if (english) "No match in catalog · 0 kcal" else "Sin coincidencia en catálogo · 0 kcal",
                            style = GymCoreTextStyles.CaptionMuted,
                            color = accents.secondaryOrange
                        )
                    } else {
                        Text(
                            text = "${item.macros.calories} kcal · P ${fmtMacro(item.macros.proteinGrams)} g · C ${fmtMacro(item.macros.carbsGrams)} g · G ${fmtMacro(item.macros.fatGrams)} g",
                            style = GymCoreTextStyles.TabularMetric.copy(fontSize = 12.sp),
                            color = accents.nutrition
                        )
                    }
                }
                if (matched != null) {
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedTextField(
                        value = if (item.grams > 0) item.grams.toString() else "",
                        onValueChange = onGramsChanged,
                        modifier = Modifier.width(86.dp),
                        singleLine = true,
                        suffix = {
                            Text(
                                text = "g",
                                style = GymCoreTextStyles.CaptionMuted,
                                color = accents.textMuted
                            )
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        textStyle = GymCoreTextStyles.TabularMetric.copy(fontSize = 13.sp, color = cs.onSurface),
                        shape = RoundedCornerShape(10.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = accents.nutrition,
                            cursorColor = accents.nutrition,
                            unfocusedBorderColor = accents.borderSubtle
                        )
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = if (isReplacing) onCancelReplace else onStartReplace,
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, accents.borderSubtle),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                ) {
                    Text(
                        text = if (isReplacing) {
                            if (english) "Close search" else "Cerrar búsqueda"
                        } else if (matched == null) {
                            if (english) "Search catalog" else "Buscar en catálogo"
                        } else {
                            if (english) "Change dish" else "Cambiar platillo"
                        },
                        style = GymCoreTextStyles.CaptionMuted.copy(fontWeight = FontWeight.SemiBold),
                        color = accents.nutrition,
                        maxLines = 1
                    )
                }
                OutlinedButton(
                    onClick = onRemove,
                    modifier = Modifier.height(34.dp),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, cs.error.copy(alpha = 0.45f)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                ) {
                    Text(
                        text = if (english) "Remove" else "Quitar",
                        style = GymCoreTextStyles.CaptionMuted.copy(fontWeight = FontWeight.SemiBold),
                        color = cs.error
                    )
                }
            }

            if (isReplacing) {
                OutlinedTextField(
                    value = replaceQuery,
                    onValueChange = onReplaceSearchChanged,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = if (english) "Search local nutrition table" else "Buscar en tabla local",
                            style = GymCoreTextStyles.CaptionMuted,
                            color = accents.textMuted
                        )
                    },
                    textStyle = GymCoreTextStyles.BodyCompact.copy(color = cs.onSurface),
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accents.nutrition,
                        cursorColor = accents.nutrition,
                        unfocusedBorderColor = accents.borderSubtle
                    )
                )
                if (replaceResults.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(cs.surface)
                    ) {
                        replaceResults.forEachIndexed { idx, candidate ->
                            if (idx > 0) {
                                HorizontalDivider(color = accents.borderSubtle.copy(alpha = 0.5f), thickness = 0.5.dp)
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onApplyReplacement(candidate) }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = candidate.getLocalizedName(english),
                                    style = GymCoreTextStyles.CaptionMuted.copy(fontWeight = FontWeight.Medium),
                                    color = cs.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "${candidate.calories} kcal",
                                    style = GymCoreTextStyles.TabularMetric.copy(fontSize = 12.sp),
                                    color = accents.nutrition
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun fmtMacro(value: Double): String {
    if (abs(value - Math.rint(value)) < 0.05) return value.roundToInt().toString()
    return String.format(Locale.US, "%.1f", value)
}

private val previewTextMealItem = GemmaTextMealParser.ResolvedTextMealItem(
    id = "item_0",
    rawTerm = "molletes",
    quantity = 2.0,
    unit = "pieza",
    catalogItem = FoodCatalogItem(
        id = "molletes",
        nameEs = "Molletes con frijoles y queso",
        nameEn = "Bean & cheese molletes",
        category = FoodCategory.MEAL,
        colorProfile = FoodColorProfile.NEUTRAL,
        servingGrams = 220,
        servingEs = "2 piezas",
        servingEn = "2 pieces",
        calories = 410,
        proteinGrams = 18.0,
        carbsGrams = 48.0,
        fatGrams = 15.0,
        labels = listOf("molletes")
    ),
    grams = 220,
    macros = DeterministicMacros(410, 18.0, 48.0, 15.0)
)

private val previewQuickTextState = QuickTextMealUiState(
    inputText = "2 molletes y un café con leche",
    backendBadge = "Gemma 3 1B · GPU",
    items = listOf(previewTextMealItem),
    dateLabel = "26 diciembre 2026",
    timeLabel = "15:20",
    mealGroups = listOf(
        FoodMealGroupOption("DESAYUNO", "Desayuno"),
        FoodMealGroupOption("COMIDA", "Comida")
    ),
    selectedMealGroupKey = "DESAYUNO",
    english = false
)

private val noopQuickTextActions = object : QuickTextMealActions {
    override fun onInputTextChanged(text: String) = Unit
    override fun onAnalyzeClick() = Unit
    override fun onItemGramsChanged(itemId: String, rawGrams: String) = Unit
    override fun onStartReplaceItem(itemId: String) = Unit
    override fun onCancelReplace() = Unit
    override fun onReplaceSearchChanged(query: String) = Unit
    override fun onApplyReplacement(itemId: String, replacement: FoodCatalogItem) = Unit
    override fun onRemoveItem(itemId: String) = Unit
    override fun onPickDate() = Unit
    override fun onPickTime() = Unit
    override fun onSelectMealGroup(groupKey: String) = Unit
    override fun onConfirmSave() = Unit
}

@Preview(name = "QuickTextMeal Light", uiMode = Configuration.UI_MODE_NIGHT_NO, showBackground = true)
@Composable
private fun QuickTextMealLightPreview() {
    GymCoreTheme(darkTheme = false) {
        QuickTextMealSheet(state = previewQuickTextState, actions = noopQuickTextActions)
    }
}

@Preview(name = "QuickTextMeal Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun QuickTextMealDarkPreview() {
    GymCoreTheme(darkTheme = true) {
        QuickTextMealSheet(state = previewQuickTextState, actions = noopQuickTextActions)
    }
}
