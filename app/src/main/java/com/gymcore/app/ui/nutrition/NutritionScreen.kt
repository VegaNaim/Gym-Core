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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.LiveData
import com.gymcore.app.R
import com.gymcore.app.ui.theme.GymCoreTextStyles
import com.gymcore.app.ui.theme.GymCoreTheme
import com.gymcore.app.ui.theme.LocalGymCoreAccents

data class TagFilterUi(
    val key: String,
    val label: String,
    val selected: Boolean
)

data class MealEntryUi(
    val id: Long,
    val groupUuid: String,
    val foodName: String,
    val dateTimeText: String,
    val tagLabel: String,
    val macrosText: String
)

data class MealGroupUi(
    val uuid: String,
    val id: Long,
    val title: String,
    val isCustomEditable: Boolean,
    val meals: List<MealEntryUi>
)

data class NutritionUiState(
    val selectedDateLabel: String = "",
    val caloriesHeadline: String = "0",
    val caloriesGoalCaption: String = "",
    val caloriesProgress: Float = 0f,
    val proteinLabel: String = "",
    val proteinProgress: Float = 0f,
    val carbsLabel: String = "",
    val carbsProgress: Float = 0f,
    val fatLabel: String = "",
    val fatProgress: Float = 0f,
    val isDayEmpty: Boolean = true,
    val isTagFiltered: Boolean = false,
    val tagFilters: List<TagFilterUi> = emptyList(),
    val groups: List<MealGroupUi> = emptyList()
)

interface NutritionActions {
    fun onPreviousDay()
    fun onNextDay()
    fun onPickDate()
    fun onToday()
    fun onYesterday()
    fun onEditGoals()
    fun onOpenWeeklyPlan()
    fun onShareDay()
    fun onQuickAddMeal()
    fun onScanMeal()
    fun onCreateGroup()
    fun onSelectTagFilter(tagKey: String)
    fun onAddMealToGroup(groupUuid: String)
    fun onRenameGroup(groupUuid: String)
    fun onDeleteGroup(groupUuid: String)
    fun onEditMeal(mealId: Long, groupUuid: String)
    fun onDeleteMeal(mealId: Long)
}

object NutritionComposeHost {
    @JvmStatic
    fun createComposeView(
        context: Context,
        stateLiveData: LiveData<NutritionUiState>,
        actions: NutritionActions
    ): ComposeView {
        return ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                GymCoreTheme {
                    val state by stateLiveData.observeAsState(
                        initial = stateLiveData.value ?: NutritionUiState()
                    )
                    NutritionScreen(state = state, actions = actions)
                }
            }
        }
    }
}

@Composable
fun NutritionScreen(
    state: NutritionUiState,
    actions: NutritionActions,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background),
        contentPadding = PaddingValues(start = 18.dp, top = 14.dp, end = 18.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Title & top actions (Goals, Weekly Plan, Share)
        item(key = "header") {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.nutrition_title),
                    modifier = Modifier.fillMaxWidth(),
                    style = GymCoreTextStyles.DisplayMetric.copy(fontSize = 23.sp),
                    color = colors.onBackground,
                    textAlign = TextAlign.Center
                )

                // Date navigation row (<  Today / Date  >)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = actions::onPreviousDay,
                        modifier = Modifier
                            .width(44.dp)
                            .height(42.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, colors.outlineVariant),
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Text(
                            text = "<",
                            style = GymCoreTextStyles.CardTitle,
                            color = colors.onSurface
                        )
                    }

                    Text(
                        text = state.selectedDateLabel.ifBlank { stringResource(R.string.nutrition_today) },
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { actions.onPickDate() }
                            .padding(vertical = 8.dp),
                        style = GymCoreTextStyles.CardTitle,
                        color = colors.onBackground,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    OutlinedButton(
                        onClick = actions::onNextDay,
                        modifier = Modifier
                            .width(44.dp)
                            .height(42.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, colors.outlineVariant),
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Text(
                            text = ">",
                            style = GymCoreTextStyles.CardTitle,
                            color = colors.onSurface
                        )
                    }
                }

                // Secondary controls: Goals, Weekly Plan, Share
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NutritionCompactButton(
                        text = stringResource(R.string.nutrition_goals_btn),
                        onClick = actions::onEditGoals,
                        modifier = Modifier.weight(1f)
                    )
                    NutritionCompactButton(
                        text = stringResource(R.string.weekly_plan_open_btn),
                        onClick = actions::onOpenWeeklyPlan,
                        accentColor = accents.nutrition,
                        modifier = Modifier.weight(1.3f)
                    )
                    NutritionCompactButton(
                        text = stringResource(R.string.cd_share),
                        onClick = actions::onShareDay,
                        modifier = Modifier.weight(0.9f)
                    )
                }
            }
        }

        // Hero Daily Summary Card (20dp radius)
        item(key = "hero_summary") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, accents.borderSubtle),
                shadowElevation = 2.dp
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.nutrition_daily_summary),
                                style = GymCoreTextStyles.CaptionMuted.copy(fontWeight = FontWeight.Bold),
                                color = accents.nutrition
                            )
                            Text(
                                text = state.caloriesHeadline,
                                style = GymCoreTextStyles.DisplayMetric,
                                color = colors.onSurface
                            )
                        }
                        if (state.caloriesGoalCaption.isNotBlank()) {
                            Text(
                                text = state.caloriesGoalCaption,
                                style = GymCoreTextStyles.TabularMetric.copy(fontSize = 12.5.sp),
                                color = colors.onSurfaceVariant
                            )
                        }
                    }

                    LinearProgressIndicator(
                        progress = { state.caloriesProgress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(99.dp)),
                        color = accents.nutrition,
                        trackColor = accents.borderSubtle,
                        strokeCap = StrokeCap.Round
                    )

                    MacroProgressBarRow(
                        label = state.proteinLabel,
                        progress = state.proteinProgress,
                        barColor = accents.workout
                    )
                    MacroProgressBarRow(
                        label = state.carbsLabel,
                        progress = state.carbsProgress,
                        barColor = accents.nutrition
                    )
                    MacroProgressBarRow(
                        label = state.fatLabel,
                        progress = state.fatProgress,
                        barColor = accents.pro
                    )
                }
            }
        }

        // Primary Actions Row (Scan + Add Meal + New Group)
        item(key = "actions_row") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = actions::onScanMeal,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accents.nutrition,
                        contentColor = accents.onNutrition
                    )
                ) {
                    Text(
                        text = stringResource(R.string.nutrition_scan_ai_btn),
                        style = GymCoreTextStyles.BodyCompact.copy(
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NutritionCompactButton(
                        text = stringResource(R.string.nutrition_add_meal_quick),
                        onClick = actions::onQuickAddMeal,
                        modifier = Modifier.weight(1f)
                    )
                    NutritionCompactButton(
                        text = stringResource(R.string.meal_group_new_btn),
                        onClick = actions::onCreateGroup,
                        accentColor = accents.nutrition,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Tag Filter Chips
        if (state.tagFilters.isNotEmpty()) {
            item(key = "tag_filters") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    state.tagFilters.forEach { tag ->
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { actions.onSelectTagFilter(tag.key) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (tag.selected) accents.nutrition else colors.surfaceVariant,
                            border = if (tag.selected) null else BorderStroke(1.dp, colors.outlineVariant)
                        ) {
                            Text(
                                text = tag.label,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                style = GymCoreTextStyles.CaptionMuted.copy(
                                    fontWeight = if (tag.selected) FontWeight.Bold else FontWeight.Normal
                                ),
                                color = if (tag.selected) accents.onNutrition else colors.onSurface
                            )
                        }
                    }
                }
            }
        }

        if (state.isDayEmpty) {
            item(key = "empty_day") {
                Text(
                    text = stringResource(R.string.nutrition_empty_day_hint),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    style = GymCoreTextStyles.BodyCompact,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }

        // Meal Groups
        items(items = state.groups, key = { it.uuid }) { group ->
            MealGroupCard(
                group = group,
                isTagFiltered = state.isTagFiltered,
                actions = actions
            )
        }
    }
}

@Composable
private fun MacroProgressBarRow(
    label: String,
    progress: Float,
    barColor: Color
) {
    val colors = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = GymCoreTextStyles.TabularMetric.copy(fontSize = 13.sp),
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(99.dp)),
            color = barColor,
            trackColor = accents.borderSubtle,
            strokeCap = StrokeCap.Round
        )
    }
}

@Composable
private fun MealGroupCard(
    group: MealGroupUi,
    isTagFiltered: Boolean,
    actions: NutritionActions
) {
    val colors = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, accents.borderSubtle),
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = group.title,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                    style = GymCoreTextStyles.CardTitle,
                    color = accents.nutrition,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                OutlinedButton(
                    onClick = { actions.onAddMealToGroup(group.uuid) },
                    modifier = Modifier.height(34.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, colors.outlineVariant),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                ) {
                    Text(
                        text = stringResource(R.string.nutrition_add_food_btn),
                        style = GymCoreTextStyles.CaptionMuted.copy(fontWeight = FontWeight.Bold),
                        color = colors.onSurface
                    )
                }
            }

            if (group.isCustomEditable) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { actions.onRenameGroup(group.uuid) },
                        modifier = Modifier.height(30.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, colors.outlineVariant),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.meal_group_rename_btn),
                            style = GymCoreTextStyles.CaptionMuted.copy(fontSize = 11.5.sp),
                            color = colors.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = { actions.onDeleteGroup(group.uuid) },
                        modifier = Modifier.height(30.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, colors.outlineVariant),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.meal_group_delete_btn),
                            style = GymCoreTextStyles.CaptionMuted.copy(fontSize = 11.5.sp),
                            color = accents.negativeDrop
                        )
                    }
                }
            }

            if (group.meals.isEmpty()) {
                Text(
                    text = stringResource(
                        if (isTagFiltered) R.string.meal_tag_filter_empty
                        else R.string.nutrition_no_meals
                    ),
                    style = GymCoreTextStyles.CaptionMuted,
                    color = accents.textMuted
                )
            } else {
                group.meals.forEachIndexed { idx, meal ->
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = meal.foodName,
                            style = GymCoreTextStyles.BodyCompact.copy(fontWeight = FontWeight.Bold),
                            color = colors.onSurface
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = meal.dateTimeText,
                                style = GymCoreTextStyles.CaptionMuted.copy(fontFeatureSettings = "tnum"),
                                color = accents.textMuted
                            )
                            if (meal.tagLabel.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = accents.nutrition.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        text = meal.tagLabel,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                        style = GymCoreTextStyles.CaptionMuted.copy(
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = accents.nutrition
                                    )
                                }
                            }
                        }
                        Text(
                            text = meal.macrosText,
                            style = GymCoreTextStyles.CaptionMuted.copy(fontFeatureSettings = "tnum"),
                            color = colors.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.End
                        ) {
                            OutlinedButton(
                                onClick = { actions.onEditMeal(meal.id, meal.groupUuid) },
                                modifier = Modifier.height(34.dp),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, colors.outlineVariant),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.common_edit),
                                    style = GymCoreTextStyles.CaptionMuted,
                                    color = colors.onSurface
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = { actions.onDeleteMeal(meal.id) },
                                modifier = Modifier.height(34.dp),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, colors.outlineVariant),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.common_delete),
                                    style = GymCoreTextStyles.CaptionMuted,
                                    color = accents.negativeDrop
                                )
                            }
                        }
                    }
                    if (idx < group.meals.lastIndex) {
                        HorizontalDivider(color = accents.borderSubtle, thickness = 1.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun NutritionCompactButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color? = null
) {
    val colors = MaterialTheme.colorScheme
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(42.dp),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, accentColor ?: colors.outlineVariant),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = colors.surfaceVariant,
            contentColor = accentColor ?: colors.onSurface
        ),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
    ) {
        Text(
            text = text,
            style = GymCoreTextStyles.CaptionMuted.copy(
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private val NoOpNutritionActions = object : NutritionActions {
    override fun onPreviousDay() {}
    override fun onNextDay() {}
    override fun onPickDate() {}
    override fun onToday() {}
    override fun onYesterday() {}
    override fun onEditGoals() {}
    override fun onOpenWeeklyPlan() {}
    override fun onShareDay() {}
    override fun onQuickAddMeal() {}
    override fun onScanMeal() {}
    override fun onCreateGroup() {}
    override fun onSelectTagFilter(tagKey: String) {}
    override fun onAddMealToGroup(groupUuid: String) {}
    override fun onRenameGroup(groupUuid: String) {}
    override fun onDeleteGroup(groupUuid: String) {}
    override fun onEditMeal(mealId: Long, groupUuid: String) {}
    override fun onDeleteMeal(mealId: Long) {}
}

@Preview(name = "Nutrition Light", showBackground = true)
@Composable
private fun NutritionScreenLightPreview() {
    GymCoreTheme(darkTheme = false) {
        NutritionScreen(
            state = sampleNutritionPreviewState(),
            actions = NoOpNutritionActions
        )
    }
}

@Preview(name = "Nutrition Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun NutritionScreenDarkPreview() {
    GymCoreTheme(darkTheme = true) {
        NutritionScreen(
            state = sampleNutritionPreviewState(),
            actions = NoOpNutritionActions
        )
    }
}

private fun sampleNutritionPreviewState() = NutritionUiState(
    selectedDateLabel = "Hoy",
    caloriesHeadline = "1,480 kcal",
    caloriesGoalCaption = "Meta: 2,200 kcal (67%)",
    caloriesProgress = 0.67f,
    proteinLabel = "Proteínas: 122.0 / 160.0 g (76%)",
    proteinProgress = 0.76f,
    carbsLabel = "Carbohidratos: 145.0 / 230.0 g (63%)",
    carbsProgress = 0.63f,
    fatLabel = "Grasas: 44.0 / 65.0 g (68%)",
    fatProgress = 0.68f,
    isDayEmpty = false,
    tagFilters = listOf(
        TagFilterUi("NONE", "Todas", true),
        TagFilterUi("HIGH_PROTEIN", "Alta en proteína", false),
        TagFilterUi("PRE_WORKOUT", "Pre-entreno", false)
    ),
    groups = listOf(
        MealGroupUi(
            uuid = "BREAKFAST",
            id = 1L,
            title = "Desayuno",
            isCustomEditable = false,
            meals = listOf(
                MealEntryUi(
                    id = 1L,
                    groupUuid = "BREAKFAST",
                    foodName = "Avena con proteína y plátano",
                    dateTimeText = "24 dic 2026 · 08:15",
                    tagLabel = "Alta en proteína",
                    macrosText = "480 kcal · P 36g · C 62g · G 9g"
                )
            )
        )
    )
)
