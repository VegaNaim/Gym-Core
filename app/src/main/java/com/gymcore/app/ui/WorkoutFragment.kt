package com.gymcore.app.ui

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModelProvider
import com.gymcore.app.ExploreRoutinesActivity
import com.gymcore.app.MainActivity
import com.gymcore.app.MainViewModel
import com.gymcore.app.R
import com.gymcore.app.WorkoutActivity
import com.gymcore.app.data.local.RoutineCategory
import com.gymcore.app.data.local.RoutineEntity
import com.gymcore.app.data.local.WorkoutSessionEntity
import com.gymcore.app.models.Routine
import com.gymcore.app.models.RoutineExerciseConfig
import com.gymcore.app.service.RestTimerService
import com.gymcore.app.share.ShareLinkCodec
import com.gymcore.app.ui.workout.ActiveWorkoutDraftStore
import com.gymcore.app.ui.workout.CategoryChipUi
import com.gymcore.app.ui.workout.EditPastSessionBottomSheet
import com.gymcore.app.ui.workout.EditRoutineBottomSheet
import com.gymcore.app.ui.workout.PastSessionDetailBottomSheet
import com.gymcore.app.ui.workout.RoutineDetailBottomSheet
import com.gymcore.app.ui.workout.RecentSessionUi
import com.gymcore.app.ui.workout.RoutineCardUi
import com.gymcore.app.ui.workout.WorkoutHomeActions
import com.gymcore.app.ui.workout.WorkoutHomeComposeHost
import com.gymcore.app.ui.workout.WorkoutHomeUiState
import com.gymcore.app.util.DateTimeFormatHelper
import com.gymcore.app.utils.HapticFeedbackHelper
import com.gymcore.app.utils.LocaleHelper
import com.gymcore.app.utils.UiHelper
import com.gymcore.app.utils.UnitConverter
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class WorkoutFragment : Fragment() {

    private lateinit var viewModel: MainViewModel
    private val uiStateLiveData = MutableLiveData(WorkoutHomeUiState())

    private var allRoutines: List<RoutineEntity> = emptyList()
    private var allFinishedSessions: List<WorkoutSessionEntity> = emptyList()
    private val routinesById = HashMap<Long, Routine>()
    private var activeCategoryFilter = RoutineCategory.NONE

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = WorkoutHomeComposeHost.createComposeView(requireContext(), uiStateLiveData, buildActions())

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        viewModel = ViewModelProvider(requireActivity())[MainViewModel::class.java]

        publishUiState()

        viewModel.routines.observe(viewLifecycleOwner) { entities ->
            allRoutines = entities ?: emptyList()
            publishUiState()
        }
        viewModel.finishedSessions.observe(viewLifecycleOwner) { sessions ->
            allFinishedSessions = sessions ?: emptyList()
            publishUiState()
        }
    }

    override fun onResume() {
        super.onResume()
        publishUiState()
    }

    private fun buildActions(): WorkoutHomeActions = object : WorkoutHomeActions {
        override fun onLogoClick() {
            if (!isAdded) return
            UiHelper.vibrateClick(requireContext())
        }

        override fun onOpenQuickGuide() {
            if (!isAdded) return
            HapticFeedbackHelper.cardTap(requireContext())
            QuickGuideBottomSheet.newInstance().show(childFragmentManager, "quick_guide_sheet")
        }

        override fun onChangeLanguage() {
            if (!isAdded) return
            UiHelper.vibrateClick(requireContext())
            LocaleHelper.showLanguageSelectorDialog(requireContext())
        }

        override fun onSignOut() {
            if (!isAdded) return
            UiHelper.vibrateClick(requireContext())
            (activity as? MainActivity)?.signOut()
        }

        override fun onStartFreeSession() {
            if (!isAdded) return
            HapticFeedbackHelper.primaryAction(requireContext())
            launchWorkout(null, getString(R.string.workout_free_session), "", ArrayList())
        }

        override fun onExploreRoutines() {
            if (!isAdded) return
            UiHelper.vibrateClick(requireContext())
            val intent = Intent(requireContext(), ExploreRoutinesActivity::class.java)
            val options = ActivityOptionsCompat.makeCustomAnimation(
                requireContext(), R.anim.slide_in_right, R.anim.slide_out_left
            )
            startActivity(intent, options.toBundle())
        }

        override fun onNewRoutine() {
            if (!isAdded) return
            UiHelper.vibrateClick(requireContext())
            showCreateRoutineDialog()
        }

        override fun onImportRoutineLink() {
            if (!isAdded) return
            UiHelper.vibrateClick(requireContext())
            (activity as? MainActivity)?.showImportLinkDialog()
        }

        override fun onSelectCategory(categoryKey: String) {
            if (!isAdded) return
            HapticFeedbackHelper.chipSelected(requireContext())
            val selected = if (RoutineCategory.NONE.name == categoryKey) {
                RoutineCategory.NONE
            } else {
                RoutineCategory.selectableCategories()
                    .firstOrNull { it.name == categoryKey }
                    ?: RoutineCategory.NONE
            }
            activeCategoryFilter = selected
            publishUiState()
        }

        override fun onRenameRoutine(routineId: Long) {
            if (!isAdded) return
            val routine = routinesById[routineId] ?: return
            UiHelper.vibrateClick(requireContext())
            showEditRoutineNameDialog(routine.id, routine.name)
        }

        override fun onShareRoutine(routineId: Long) {
            if (!isAdded) return
            val routine = routinesById[routineId] ?: return
            openShareRoutineSheet(routine)
        }

        override fun onOpenRoutineDetail(routineId: Long) {
            if (!isAdded) return
            RoutineDetailBottomSheet.newInstance(routineId)
                .show(childFragmentManager, "routine_detail")
        }

        override fun onStartRoutine(routineId: Long) {
            if (!isAdded) return
            val routine = routinesById[routineId] ?: return
            UiHelper.vibrateClick(requireContext())
            launchWorkout(
                routine.id,
                routine.name,
                routine.category,
                ArrayList(routine.exerciseNames),
                RoutineExerciseConfig.toJson(routine.exerciseConfigs)
            )
        }

        override fun onEditRoutine(routineId: Long) {
            if (!isAdded) return
            val routine = routinesById[routineId] ?: return
            UiHelper.vibrateClick(requireContext())
            showEditRoutineDialog(routine)
        }

        override fun onDeleteRoutine(routineId: Long) {
            if (!isAdded) return
            val routine = routinesById[routineId] ?: return
            val context = requireContext()
            UiHelper.vibrateClick(context)
            AlertDialog.Builder(context)
                .setTitle(R.string.dialog_delete_routine_title)
                .setMessage(getString(R.string.dialog_delete_routine_message, routine.name))
                .setPositiveButton(R.string.common_delete) { _, _ ->
                    UiHelper.vibrateSuccess(context)
                    viewModel.deleteRoutine(routine.id)
                    UiHelper.showToast(context, getString(R.string.toast_routine_deleted))
                }
                .setNegativeButton(R.string.common_cancel) { _, _ -> UiHelper.vibrateClick(context) }
                .show()
        }

        override fun onOpenSessionDetail(sessionId: Long) {
            if (!isAdded) return
            PastSessionDetailBottomSheet.newInstance(sessionId)
                .show(childFragmentManager, "past_session_detail")
        }

        override fun onShareSession(sessionId: Long) {
            if (!isAdded) return
            UiHelper.vibrateClick(requireContext())
            ShareActionBottomSheet.openForExecutedSession(
                this@WorkoutFragment,
                sessionId,
                childFragmentManager
            )
        }

        override fun onEditSession(sessionId: Long) {
            if (!isAdded) return
            UiHelper.vibrateClick(requireContext())
            EditPastSessionBottomSheet.newInstance(sessionId)
                .show(childFragmentManager, "edit_past_session")
        }
    }

    private fun publishUiState() {
        if (!isAdded) return
        val context = requireContext()

        val categoryChips = mutableListOf(
            CategoryChipUi(
                RoutineCategory.NONE.name,
                getString(R.string.explore_category_all),
                activeCategoryFilter == RoutineCategory.NONE
            )
        )
        for (cat in RoutineCategory.selectableCategories()) {
            categoryChips.add(
                CategoryChipUi(cat.name, getString(cat.labelRes), activeCategoryFilter == cat)
            )
        }

        routinesById.clear()
        val routineCards = mutableListOf<RoutineCardUi>()
        for (entity in allRoutines) {
            val cat = RoutineCategory.fromRaw(entity.category)
            if (activeCategoryFilter != RoutineCategory.NONE && cat != activeCategoryFilter) {
                continue
            }
            val ts = if (entity.scheduledOrCreatedAt > 0) entity.scheduledOrCreatedAt else entity.updatedAt
            val routine = Routine(
                entity.id,
                entity.name,
                entity.notes ?: "",
                entity.category ?: "",
                ts
            )
            routine.exerciseConfigs = RoutineExerciseConfig.fromEntity(
                entity.exerciseNames, entity.exerciseConfigsJson
            )
            for (cfg in routine.exerciseConfigs) {
                routine.exerciseNames.add(cfg.name)
            }
            routinesById[routine.id] = routine

            val exerciseCount = routine.exerciseConfigs.size
            val visibleCount = min(3, exerciseCount)
            val previewExercises = (0 until visibleCount).map { routine.exerciseConfigs[it].name }
            val extraCount = max(0, exerciseCount - visibleCount)

            routineCards.add(
                RoutineCardUi(
                    routine.id,
                    routine.name,
                    if (cat != RoutineCategory.NONE) getString(cat.labelRes) else "",
                    if (routine.scheduledOrCreatedAt > 0) {
                        DateTimeFormatHelper.formatDateTime(routine.scheduledOrCreatedAt)
                    } else {
                        ""
                    },
                    previewExercises,
                    extraCount,
                    exerciseCount > 0
                )
            )
        }

        val filteredSessions = allFinishedSessions.filter { session ->
            val cat = RoutineCategory.fromRaw(session.category)
            activeCategoryFilter == RoutineCategory.NONE || cat == activeCategoryFilter
        }
        val sessionLimit = min(12, filteredSessions.size)
        val recentSessions = (0 until sessionLimit).map { i ->
            val session = filteredSessions[i]
            val cat = RoutineCategory.fromRaw(session.category)
            val rawStart = session.startTimestamp
            val ts = if (rawStart != null && rawStart > 0) rawStart else session.updatedAt
            val name = session.sessionName?.trim()?.takeIf { it.isNotEmpty() }
                ?: getString(R.string.workout_default_session)
            RecentSessionUi(
                session.id,
                name,
                if (cat != RoutineCategory.NONE) getString(cat.labelRes) else "",
                DateTimeFormatHelper.formatDateTime(ts),
                UnitConverter.formatDuration(max(0L, session.durationSeconds))
            )
        }

        uiStateLiveData.value = WorkoutHomeUiState(
            LocaleHelper.getShortLabel(context),
            buildHeroKeyStatText(),
            categoryChips,
            routineCards,
            allRoutines.isNotEmpty(),
            recentSessions,
            allFinishedSessions.isNotEmpty()
        )
    }

    private fun buildHeroKeyStatText(): String {
        if (allFinishedSessions.isEmpty()) {
            return getString(R.string.workout_hero_empty_stat)
        }
        val weekCutoff = System.currentTimeMillis() - 7L * 24L * 3600L * 1000L
        var sessions7d = 0
        var latest: WorkoutSessionEntity? = null
        var latestTs = 0L
        for (s in allFinishedSessions) {
            if (s.isDeleted || !s.isFinished) continue
            val rawStart = s.startTimestamp
            val ts = if (rawStart != null && rawStart > 0L) rawStart else s.updatedAt
            if (ts >= weekCutoff) {
                sessions7d++
            }
            if (latest == null || ts > latestTs) {
                latest = s
                latestTs = ts
            }
        }
        val best = latest ?: return getString(R.string.workout_hero_empty_stat)
        val dateShort = DateTimeFormatHelper.formatDateOnly(latestTs)
        val dur = UnitConverter.formatDuration(max(0L, best.durationSeconds))
        return getString(R.string.workout_hero_stat_format, dateShort, dur, sessions7d)
    }

    private fun showCreateRoutineDialog() {
        if (!isAdded) return
        EditRoutineBottomSheet.newInstance(null)
            .show(childFragmentManager, "edit_routine_sheet")
    }

    private fun showEditRoutineDialog(routine: Routine) {
        if (!isAdded) return
        EditRoutineBottomSheet.newInstance(routine)
            .show(childFragmentManager, "edit_routine_sheet")
    }

    private fun showEditRoutineNameDialog(routineId: Long, currentName: String) {
        showEditNameDialog(getString(R.string.dialog_edit_routine_title), currentName) { updatedName ->
            if (updatedName != currentName) {
                viewModel.updateRoutineName(routineId, updatedName)
                UiHelper.showToast(requireContext(), getString(R.string.toast_routine_updated))
            }
        }
    }

    private fun showEditNameDialog(title: String, currentName: String, onSave: (String) -> Unit) {
        val context = requireContext()
        val themedCtx = androidx.appcompat.view.ContextThemeWrapper(
            context, R.style.ThemeOverlay_GymCore_WorkoutInputs
        )
        val input = EditText(themedCtx).apply {
            isSingleLine = true
            setText(currentName)
            setSelection(length())
            setHint(R.string.common_name)
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            setHintTextColor(ContextCompat.getColor(context, R.color.text_muted))
            background = ContextCompat.getDrawable(context, R.drawable.bg_input_rounded)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            UiHelper.applyModuleEditTextTint(this, R.color.accent_workout, R.drawable.cursor_workout)
        }
        val container = LinearLayout(context).apply {
            setPadding(dp(24), dp(8), dp(24), dp(4))
            addView(
                input,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }
        val dialog = AlertDialog.Builder(context)
            .setTitle(title)
            .setView(container)
            .setNegativeButton(R.string.common_cancel, null)
            .setPositiveButton(R.string.common_save, null)
            .create()
        dialog.setOnShowListener {
            input.requestFocus()
            input.postDelayed({
                if (isAdded && dialog.isShowing) {
                    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                    imm?.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
                }
            }, 150)
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val updatedName = input.text.toString().trim()
                if (updatedName.isEmpty()) {
                    input.error = getString(R.string.error_enter_name)
                    return@setOnClickListener
                }
                onSave(updatedName)
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun openShareRoutineSheet(routine: Routine) {
        viewModel.loadFreshRoutineById(routine.id) { freshEntity ->
            if (!isAdded) return@loadFreshRoutineById
            val payload: ShareLinkCodec.SharePayload
            val freshName: String
            val exCount: Int
            if (freshEntity != null && !freshEntity.isDeleted) {
                payload = ShareLinkCodec.SharePayload.fromRoutineEntity(freshEntity)
                freshName = freshEntity.name
                exCount = payload.exercises.size
            } else {
                val sharedExercises = routine.exerciseConfigs.map { cfg ->
                    ShareLinkCodec.SharedExercise(
                        cfg.name, cfg.targetSets, cfg.targetReps, cfg.restSeconds, cfg.targetWeightKg
                    )
                }
                payload = ShareLinkCodec.SharePayload.forRoutine(
                    routine.name, routine.notes ?: "", sharedExercises
                )
                freshName = routine.name
                exCount = sharedExercises.size
            }
            val subtitle = getString(R.string.share_subtitle_routine, freshName, exCount)
            ShareActionBottomSheet.newInstanceForRoutine(routine.id, payload, subtitle)
                .show(childFragmentManager, "share_routine_sheet")
        }
    }

    private fun launchWorkout(
        routineId: Long?,
        sessionName: String,
        category: String?,
        exercises: ArrayList<String>,
        exerciseConfigsJson: String = ""
    ) {
        val context = requireContext()
        val activeDraft = ActiveWorkoutDraftStore.load(context)
        if (activeDraft != null) {
            val elapsedSec = ActiveWorkoutDraftStore.computeElapsedSeconds(
                activeDraft, SystemClock.elapsedRealtime(), System.currentTimeMillis()
            )
            val activeTitle = activeDraft.sessionName.ifEmpty { getString(R.string.workout_default_session) }
            val elapsedStr = UnitConverter.formatDuration(elapsedSec)
            AlertDialog.Builder(context)
                .setTitle(R.string.workout_active_conflict_title)
                .setMessage(getString(R.string.workout_active_conflict_msg, activeTitle, elapsedStr))
                .setPositiveButton(R.string.workout_active_conflict_resume) { _, _ ->
                    UiHelper.vibrateClick(context)
                    val resumeIntent = Intent(context, WorkoutActivity::class.java).apply {
                        putExtra(WorkoutActivity.EXTRA_SESSION_ID, activeDraft.sessionId)
                        addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    }
                    val options = ActivityOptionsCompat.makeCustomAnimation(
                        context, R.anim.slide_in_right, R.anim.slide_out_left
                    )
                    startActivity(resumeIntent, options.toBundle())
                }
                .setNegativeButton(R.string.workout_active_conflict_discard_new) { _, _ ->
                    UiHelper.vibrateSuccess(context)
                    RestTimerService.clearAllLiveNotifications(context)
                    viewModel.discardWorkoutSession(activeDraft.sessionId)
                    ActiveWorkoutDraftStore.clear(context)
                    (activity as? MainActivity)?.refreshActiveWorkoutMiniBar()
                    startWorkoutActivityNow(routineId, sessionName, category, exercises, exerciseConfigsJson)
                }
                .setNeutralButton(R.string.common_cancel) { _, _ -> UiHelper.vibrateClick(context) }
                .show()
            return
        }
        startWorkoutActivityNow(routineId, sessionName, category, exercises, exerciseConfigsJson)
    }

    private fun startWorkoutActivityNow(
        routineId: Long?,
        sessionName: String,
        category: String?,
        exercises: ArrayList<String>,
        exerciseConfigsJson: String?
    ) {
        val intent = Intent(requireContext(), WorkoutActivity::class.java).apply {
            if (routineId != null) putExtra("routine_id", routineId)
            putExtra("session_name", sessionName)
            putExtra("routine_category", category ?: "")
            putStringArrayListExtra("exercises", exercises)
            if (!exerciseConfigsJson.isNullOrEmpty()) {
                putExtra("exercise_configs_json", exerciseConfigsJson)
            }
        }
        val options = ActivityOptionsCompat.makeCustomAnimation(
            requireContext(), R.anim.slide_in_right, R.anim.slide_out_left
        )
        startActivity(intent, options.toBundle())
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()
}
