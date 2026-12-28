package com.gymcore.app.ui.workout

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.gymcore.app.MainViewModel
import com.gymcore.app.R
import com.gymcore.app.WorkoutActivity
import com.gymcore.app.data.local.RoutineCategory
import com.gymcore.app.data.local.RoutineEntity
import com.gymcore.app.models.Routine
import com.gymcore.app.models.RoutineExerciseConfig
import com.gymcore.app.ui.WorkoutTimerController
import com.gymcore.app.ui.components.rememberGymHaptics
import com.gymcore.app.ui.theme.GymCoreTextStyles
import com.gymcore.app.ui.theme.GymCoreTheme
import com.gymcore.app.ui.theme.LocalGymCoreAccents
import com.gymcore.app.util.DateTimeFormatHelper
import com.gymcore.app.utils.GymBottomSheetHelper
import com.gymcore.app.utils.UnitConverter
import java.util.Locale

@Immutable
data class RoutineDetailExerciseUi(
    val index: Int,
    val name: String,
    val weightText: String,
    val setsRepsText: String,
    val restText: String
)

@Immutable
data class RoutineDetailUiState(
    val name: String = "",
    val categoryLabel: String = "",
    val dateTimeText: String = "",
    val exerciseCountText: String = "",
    val exercises: List<RoutineDetailExerciseUi> = emptyList()
)

/**
 * Clean read-only modal displaying a saved routine's full structure with quick Edit / Start actions.
 */
class RoutineDetailBottomSheet : BottomSheetDialogFragment() {

    private val uiStateLiveData = MutableLiveData(RoutineDetailUiState())
    private var routineId: Long = -1L
    private var latestEntity: RoutineEntity? = null

    override fun getTheme(): Int = R.style.ThemeOverlay_GymCore_BottomSheetDialog

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val composeView = ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                GymCoreTheme(accentSelector = { it.workout }) {
                    val state by uiStateLiveData.observeAsState(RoutineDetailUiState())
                    RoutineDetailSheetContent(
                        state = state,
                        onEdit = { openEditor() },
                        onStart = { startWorkout() }
                    )
                }
            }
        }
        return GymBottomSheetHelper.wrapComposeWithDragHandle(requireContext(), composeView)
    }

    override fun onStart() {
        super.onStart()
        GymBottomSheetHelper.configure(dialog, null)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        routineId = arguments?.getLong(ARG_ROUTINE_ID, -1L) ?: -1L
        if (routineId <= 0L) {
            dismiss()
            return
        }
        val vm = ViewModelProvider(requireActivity())[MainViewModel::class.java]
        vm.routines.observe(viewLifecycleOwner) { routines ->
            val entity = routines?.firstOrNull { it.id == routineId && !it.isDeleted } ?: return@observe
            latestEntity = entity
            publish(entity)
        }
    }

    private fun publish(entity: RoutineEntity) {
        if (!isAdded) return
        val unit = UnitConverter.getPreferredUnit(requireContext())
        val unitSuffix = if (UnitConverter.UNIT_LB == unit) "lb" else "kg"
        val configs = RoutineExerciseConfig.fromEntity(entity.exerciseNames, entity.exerciseConfigsJson)
        val cat = RoutineCategory.fromRaw(entity.category)
        val catLabel = if (cat != RoutineCategory.NONE) getString(cat.labelRes) else ""
        val ts = if (entity.scheduledOrCreatedAt > 0L) entity.scheduledOrCreatedAt else entity.updatedAt

        val exUis = configs.mapIndexed { idx, cfg ->
            val wText = if (cfg.targetWeightKg > 0.0) {
                String.format(
                    Locale.US,
                    "%.1f %s",
                    UnitConverter.fromStorageKg(cfg.targetWeightKg, unit),
                    unitSuffix
                )
            } else ""
            RoutineDetailExerciseUi(
                index = idx + 1,
                name = cfg.name,
                weightText = wText,
                setsRepsText = "${cfg.targetSets} × ${cfg.targetReps}",
                restText = WorkoutTimerController.formatRestSecondsMmSs(cfg.restSeconds)
            )
        }

        uiStateLiveData.value = RoutineDetailUiState(
            name = entity.name,
            categoryLabel = catLabel,
            dateTimeText = if (ts > 0L) DateTimeFormatHelper.formatDateTime(ts) else "",
            exerciseCountText = "${configs.size} ${getString(R.string.label_routine_exercises_reorder)}",
            exercises = exUis
        )
    }

    private fun openEditor() {
        val entity = latestEntity ?: return
        val routine = Routine(entity.id, entity.name, entity.notes ?: "", entity.category ?: "", entity.scheduledOrCreatedAt)
        val fm = parentFragmentManager
        dismiss()
        EditRoutineBottomSheet.newInstance(routine).show(fm, "edit_routine")
    }

    private fun startWorkout() {
        val entity = latestEntity ?: return
        val configs = RoutineExerciseConfig.fromEntity(entity.exerciseNames, entity.exerciseConfigsJson)
        val intent = Intent(requireContext(), WorkoutActivity::class.java).apply {
            putExtra("routine_id", entity.id)
            putExtra("session_name", entity.name)
            putExtra("routine_category", entity.category ?: "")
            putExtra("exercise_configs_json", RoutineExerciseConfig.toJson(configs))
            putStringArrayListExtra("exercises", ArrayList(configs.map { it.name }))
        }
        dismiss()
        startActivity(intent)
    }

    companion object {
        private const val ARG_ROUTINE_ID = "arg_routine_id"

        @JvmStatic
        fun newInstance(routineId: Long): RoutineDetailBottomSheet = RoutineDetailBottomSheet().apply {
            arguments = Bundle().apply { putLong(ARG_ROUTINE_ID, routineId) }
        }
    }
}

@Composable
private fun RoutineDetailSheetContent(
    state: RoutineDetailUiState,
    onEdit: () -> Unit,
    onStart: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val haptics = rememberGymHaptics()
    val nestedScrollInterop = rememberNestedScrollInteropConnection()
    val isDark = colorScheme.background.luminance() < 0.5f
    val sheetBg = if (isDark) Color(0xFF0C0C0E) else Color(0xFFFFFFFF)

    Surface(
        color = sheetBg,
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = state.name,
                    style = GymCoreTextStyles.CardTitle.copy(fontSize = 20.sp),
                    color = colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (state.categoryLabel.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = accents.workout.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = state.categoryLabel,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = accents.workout,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = listOf(state.exerciseCountText, state.dateTimeText)
                            .filter { it.isNotBlank() }
                            .joinToString(" · "),
                        style = GymCoreTextStyles.CaptionMuted.copy(
                            fontSize = 12.sp,
                            fontFeatureSettings = "tnum"
                        ),
                        color = accents.textMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            HorizontalDivider(color = accents.borderSubtle, thickness = 1.dp)

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .nestedScroll(nestedScrollInterop),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (state.exercises.isEmpty()) {
                    item {
                        Text(
                            text = stringResource(R.string.workout_no_exercises_configured),
                            style = GymCoreTextStyles.BodyCompact,
                            color = accents.textMuted
                        )
                    }
                } else {
                    itemsIndexed(state.exercises, key = { idx, item -> "${idx}_${item.name}" }) { _, ex ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, accents.borderSubtle),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${ex.index}.",
                                    style = GymCoreTextStyles.TabularMetric.copy(
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = accents.workout,
                                    modifier = Modifier.padding(end = 10.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = ex.name,
                                        style = GymCoreTextStyles.BodyCompact.copy(
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = colorScheme.onSurface
                                    )
                                    val metaParts = buildList {
                                        if (ex.weightText.isNotBlank()) add(ex.weightText)
                                        add(ex.setsRepsText)
                                        add(ex.restText)
                                    }.joinToString("  ·  ")
                                    Text(
                                        text = metaParts,
                                        style = GymCoreTextStyles.CaptionMuted.copy(
                                            fontSize = 12.sp,
                                            fontFeatureSettings = "tnum"
                                        ),
                                        color = accents.textMuted,
                                        modifier = Modifier.padding(top = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = accents.borderSubtle, thickness = 1.dp)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = haptics.wrap(onEdit),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = colorScheme.surfaceVariant,
                        contentColor = colorScheme.onSurface
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text(
                        text = stringResource(R.string.common_edit),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                Button(
                    onClick = haptics.wrap(onStart),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accents.workout,
                        contentColor = colorScheme.onSecondary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text(
                        text = stringResource(R.string.workout_start),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
