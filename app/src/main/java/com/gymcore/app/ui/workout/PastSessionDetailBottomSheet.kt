package com.gymcore.app.ui.workout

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
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.MutableLiveData
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.gymcore.app.R
import com.gymcore.app.data.local.RoutineCategory
import com.gymcore.app.data.local.SetType
import com.gymcore.app.data.repository.GymRepository
import com.gymcore.app.export.ReportExportManager
import com.gymcore.app.ui.ShareActionBottomSheet
import com.gymcore.app.ui.components.rememberGymHaptics
import com.gymcore.app.ui.components.resolveSetTypeColor
import com.gymcore.app.ui.theme.GymCoreTextStyles
import com.gymcore.app.ui.theme.GymCoreTheme
import com.gymcore.app.ui.theme.LocalGymCoreAccents
import com.gymcore.app.util.DateTimeFormatHelper
import com.gymcore.app.utils.GymBottomSheetHelper
import com.gymcore.app.utils.UnitConverter
import java.util.Locale
import kotlin.math.max

@Immutable
data class PastSessionDetailSetUi(
    val setNumber: Int,
    val typeLabel: String,
    val isWarmup: Boolean,
    val weightText: String,
    val repsText: String,
    val volumeText: String,
    val notes: String
)

@Immutable
data class PastSessionDetailExerciseUi(
    val name: String,
    val totalVolumeText: String,
    val sets: List<PastSessionDetailSetUi>
)

@Immutable
data class PastSessionDetailUiState(
    val title: String = "",
    val categoryLabel: String = "",
    val dateTimeText: String = "",
    val durationText: String = "",
    val totalVolumeText: String = "",
    val exercises: List<PastSessionDetailExerciseUi> = emptyList(),
    val useAnalyticsAccent: Boolean = false
)

/**
 * Clean read-only detail BottomSheet for a completed workout session,
 * showing all exercises and individual sets with a direct Edit button.
 */
class PastSessionDetailBottomSheet : BottomSheetDialogFragment() {

    private val uiStateLiveData = MutableLiveData(PastSessionDetailUiState())
    private var sessionId: Long = -1L

    override fun getTheme(): Int = R.style.ThemeOverlay_GymCore_BottomSheetDialog

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val composeView = ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val state by uiStateLiveData.observeAsState(PastSessionDetailUiState())
                GymCoreTheme(
                    accentSelector = { accents ->
                        if (state.useAnalyticsAccent) accents.analytics else accents.workout
                    }
                ) {
                    PastSessionDetailSheetContent(
                        state = state,
                        onClose = { dismiss() },
                        onShare = { shareSession() },
                        onEdit = { openEditor() }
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
        sessionId = arguments?.getLong(ARG_SESSION_ID, -1L) ?: -1L
        if (sessionId <= 0L) {
            dismiss()
            return
        }
        val repo = GymRepository(requireActivity().application)
        repo.loadWorkoutSessionWithSets(sessionId) { snapshot ->
            if (!isAdded || snapshot?.session == null) return@loadWorkoutSessionWithSets
            val session = snapshot.session
            val unit = UnitConverter.getPreferredUnit(requireContext())
            val unitSuffix = if (UnitConverter.UNIT_LB == unit) "lb" else "kg"
            val grouped = ReportExportManager.groupSetsByExerciseInExecutionOrder(snapshot.sets)

            var sessionVolumeKg = 0.0
            val exerciseUis = grouped.map { (exName, exSets) ->
                val activeList = exSets.filter { it.isCompleted }.ifEmpty { exSets }
                var exVolKg = 0.0
                val setUis = activeList.mapIndexed { idx, s ->
                    val wKg = max(0.0, s.weightKg)
                    val reps = max(0, s.reps)
                    val volKg = wKg * reps
                    exVolKg += volKg
                    val setType = SetType.fromValue(s.setType)
                    val dispW = UnitConverter.fromStorageKg(wKg, unit)
                    val dispVol = UnitConverter.fromStorageKg(volKg, unit)
                    PastSessionDetailSetUi(
                        setNumber = idx + 1,
                        typeLabel = getString(setType.labelRes),
                        isWarmup = setType == SetType.WARMUP,
                        weightText = String.format(Locale.US, "%.1f %s", dispW, unitSuffix),
                        repsText = reps.toString(),
                        volumeText = String.format(Locale.US, "%.0f %s", dispVol, unitSuffix),
                        notes = s.notes.trim()
                    )
                }
                sessionVolumeKg += exVolKg
                PastSessionDetailExerciseUi(
                    name = exName,
                    totalVolumeText = String.format(
                        Locale.US,
                        "%.0f %s",
                        UnitConverter.fromStorageKg(exVolKg, unit),
                        unitSuffix
                    ),
                    sets = setUis
                )
            }

            val ts = session.startTimestamp?.takeIf { it > 0L } ?: session.updatedAt
            val cat = RoutineCategory.fromRaw(session.category)
            val catLabel = if (cat != RoutineCategory.NONE) getString(cat.labelRes) else ""
            val title = session.sessionName?.takeIf { it.isNotBlank() }
                ?: getString(R.string.workout_default_session)

            val fromAnalytics = parentFragment is com.gymcore.app.ui.AnalyticsFragment
            uiStateLiveData.postValue(
                PastSessionDetailUiState(
                    title = title,
                    categoryLabel = catLabel,
                    dateTimeText = DateTimeFormatHelper.formatDateTime(ts),
                    durationText = UnitConverter.formatDuration(max(0L, session.durationSeconds)),
                    totalVolumeText = String.format(
                        Locale.US,
                        "%.0f %s",
                        UnitConverter.fromStorageKg(sessionVolumeKg, unit),
                        unitSuffix
                    ),
                    exercises = exerciseUis,
                    useAnalyticsAccent = fromAnalytics
                )
            )
        }
    }

    private fun shareSession() {
        val id = sessionId
        val fm = parentFragmentManager
        if (id > 0L) {
            ShareActionBottomSheet.openForExecutedSession(this, id, fm)
        }
        dismiss()
    }

    private fun openEditor() {
        val id = sessionId
        val fm = parentFragmentManager
        val fromAnalytics = parentFragment is com.gymcore.app.ui.AnalyticsFragment
        dismiss()
        if (id > 0L) {
            EditPastSessionBottomSheet.newInstance(id, useAnalyticsAccent = fromAnalytics)
                .show(fm, "edit_past_session")
        }
    }

    companion object {
        private const val ARG_SESSION_ID = "arg_session_id"

        @JvmStatic
        fun newInstance(sessionId: Long): PastSessionDetailBottomSheet = PastSessionDetailBottomSheet().apply {
            arguments = Bundle().apply { putLong(ARG_SESSION_ID, sessionId) }
        }
    }
}

@Composable
private fun PastSessionDetailSheetContent(
    state: PastSessionDetailUiState,
    onClose: () -> Unit,
    onShare: () -> Unit,
    onEdit: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val sectionAccent = if (state.useAnalyticsAccent) accents.analytics else accents.workout
    val onSectionAccent = if (state.useAnalyticsAccent) colorScheme.onTertiary else colorScheme.onSecondary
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
                    text = state.title,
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
                            color = sectionAccent.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = state.categoryLabel,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = sectionAccent,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = listOf(state.dateTimeText, state.durationText, state.totalVolumeText)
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
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(state.exercises, key = { it.name }) { ex ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, accents.borderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = ex.name,
                                    style = GymCoreTextStyles.CardTitle.copy(fontSize = 14.5.sp),
                                    color = sectionAccent,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = ex.totalVolumeText,
                                    style = GymCoreTextStyles.TabularMetric.copy(
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = colorScheme.onSurface
                                )
                            }

                            HorizontalDivider(color = accents.borderSubtle, thickness = 0.6.dp)

                            ex.sets.forEach { s ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${s.setNumber}",
                                        style = GymCoreTextStyles.TabularMetric.copy(
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = colorScheme.onSurface,
                                        modifier = Modifier.weight(0.35f)
                                    )
                                    Text(
                                        text = s.typeLabel,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = resolveSetTypeColor(s.typeLabel, s.isWarmup, accents),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1.1f)
                                    )
                                    Text(
                                        text = s.weightText,
                                        style = GymCoreTextStyles.TabularMetric.copy(fontSize = 12.5.sp),
                                        color = colorScheme.onSurface,
                                        textAlign = TextAlign.End,
                                        modifier = Modifier.weight(0.85f)
                                    )
                                    Text(
                                        text = "× ${s.repsText}",
                                        style = GymCoreTextStyles.TabularMetric.copy(fontSize = 12.5.sp),
                                        color = colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.End,
                                        modifier = Modifier.weight(0.6f)
                                    )
                                }
                                if (s.notes.isNotBlank()) {
                                    Text(
                                        text = s.notes,
                                        style = GymCoreTextStyles.CaptionMuted.copy(fontSize = 11.sp),
                                        color = accents.textMuted,
                                        modifier = Modifier.padding(start = 18.dp, bottom = 2.dp)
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
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = haptics.wrap(onClose),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = colorScheme.surfaceVariant,
                        contentColor = colorScheme.onSurface
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier
                        .weight(0.9f)
                        .height(48.dp)
                ) {
                    Text(
                        text = stringResource(R.string.common_close),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = haptics.wrap(onShare),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, sectionAccent),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = colorScheme.surfaceVariant,
                        contentColor = sectionAccent
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier
                        .weight(1.05f)
                        .height(48.dp)
                ) {
                    Text(
                        text = stringResource(R.string.cd_share),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Button(
                    onClick = haptics.wrap(onEdit),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = sectionAccent,
                        contentColor = onSectionAccent
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text(
                        text = stringResource(R.string.common_edit),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
