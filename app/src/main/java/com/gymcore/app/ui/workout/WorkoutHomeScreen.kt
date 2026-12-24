package com.gymcore.app.ui.workout

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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

@Immutable
data class CategoryChipUi(
    val key: String,
    val label: String,
    val selected: Boolean
)

@Immutable
data class RoutineCardUi(
    val id: Long,
    val name: String,
    val categoryLabel: String,
    val dateTimeText: String,
    val previewExercises: List<String>,
    val extraExercisesCount: Int,
    val hasExercises: Boolean
)

@Immutable
data class RecentSessionUi(
    val id: Long,
    val sessionName: String,
    val categoryLabel: String,
    val dateTimeText: String,
    val durationText: String
)

@Immutable
data class WorkoutHomeUiState(
    val languageShortLabel: String = "ES",
    val heroStatText: String = "",
    val categories: List<CategoryChipUi> = emptyList(),
    val routines: List<RoutineCardUi> = emptyList(),
    val hasAnyRoutines: Boolean = false,
    val recentSessions: List<RecentSessionUi> = emptyList(),
    val hasAnySessions: Boolean = false
)

interface WorkoutHomeActions {
    fun onLogoClick()
    fun onOpenQuickGuide()
    fun onChangeLanguage()
    fun onSignOut()
    fun onStartFreeSession()
    fun onExploreRoutines()
    fun onNewRoutine()
    fun onImportRoutineLink()
    fun onSelectCategory(categoryKey: String)
    fun onRenameRoutine(routineId: Long)
    fun onShareRoutine(routineId: Long)
    fun onStartRoutine(routineId: Long)
    fun onEditRoutine(routineId: Long)
    fun onDeleteRoutine(routineId: Long)
    fun onEditSession(sessionId: Long)
}

object WorkoutHomeComposeHost {
    @JvmStatic
    fun createComposeView(
        context: Context,
        stateLiveData: LiveData<WorkoutHomeUiState>,
        actions: WorkoutHomeActions
    ): ComposeView {
        return ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                GymCoreTheme {
                    val state by stateLiveData.observeAsState(WorkoutHomeUiState())
                    WorkoutHomeScreen(state = state, actions = actions)
                }
            }
        }
    }
}

@Composable
fun WorkoutHomeScreen(
    state: WorkoutHomeUiState,
    actions: WorkoutHomeActions,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "header") {
            WorkoutBrandHeader(
                languageShortLabel = state.languageShortLabel,
                onLogoClick = actions::onLogoClick,
                onOpenQuickGuide = actions::onOpenQuickGuide,
                onChangeLanguage = actions::onChangeLanguage,
                onSignOut = actions::onSignOut
            )
        }

        item(key = "hero") {
            WorkoutHeroCard(
                heroStatText = state.heroStatText.ifBlank {
                    stringResource(R.string.workout_hero_empty_stat)
                },
                onStartFreeSession = actions::onStartFreeSession,
                onExploreRoutines = actions::onExploreRoutines,
                onNewRoutine = actions::onNewRoutine,
                onImportRoutineLink = actions::onImportRoutineLink
            )
        }

        if (state.categories.isNotEmpty()) {
            item(key = "categories") {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    contentPadding = PaddingValues(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(items = state.categories, key = { it.key }) { chip ->
                        WorkoutCategoryChip(
                            label = chip.label,
                            selected = chip.selected,
                            onClick = { actions.onSelectCategory(chip.key) }
                        )
                    }
                }
            }
        }

        item(key = "routines_title") {
            Text(
                text = stringResource(R.string.workout_your_routines),
                style = GymCoreTextStyles.SectionTitle.copy(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                ),
                color = colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
            )
        }

        if (state.routines.isEmpty()) {
            item(key = "routines_empty") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colorScheme.surface,
                    border = BorderStroke(1.dp, accents.borderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(
                            if (!state.hasAnyRoutines) {
                                R.string.workout_empty_routines
                            } else {
                                R.string.workout_empty_category_filter
                            }
                        ),
                        style = GymCoreTextStyles.BodyCompact.copy(lineHeight = 20.sp),
                        color = colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 24.dp)
                    )
                }
            }
        } else {
            items(items = state.routines, key = { "routine_${it.id}" }) { routine ->
                RoutineCard(
                    routine = routine,
                    onRename = { actions.onRenameRoutine(routine.id) },
                    onShare = { actions.onShareRoutine(routine.id) },
                    onStart = { actions.onStartRoutine(routine.id) },
                    onEdit = { actions.onEditRoutine(routine.id) },
                    onDelete = { actions.onDeleteRoutine(routine.id) }
                )
            }
        }

        if (state.hasAnySessions) {
            item(key = "history_title") {
                Text(
                    text = stringResource(R.string.workout_session_history_title),
                    style = GymCoreTextStyles.SectionTitle.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                )
            }

            if (state.recentSessions.isEmpty()) {
                item(key = "history_empty_filter") {
                    Text(
                        text = stringResource(R.string.workout_session_history_empty_filter),
                        style = GymCoreTextStyles.CaptionMuted.copy(fontSize = 12.5.sp),
                        color = accents.textMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                    )
                }
            } else {
                items(items = state.recentSessions, key = { "session_${it.id}" }) { session ->
                    RecentSessionCard(
                        session = session,
                        onEdit = { actions.onEditSession(session.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun WorkoutBrandHeader(
    languageShortLabel: String,
    onLogoClick: () -> Unit,
    onOpenQuickGuide: () -> Unit,
    onChangeLanguage: () -> Unit,
    onSignOut: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val guideCd = stringResource(R.string.cd_open_quick_guide)
    val languageCd = stringResource(R.string.cd_change_language)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onLogoClick)
                .padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                painter = painterResource(R.drawable.ic_gym_core_logo),
                contentDescription = stringResource(R.string.cd_logo),
                modifier = Modifier.size(26.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.app_name),
                style = GymCoreTextStyles.CardTitle.copy(fontSize = 21.sp),
                color = colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        OutlinedButton(
            onClick = onOpenQuickGuide,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, colorScheme.outlineVariant),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = colorScheme.surfaceVariant,
                contentColor = colorScheme.onSurface
            ),
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier
                .size(36.dp)
                .semantics { contentDescription = guideCd }
        ) {
            Text(
                text = "?",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(modifier = Modifier.width(6.dp))

        OutlinedButton(
            onClick = onChangeLanguage,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, colorScheme.outlineVariant),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = colorScheme.surfaceVariant,
                contentColor = colorScheme.onSurface
            ),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
            modifier = Modifier
                .height(36.dp)
                .widthIn(min = 42.dp)
                .semantics { contentDescription = languageCd }
        ) {
            Text(
                text = languageShortLabel,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        OutlinedButton(
            onClick = onSignOut,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, colorScheme.outlineVariant),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = colorScheme.surfaceVariant,
                contentColor = colorScheme.onSurface
            ),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
            modifier = Modifier.height(36.dp)
        ) {
            Text(
                text = stringResource(R.string.workout_sign_out),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun WorkoutHeroCard(
    heroStatText: String,
    onStartFreeSession: () -> Unit,
    onExploreRoutines: () -> Unit,
    onNewRoutine: () -> Unit,
    onImportRoutineLink: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colorScheme.surface,
        border = BorderStroke(1.dp, accents.borderSubtle),
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Button(
                onClick = onStartFreeSession,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accents.workout,
                    contentColor = colorScheme.onSecondary
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Text(
                    text = stringResource(R.string.workout_free_session),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = heroStatText,
                style = GymCoreTextStyles.CaptionMuted.copy(
                    fontFeatureSettings = "tnum",
                    lineHeight = 17.sp
                ),
                color = colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )

            HorizontalDivider(
                color = accents.borderSubtle,
                thickness = 1.dp,
                modifier = Modifier.padding(top = 14.dp, bottom = 12.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onExploreRoutines,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = colorScheme.surfaceVariant,
                        contentColor = colorScheme.onSurface
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                ) {
                    Text(
                        text = stringResource(R.string.workout_explore_routines),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onNewRoutine,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = colorScheme.surfaceVariant,
                        contentColor = colorScheme.onSurface
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                ) {
                    Text(
                        text = stringResource(R.string.workout_new_routine),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            TextButton(
                onClick = onImportRoutineLink,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                modifier = Modifier.heightIn(min = 36.dp)
            ) {
                Text(
                    text = stringResource(R.string.workout_import_link),
                    fontSize = 12.5.sp,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun WorkoutCategoryChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) accents.workout else colorScheme.surfaceVariant,
        border = if (selected) null else BorderStroke(1.dp, colorScheme.outlineVariant),
        modifier = Modifier.height(34.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 14.dp)
        ) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                color = if (selected) colorScheme.onSecondary else colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun RoutineCard(
    routine: RoutineCardUi,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onStart: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val shareCd = stringResource(R.string.cd_share_routine, routine.name)
    val renameCd = stringResource(R.string.cd_edit_routine_name, routine.name)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colorScheme.surface,
        border = BorderStroke(1.dp, accents.borderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = routine.name,
                    style = GymCoreTextStyles.CardTitle,
                    color = colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                        .semantics { contentDescription = renameCd }
                        .clickable(onClick = onRename)
                )

                Surface(
                    onClick = onShare,
                    shape = RoundedCornerShape(10.dp),
                    color = colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    modifier = Modifier
                        .size(36.dp)
                        .semantics { contentDescription = shareCd }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_share),
                            contentDescription = null,
                            tint = colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (routine.categoryLabel.isNotBlank() || routine.dateTimeText.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (routine.categoryLabel.isNotBlank()) {
                        WorkoutCategoryBadge(label = routine.categoryLabel)
                    }
                    if (routine.dateTimeText.isNotBlank()) {
                        Text(
                            text = routine.dateTimeText,
                            style = GymCoreTextStyles.CaptionMuted.copy(
                                fontSize = 11.5.sp,
                                fontFeatureSettings = "tnum"
                            ),
                            color = accents.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (!routine.hasExercises) {
                Text(
                    text = stringResource(R.string.workout_no_exercises_configured),
                    style = GymCoreTextStyles.BodyCompact.copy(fontSize = 12.5.sp),
                    color = accents.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    routine.previewExercises.forEach { exName ->
                        Text(
                            text = "• $exName",
                            style = GymCoreTextStyles.BodyCompact.copy(
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp
                            ),
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (routine.extraExercisesCount > 0) {
                        Text(
                            text = stringResource(
                                R.string.routine_exercises_more_suffix,
                                routine.extraExercisesCount
                            ),
                            style = GymCoreTextStyles.CaptionMuted.copy(fontSize = 12.sp),
                            color = accents.textMuted,
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Button(
                    onClick = onStart,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accents.workout,
                        contentColor = colorScheme.onSecondary
                    ),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                ) {
                    Text(
                        text = stringResource(R.string.workout_start),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onEdit,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = colorScheme.surfaceVariant,
                        contentColor = colorScheme.onSurface
                    ),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                ) {
                    Text(
                        text = stringResource(R.string.common_edit),
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onDelete,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = colorScheme.surfaceVariant,
                        contentColor = accents.negativeDrop
                    ),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                ) {
                    Text(
                        text = stringResource(R.string.common_delete),
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun RecentSessionCard(
    session: RecentSessionUi,
    onEdit: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current

    Surface(
        onClick = onEdit,
        shape = RoundedCornerShape(16.dp),
        color = colorScheme.surface,
        border = BorderStroke(1.dp, accents.borderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = session.sessionName,
                    style = GymCoreTextStyles.CardTitle.copy(fontSize = 14.sp),
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (session.categoryLabel.isNotBlank()) {
                        WorkoutCategoryBadge(label = session.categoryLabel)
                    }
                    Text(
                        text = "${session.dateTimeText} · ${session.durationText}",
                        style = GymCoreTextStyles.CaptionMuted.copy(
                            fontSize = 11.5.sp,
                            fontFeatureSettings = "tnum"
                        ),
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            OutlinedButton(
                onClick = onEdit,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, colorScheme.outlineVariant),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = colorScheme.surfaceVariant,
                    contentColor = colorScheme.onSurface
                ),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier.height(34.dp)
            ) {
                Text(
                    text = stringResource(R.string.common_edit),
                    fontSize = 11.5.sp,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun WorkoutCategoryBadge(label: String) {
    val accents = LocalGymCoreAccents.current
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = accents.workout.copy(alpha = 0.12f)
    ) {
        Text(
            text = label,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            color = accents.workout,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}

private val PreviewWorkoutHomeState = WorkoutHomeUiState(
    languageShortLabel = "ES",
    heroStatText = "Última sesión: 23 dic · 54m · 4 sesiones en 7d",
    categories = listOf(
        CategoryChipUi("NONE", "Todas", true),
        CategoryChipUi("STRENGTH", "Fuerza", false),
        CategoryChipUi("HYPERTROPHY", "Hipertrofia", false),
        CategoryChipUi("PPL", "Push/Pull/Legs", false),
        CategoryChipUi("FULL_BODY", "Full Body", false)
    ),
    routines = listOf(
        RoutineCardUi(
            id = 1L,
            name = "Torso Fuerza A",
            categoryLabel = "Fuerza",
            dateTimeText = "22 dic 2026 · 18:30",
            previewExercises = listOf(
                "Press de banca plano",
                "Remo con barra",
                "Press militar con barra"
            ),
            extraExercisesCount = 2,
            hasExercises = true
        ),
        RoutineCardUi(
            id = 2L,
            name = "Pierna Hipertrofia",
            categoryLabel = "Hipertrofia",
            dateTimeText = "20 dic 2026 · 08:15",
            previewExercises = listOf(
                "Sentadilla libre",
                "Peso muerto rumano"
            ),
            extraExercisesCount = 0,
            hasExercises = true
        )
    ),
    hasAnyRoutines = true,
    recentSessions = listOf(
        RecentSessionUi(
            id = 10L,
            sessionName = "Torso Fuerza A",
            categoryLabel = "Fuerza",
            dateTimeText = "23 dic 2026 · 19:00",
            durationText = "54m"
        )
    ),
    hasAnySessions = true
)

private val NoOpWorkoutHomeActions = object : WorkoutHomeActions {
    override fun onLogoClick() = Unit
    override fun onOpenQuickGuide() = Unit
    override fun onChangeLanguage() = Unit
    override fun onSignOut() = Unit
    override fun onStartFreeSession() = Unit
    override fun onExploreRoutines() = Unit
    override fun onNewRoutine() = Unit
    override fun onImportRoutineLink() = Unit
    override fun onSelectCategory(categoryKey: String) = Unit
    override fun onRenameRoutine(routineId: Long) = Unit
    override fun onShareRoutine(routineId: Long) = Unit
    override fun onStartRoutine(routineId: Long) = Unit
    override fun onEditRoutine(routineId: Long) = Unit
    override fun onDeleteRoutine(routineId: Long) = Unit
    override fun onEditSession(sessionId: Long) = Unit
}

@Preview(name = "Workout Home Light", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_NO)
@Composable
private fun WorkoutHomeScreenLightPreview() {
    GymCoreTheme(darkTheme = false) {
        WorkoutHomeScreen(state = PreviewWorkoutHomeState, actions = NoOpWorkoutHomeActions)
    }
}

@Preview(name = "Workout Home Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun WorkoutHomeScreenDarkPreview() {
    GymCoreTheme(darkTheme = true) {
        WorkoutHomeScreen(state = PreviewWorkoutHomeState, actions = NoOpWorkoutHomeActions)
    }
}
