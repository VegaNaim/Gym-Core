package com.gymcore.app

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.Observer
import androidx.lifecycle.ViewModelProvider
import com.gymcore.app.data.local.RoutineCategory
import com.gymcore.app.data.local.SetLogEntity
import com.gymcore.app.data.local.SetType
import com.gymcore.app.data.repository.GymRepository
import com.gymcore.app.models.RoutineExerciseConfig
import com.gymcore.app.models.SetLog
import com.gymcore.app.service.RestTimerService
import com.gymcore.app.ui.ExerciseGuideBottomSheet
import com.gymcore.app.ui.WorkoutDialogsHelper
import com.gymcore.app.ui.WorkoutTimerController
import com.gymcore.app.ui.workout.ActiveExerciseBlockUi
import com.gymcore.app.ui.workout.ActiveSetRowUi
import com.gymcore.app.ui.workout.ActiveWorkoutActions
import com.gymcore.app.ui.workout.ActiveWorkoutComposeHost
import com.gymcore.app.ui.workout.ActiveWorkoutDraftStore
import com.gymcore.app.ui.workout.ActiveWorkoutUiState
import com.gymcore.app.ui.workout.ExerciseCatalogLinkHelper
import com.gymcore.app.ui.workout.ExercisePickerBottomSheet
import com.gymcore.app.ui.workout.LiveRoutineEditorDialog
import com.gymcore.app.ui.workout.RestTimerUiState
import com.gymcore.app.ui.workout.StopwatchUiState
import com.gymcore.app.ui.workout.WorkoutSessionMetadataDialog
import com.gymcore.app.util.DateTimeFormatHelper
import com.gymcore.app.util.PrCalculator
import com.gymcore.app.utils.HapticFeedbackHelper
import com.gymcore.app.utils.UiHelper
import com.gymcore.app.utils.UnitConverter
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

class WorkoutActivity : AppCompatActivity() {

    private class SetRowModel(
        val rowKey: String,
        var setLogId: Long,
        var completed: Boolean,
        var weightText: String,
        var repsText: String,
        var setType: SetType,
        var notes: String,
        var isPr: Boolean,
        var userEditedWeight: Boolean = false
    ) {
        fun toDraft(): ActiveWorkoutDraftStore.SetRowDraft =
            ActiveWorkoutDraftStore.SetRowDraft(
                setLogId, completed, weightText, repsText, setType.name, notes
            )
    }

    private class ExerciseBlockModel(
        val blockId: String,
        var exerciseName: String,
        restSeconds: Int,
        var targetReps: String,
        targetWeightKg: Double,
        var exerciseId: Long = 0L
    ) {
        var restSeconds: Int = max(5, min(600, restSeconds))
        var targetWeightKg: Double = max(0.0, targetWeightKg)
        val rows = ArrayList<SetRowModel>()
        var previousSets: List<SetLog> = emptyList()
        var prevLiveData: LiveData<List<SetLog>>? = null
        var prevObserver: Observer<List<SetLog>>? = null

        fun toDraft(): ActiveWorkoutDraftStore.ExerciseDraft =
            ActiveWorkoutDraftStore.ExerciseDraft(
                blockId, exerciseName, restSeconds, rows.map { it.toDraft() }
            )
    }

    private val keyCounter = AtomicInteger(1)
    private val uiStateLiveData = MutableLiveData(ActiveWorkoutUiState())

    private lateinit var viewModel: WorkoutViewModel
    private lateinit var timerController: WorkoutTimerController
    private var timerProxiesReady = false

    // Lightweight off-screen proxy views so WorkoutTimerController runs unmodified
    private lateinit var proxyChronometer: TextView
    private lateinit var proxyRestTimer: TextView
    private lateinit var proxyRestToggle: Button
    private lateinit var proxyBottomStartRest: View
    private lateinit var proxyBottomRestGroup: View
    private lateinit var proxyBottomRestTimer: TextView
    private lateinit var proxyRestMinus30: Button
    private lateinit var proxyRestMinus15: Button
    private lateinit var proxyRestMinus5: Button
    private lateinit var proxyRestPlus5: Button
    private lateinit var proxyRestPlus15: Button
    private lateinit var proxyRestPlus30: Button

    private var sessionId = -1L
    private var isSessionReady = false
    private var finishPending = false
    private var isFinishingSession = false
    private var currentUnit = UnitConverter.UNIT_KG
    private var routineId = -1L
    private var initialExerciseConfigsJson = ""
    private var pendingSessionName: String? = null
    private var sessionTitle = ""
    private var sessionCategory = ""
    private var sessionStartTimestamp = System.currentTimeMillis()
    private var userModifiedRoutineStructure = false

    private var prBannerText: String? = null
    private var prCelebrationKey = 0

    private lateinit var ringTonePicker: ActivityResultLauncher<Intent>
    private val uiHandler = Handler(Looper.getMainLooper())
    private val completedSetsToday = ArrayList<SetLog>()
    private val exerciseBlocks = ArrayList<ExerciseBlockModel>()

    private val hidePrBannerRunnable = Runnable {
        prBannerText = null
        publishUiState()
    }

    private val debouncedDraftSaveRunnable = Runnable { saveDraftNow(false) }

    private val workoutNotificationListener = RestTimerService.WorkoutDraftListener { updatedDraft ->
        if (isFinishing || isDestroyed || updatedDraft.sessionId != sessionId) {
            return@WorkoutDraftListener
        }
        if (::timerController.isInitialized) {
            timerController.restoreSessionClock(
                updatedDraft.timerStartElapsedRealtimeMs,
                updatedDraft.timerStartWallClockMs,
                updatedDraft.accumulatedPausedMs,
                updatedDraft.paused,
                updatedDraft.pausedAtElapsedRealtimeMs,
                updatedDraft.pausedAtWallClockMs
            )
        }
        publishUiState()
    }

    private val stopwatchUiTickRunnable = object : Runnable {
        override fun run() {
            if (!::timerController.isInitialized || !timerController.getStopwatchState().running) {
                return
            }
            if (isSessionReady) {
                publishUiState()
            }
            uiHandler.postDelayed(this, 60L)
        }
    }

    private val stopwatchUiListener = RestTimerService.StopwatchListener { state ->
        if (state.running) {
            uiHandler.removeCallbacks(stopwatchUiTickRunnable)
            uiHandler.post(stopwatchUiTickRunnable)
        } else {
            uiHandler.removeCallbacks(stopwatchUiTickRunnable)
        }
        if (isSessionReady) {
            publishUiState()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ringTonePicker = registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result ->
            if (result.resultCode != RESULT_OK || result.data == null) return@registerForActivityResult
            @Suppress("DEPRECATION")
            val selectedTone = result.data?.getParcelableExtra<Uri>(
                RingtoneManager.EXTRA_RINGTONE_PICKED_URI
            )
            getTimerPreferences().edit()
                .putString("tone_uri", selectedTone?.toString())
                .putBoolean("silent", selectedTone == null)
                .putBoolean("vibrate", selectedTone == null)
                .apply()
            Toast.makeText(
                this,
                if (selectedTone == null) getString(R.string.timer_sound_silent_toast)
                else getString(R.string.timer_sound_saved),
                Toast.LENGTH_SHORT
            ).show()
        }

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
            != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
                .launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }

        viewModel = ViewModelProvider(this)[WorkoutViewModel::class.java]
        currentUnit = UnitConverter.getPreferredUnit(this)
        sessionTitle = getString(R.string.workout_default_session)

        initTimerControllerProxies()

        setContentView(
            ActiveWorkoutComposeHost.createComposeView(this, uiStateLiveData, buildActions())
        )

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                minimizeWorkout()
            }
        })

        initializeOrRestoreSession(savedInstanceState)
        timerController.startSessionChronometer()
        publishUiState()
    }

    private fun initTimerControllerProxies() {
        proxyChronometer = createStateProxyTextView(this)
        proxyRestTimer = createStateProxyTextView(this)
        proxyRestToggle = object : Button(this) {
            override fun setText(text: CharSequence?, type: BufferType?) {
                super.setText(text, type)
                if (timerProxiesReady) {
                    publishUiState()
                }
            }
        }
        proxyBottomStartRest = createStateProxyView(this)
        proxyBottomRestGroup = createStateProxyView(this).apply { visibility = View.GONE }
        proxyBottomRestTimer = createStateProxyTextView(this)

        proxyRestMinus30 = Button(this)
        proxyRestMinus15 = Button(this)
        proxyRestMinus5 = Button(this)
        proxyRestPlus5 = Button(this)
        proxyRestPlus15 = Button(this)
        proxyRestPlus30 = Button(this)

        timerController = WorkoutTimerController(
            this, proxyChronometer, proxyRestTimer, proxyRestToggle
        )
        timerController.setBottomBarViews(
            proxyBottomStartRest, proxyBottomRestGroup, proxyBottomRestTimer
        )
        timerController.setupRestTimerControls(
            proxyRestMinus30, proxyRestMinus15, proxyRestMinus5,
            proxyRestPlus5, proxyRestPlus15, proxyRestPlus30
        )
        timerProxiesReady = true
    }

    private fun createStateProxyTextView(ctx: Context): TextView = object : TextView(ctx) {
        override fun setText(text: CharSequence?, type: BufferType?) {
            super.setText(text, type)
            if (timerProxiesReady) {
                publishUiState()
            }
        }
    }

    private fun createStateProxyView(ctx: Context): View = object : View(ctx) {
        override fun setVisibility(visibility: Int) {
            val changed = getVisibility() != visibility
            super.setVisibility(visibility)
            if (changed && timerProxiesReady) {
                publishUiState()
            }
        }
    }

    private fun buildActions(): ActiveWorkoutActions = object : ActiveWorkoutActions {
        override fun onBack() {
            UiHelper.vibrateClick(this@WorkoutActivity)
            minimizeWorkout()
        }

        override fun onEditSessionMetadata() {
            UiHelper.vibrateClick(this@WorkoutActivity)
            showEditSessionMetadataDialog()
        }

        override fun onToggleSessionPause() {
            UiHelper.vibrateClick(this@WorkoutActivity)
            if (timerController.isSessionPaused) {
                timerController.resumeSessionChronometer()
            } else {
                timerController.pauseSessionChronometer()
            }
            publishUiState()
            saveDraftNow(true)
        }

        override fun onEditSessionTime() {
            UiHelper.vibrateClick(this@WorkoutActivity)
            val currentSeconds = if (::timerController.isInitialized) timerController.getElapsedSeconds() else 0L
            WorkoutDialogsHelper.showSessionElapsedTimePickerDialog(
                this@WorkoutActivity, currentSeconds
            ) { newSeconds ->
                if (::timerController.isInitialized) {
                    timerController.setElapsedSecondsManually(newSeconds)
                    publishUiState()
                    saveDraftNow(true)
                    if (sessionId > 0L) {
                        sessionStartTimestamp = timerController.getSessionStartWallClockMillis()
                        viewModel.updateWorkoutSessionMetadata(
                            sessionId, sessionTitle.trim(), sessionCategory, sessionStartTimestamp
                        )
                    }
                    UiHelper.showToast(
                        this@WorkoutActivity,
                        getString(R.string.workout_timer_updated_toast, UnitConverter.formatDuration(newSeconds))
                    )
                }
            }
        }

        override fun onOpenLiveRoutineEditor() {
            UiHelper.vibrateClick(this@WorkoutActivity)
            openLiveRoutineEditor()
        }

        override fun onOpenPlateCalculator() {
            UiHelper.vibrateClick(this@WorkoutActivity)
            WorkoutDialogsHelper.showPlateCalculatorDialog(
                this@WorkoutActivity, currentUnit, 0.0, ::applyUnitChange
            )
        }

        override fun onToggleUnit() {
            toggleWorkoutUnit()
        }

        override fun onAddExercise() {
            ExercisePickerBottomSheet.show(supportFragmentManager) { exerciseId, name ->
                userModifiedRoutineStructure = true
                addExerciseBlockInternal(
                    UUID.randomUUID().toString(),
                    name,
                    90,
                    RoutineExerciseConfig.DEFAULT_TARGET_REPS,
                    0.0,
                    emptyList(),
                    false,
                    exerciseId
                )
                saveDraftNow(false)
                publishUiState()
            }
        }

        override fun onFinishWorkout() {
            UiHelper.vibrateSuccess(this@WorkoutActivity)
            handleFinishWorkoutRequested()
        }

        override fun onDiscardWorkout() {
            UiHelper.vibrateClick(this@WorkoutActivity)
            WorkoutDialogsHelper.showDiscardWorkoutConfirmation(
                this@WorkoutActivity, ::discardAndCloseSession
            )
        }

        override fun onPickRestTimerDuration() {
            UiHelper.vibrateClick(this@WorkoutActivity)
            val currentRest = proxyRestTimer.text?.toString() ?: "1:30"
            val curSec = WorkoutTimerController.parseRestToSeconds(currentRest, 90)
            WorkoutDialogsHelper.showRestDurationPickerDialog(
                this@WorkoutActivity, curSec, timerController, false
            ) { pickedSec ->
                timerController.setRestTimerManually(pickedSec * 1000L)
                publishUiState()
                UiHelper.showToast(
                    this@WorkoutActivity,
                    getString(
                        R.string.workout_rest_updated_toast,
                        WorkoutTimerController.formatRestSecondsMmSs(pickedSec)
                    )
                )
            }
        }

        override fun onToggleRestTimer() {
            proxyRestToggle.performClick()
            publishUiState()
        }

        override fun onOpenTimerSoundOptions() {
            UiHelper.vibrateClick(this@WorkoutActivity)
            WorkoutDialogsHelper.showTimerSoundOptionsDialog(
                this@WorkoutActivity, getTimerPreferences(), ringTonePicker
            )
        }

        override fun onAdjustRestTimer(deltaSeconds: Int) {
            when (deltaSeconds) {
                -30 -> proxyRestMinus30.performClick()
                -15 -> proxyRestMinus15.performClick()
                -5 -> proxyRestMinus5.performClick()
                5 -> proxyRestPlus5.performClick()
                15 -> proxyRestPlus15.performClick()
                30 -> proxyRestPlus30.performClick()
            }
            publishUiState()
        }

        override fun onBottomStartOrPickRest() {
            UiHelper.vibrateClick(this@WorkoutActivity)
            val currentRest = proxyRestTimer.text?.toString() ?: "1:30"
            val curSec = WorkoutTimerController.parseRestToSeconds(currentRest, 90)
            WorkoutDialogsHelper.showRestDurationPickerDialog(
                this@WorkoutActivity, curSec, timerController, false
            ) { pickedSec ->
                timerController.startRestTimer(pickedSec * 1000L, null)
                publishUiState()
                UiHelper.showToast(
                    this@WorkoutActivity,
                    getString(
                        R.string.workout_rest_updated_toast,
                        WorkoutTimerController.formatRestSecondsMmSs(pickedSec)
                    )
                )
            }
        }

        override fun onBottomSkipRest() {
            UiHelper.vibrateClick(this@WorkoutActivity)
            timerController.stopRestTimer()
            proxyBottomRestGroup.visibility = View.GONE
            proxyBottomStartRest.visibility = View.VISIBLE
            publishUiState()
        }

        override fun onOpenStopwatch() {
            UiHelper.vibrateClick(this@WorkoutActivity)
            val currentRest = proxyRestTimer.text?.toString() ?: "1:30"
            val curSec = WorkoutTimerController.parseRestToSeconds(currentRest, 90)
            WorkoutDialogsHelper.showRestDurationPickerDialog(
                this@WorkoutActivity, curSec, timerController, true
            ) { pickedSec ->
                timerController.startRestTimer(pickedSec * 1000L, null)
                publishUiState()
            }
        }

        override fun onToggleStopwatchPause() {
            UiHelper.vibrateClick(this@WorkoutActivity)
            val st = timerController.getStopwatchState()
            when {
                st.running -> timerController.pauseStopwatch()
                st.paused -> timerController.resumeStopwatch()
                else -> timerController.startStopwatch()
            }
            publishUiState()
        }

        override fun onResetStopwatch() {
            UiHelper.vibrateClick(this@WorkoutActivity)
            timerController.resetStopwatch()
            publishUiState()
        }

        override fun onRenameExercise(blockId: String) {
            val block = findBlockById(blockId) ?: return
            UiHelper.vibrateClick(this@WorkoutActivity)
            showRenameExerciseDialog(block)
        }

        override fun onOpenExerciseGuide(blockId: String) {
            val block = findBlockById(blockId) ?: return
            UiHelper.vibrateClick(this@WorkoutActivity)
            ExerciseGuideBottomSheet.newInstance(block.exerciseName)
                .show(supportFragmentManager, "exercise_guide")
        }

        override fun onMoveExerciseUp(blockId: String) {
            val idx = findBlockIndex(blockId)
            if (idx <= 0) return
            UiHelper.vibrateClick(this@WorkoutActivity)
            val moved = exerciseBlocks.removeAt(idx)
            exerciseBlocks.add(idx - 1, moved)
            userModifiedRoutineStructure = true
            saveDraftNow(false)
            publishUiState()
        }

        override fun onMoveExerciseDown(blockId: String) {
            val idx = findBlockIndex(blockId)
            if (idx < 0 || idx >= exerciseBlocks.size - 1) return
            UiHelper.vibrateClick(this@WorkoutActivity)
            val moved = exerciseBlocks.removeAt(idx)
            exerciseBlocks.add(idx + 1, moved)
            userModifiedRoutineStructure = true
            saveDraftNow(false)
            publishUiState()
        }

        override fun onRemoveExercise(blockId: String) {
            val block = findBlockById(blockId) ?: return
            UiHelper.vibrateClick(this@WorkoutActivity)
            AlertDialog.Builder(this@WorkoutActivity)
                .setTitle(R.string.dialog_remove_exercise_title)
                .setMessage(getString(R.string.dialog_remove_exercise_message, block.exerciseName))
                .setPositiveButton(R.string.common_remove) { _, _ ->
                    UiHelper.vibrateSuccess(this@WorkoutActivity)
                    removeBlockAndDeleteSets(block)
                    userModifiedRoutineStructure = true
                    saveDraftNow(true)
                    publishUiState()
                }
                .setNegativeButton(R.string.common_cancel, null)
                .show()
        }

        override fun onPickExerciseRest(blockId: String) {
            val block = findBlockById(blockId) ?: return
            UiHelper.vibrateClick(this@WorkoutActivity)
            WorkoutDialogsHelper.showRestDurationPickerDialog(
                this@WorkoutActivity, block.restSeconds
            ) { pickedSec ->
                block.restSeconds = pickedSec
                if (::timerController.isInitialized) {
                    timerController.previewRestForExercise(pickedSec, block.exerciseName)
                }
                saveDraftNow(false)
                publishUiState()
            }
        }

        override fun onPickSetType(blockId: String, setIndex: Int) {
            val block = findBlockById(blockId) ?: return
            if (setIndex !in block.rows.indices) return
            val row = block.rows[setIndex]
            UiHelper.vibrateClick(this@WorkoutActivity)
            WorkoutDialogsHelper.showSetTypePickerDialog(this@WorkoutActivity, row.setType) { picked ->
                row.setType = picked
                if (row.completed && row.setLogId > 0L) {
                    viewModel.updateSetType(row.setLogId, picked.name)
                }
                scheduleDraftSave()
                publishUiState()
            }
        }

        override fun onWeightChange(blockId: String, setIndex: Int, value: String) {
            val block = findBlockById(blockId) ?: return
            if (setIndex !in block.rows.indices) return
            val row = block.rows[setIndex]
            row.weightText = value
            row.userEditedWeight = true
            syncCompletedSetIfValid(row, setIndex + 1)
            scheduleDraftSave()
            publishUiState()
        }

        override fun onCopyPreviousSet(blockId: String, setIndex: Int) {
            val block = findBlockById(blockId) ?: return
            if (setIndex !in block.rows.indices) return
            val prev = findPreviousSetForIndex(block.previousSets, setIndex) ?: return
            val row = block.rows[setIndex]
            row.weightText = formatCompactWeight(UnitConverter.fromStorageKg(prev.weightKg, currentUnit))
            row.repsText = prev.reps.toString()
            row.userEditedWeight = true
            syncCompletedSetIfValid(row, setIndex + 1)
            scheduleDraftSave()
            publishUiState()
        }

        override fun onRepsChange(blockId: String, setIndex: Int, value: String) {
            val block = findBlockById(blockId) ?: return
            if (setIndex !in block.rows.indices) return
            val row = block.rows[setIndex]
            row.repsText = value
            syncCompletedSetIfValid(row, setIndex + 1)
            scheduleDraftSave()
            publishUiState()
        }

        override fun onToggleSetCompleted(blockId: String, setIndex: Int) {
            val block = findBlockById(blockId) ?: return
            if (setIndex !in block.rows.indices) return
            toggleSetCompletion(block, setIndex)
        }

        override fun onSetNoteChange(blockId: String, setIndex: Int, value: String) {
            val block = findBlockById(blockId) ?: return
            if (setIndex !in block.rows.indices) return
            val row = block.rows[setIndex]
            row.notes = value
            syncCompletedSetIfValid(row, setIndex + 1)
            scheduleDraftSave()
            publishUiState()
        }

        override fun onAddSet(blockId: String) {
            val block = findBlockById(blockId) ?: return
            UiHelper.vibrateClick(this@WorkoutActivity)
            var copyW = ""
            var copyR = ""
            if (block.rows.isNotEmpty()) {
                val last = block.rows.last()
                copyW = last.weightText
                copyR = last.repsText
            } else if (block.targetWeightKg > 0.0) {
                copyW = formatCompactWeight(UnitConverter.fromStorageKg(block.targetWeightKg, currentUnit))
            }
            block.rows.add(SetRowModel(nextKey("row"), -1L, false, copyW, copyR, SetType.NORMAL, "", false))
            scheduleDraftSave()
            publishUiState()
        }

        override fun onPromptRemoveSet(blockId: String) {
            val block = findBlockById(blockId) ?: return
            if (block.rows.isEmpty()) return
            showPickSetToRemoveDialog(block)
        }
    }

    private fun publishUiState() {
        if (isFinishing || isDestroyed) return
        val chronoText = if (::proxyChronometer.isInitialized && !proxyChronometer.text.isNullOrEmpty()) {
            proxyChronometer.text.toString()
        } else {
            "00:00:00"
        }

        val sessionPaused = ::timerController.isInitialized && timerController.isSessionPaused
        val elapsed = if (::timerController.isInitialized) timerController.getElapsedSeconds() else 0L
        val pauseLabelRes = if (sessionPaused) {
            if (elapsed == 0L) R.string.workout_timer_start else R.string.minibar_resume
        } else {
            R.string.minibar_pause
        }

        val restText = if (::proxyRestTimer.isInitialized && !proxyRestTimer.text.isNullOrEmpty()) {
            proxyRestTimer.text.toString()
        } else {
            "01:30"
        }
        val restToggleLabel = if (::proxyRestToggle.isInitialized && !proxyRestToggle.text.isNullOrEmpty()) {
            proxyRestToggle.text.toString()
        } else {
            getString(R.string.workout_rest_start)
        }
        val bottomRestActive = ::proxyBottomRestGroup.isInitialized &&
            proxyBottomRestGroup.visibility == View.VISIBLE
        val bottomRestText = if (::proxyBottomRestTimer.isInitialized && !proxyBottomRestTimer.text.isNullOrEmpty()) {
            proxyBottomRestTimer.text.toString()
        } else {
            restText
        }

        val restRunning = getString(R.string.workout_rest_pause).equals(restToggleLabel, ignoreCase = true)
        val unitLower = currentUnit.lowercase(Locale.US)

        val blockUis = exerciseBlocks.mapIndexed { i, block ->
            val rowUis = block.rows.mapIndexed { rIdx, r ->
                val prev = findPreviousSetForIndex(block.previousSets, rIdx)
                val prevText = if (prev != null) {
                    val prevW = UnitConverter.fromStorageKg(prev.weightKg, currentUnit)
                    "${formatCompactWeight(prevW)}×${prev.reps}"
                } else {
                    "—"
                }
                ActiveSetRowUi(
                    r.rowKey,
                    rIdx + 1,
                    getString(r.setType.labelRes),
                    r.setType == SetType.WARMUP,
                    prevText,
                    r.weightText,
                    r.repsText,
                    r.completed,
                    r.isPr,
                    r.notes
                )
            }
            ActiveExerciseBlockUi(
                block.blockId,
                block.exerciseName,
                WorkoutTimerController.formatRestSecondsMmSs(block.restSeconds),
                i > 0,
                i < exerciseBlocks.size - 1,
                rowUis
            )
        }

        val swState = if (::timerController.isInitialized) {
            timerController.getStopwatchState()
        } else {
            RestTimerService.StopwatchState(0L, false, false, 0L, 0L, emptyList())
        }
        val swFormatted = WorkoutTimerController.formatStopwatchCentiseconds(swState.elapsedMs)

        uiStateLiveData.value = ActiveWorkoutUiState(
            sessionTitle,
            buildSessionMetaText(),
            chronoText,
            sessionPaused,
            getString(pauseLabelRes),
            unitLower,
            prBannerText,
            prCelebrationKey,
            RestTimerUiState(
                restText,
                restToggleLabel,
                restRunning,
                bottomRestActive,
                bottomRestText
            ),
            blockUis,
            StopwatchUiState(
                swState.isActive,
                swState.running,
                swState.paused,
                swFormatted
            )
        )
    }

    private fun buildSessionMetaText(): String {
        val dateTimeStr = DateTimeFormatHelper.formatDateTime(sessionStartTimestamp)
        val cat = RoutineCategory.fromRaw(sessionCategory)
        return if (cat != RoutineCategory.NONE) {
            "${getString(cat.labelRes)} · $dateTimeStr"
        } else {
            dateTimeStr
        }
    }

    // ==================== SET COMPLETION, EDITING & PRs ====================

    private fun toggleSetCompletion(block: ExerciseBlockModel, setIndex: Int) {
        val row = block.rows[setIndex]
        if (row.completed) {
            UiHelper.vibrateClick(this)
            if (row.setLogId > 0L) {
                viewModel.deleteSet(row.setLogId)
            }
            row.setLogId = -1L
            row.completed = false
            row.isPr = false
            scheduleDraftSave()
            publishUiState()
            return
        }

        if (sessionId <= 0L) return

        val rawW = row.weightText.trim().replace(',', '.')
        val rawR = row.repsText.trim()
        if (rawW.isEmpty() || rawR.isEmpty()) {
            UiHelper.showToast(this, getString(R.string.toast_enter_weight_reps))
            return
        }
        val weightDisplay: Double
        val reps: Int
        try {
            weightDisplay = rawW.toDouble()
            reps = rawR.toInt()
        } catch (_: NumberFormatException) {
            UiHelper.showToast(this, getString(R.string.toast_invalid_number))
            return
        }
        if (!weightDisplay.isFinite() || weightDisplay < 0.0 || reps <= 0) {
            UiHelper.showToast(this, getString(R.string.toast_must_be_positive))
            return
        }

        val weightKg = UnitConverter.toStorageKg(weightDisplay, currentUnit)
        val setNumber = setIndex + 1
        row.completed = true
        HapticFeedbackHelper.setCompleted(this)
        publishUiState()

        timerController.startRestTimer(block.restSeconds * 1000L, block.exerciseName)

        viewModel.logSet(
            sessionId, block.exerciseName, setNumber, weightKg, reps, row.setType.name, block.exerciseId
        ) { result ->
            if (isFinishing || isDestroyed) return@logSet
            if (result != null && result.id > 0L) {
                row.setLogId = result.id
                if (row.notes.trim().isNotEmpty()) {
                    viewModel.updateSetWithNotes(
                        result.id, weightKg, reps, setNumber, row.notes.trim()
                    )
                }
                if (result.personalRecords?.hasAny() == true) {
                    row.isPr = true
                    showPrBanner(result.personalRecords)
                }
            }
            saveDraftNow(false)
            publishUiState()
        }
    }

    private fun syncCompletedSetIfValid(row: SetRowModel, setNumber: Int) {
        if (!row.completed || row.setLogId <= 0L) return
        val rawW = row.weightText.trim().replace(',', '.')
        val rawR = row.repsText.trim()
        if (rawW.isEmpty() || rawR.isEmpty()) return
        try {
            val wDisplay = rawW.toDouble()
            val reps = rawR.toInt()
            if (wDisplay.isFinite() && wDisplay >= 0.0 && reps > 0) {
                val wKg = UnitConverter.toStorageKg(wDisplay, currentUnit)
                viewModel.updateSetWithNotes(row.setLogId, wKg, reps, setNumber, row.notes.trim())
            }
        } catch (_: NumberFormatException) {
        }
    }

    private fun showPickSetToRemoveDialog(block: ExerciseBlockModel) {
        UiHelper.vibrateClick(this)
        val unitSuffix = if (UnitConverter.UNIT_LB == currentUnit) "lb" else "kg"
        val items = Array<CharSequence>(block.rows.size) { i ->
            val r = block.rows[i]
            val hasData = r.weightText.trim().isNotEmpty() || r.repsText.trim().isNotEmpty()
            if (hasData) {
                getString(
                    R.string.workout_remove_set_row_format,
                    i + 1,
                    r.weightText.trim().ifEmpty { "0" },
                    unitSuffix,
                    r.repsText.trim().ifEmpty { "0" }
                )
            } else {
                getString(R.string.workout_remove_set_row_empty, i + 1)
            }
        }

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.workout_remove_set_dialog_title, block.exerciseName))
            .setItems(items) { _, which ->
                if (which in block.rows.indices) {
                    val removed = block.rows.removeAt(which)
                    if (removed.setLogId > 0L) {
                        viewModel.deleteSet(removed.setLogId)
                    }
                    for (i in which until block.rows.size) {
                        syncCompletedSetIfValid(block.rows[i], i + 1)
                    }
                    UiHelper.vibrateSuccess(this)
                    Toast.makeText(this, getString(R.string.toast_set_deleted), Toast.LENGTH_SHORT).show()
                    saveDraftNow(false)
                    publishUiState()
                }
            }
            .setNegativeButton(R.string.common_cancel, null)
            .show()
    }

    private fun showRenameExerciseDialog(block: ExerciseBlockModel) {
        val themedCtx = androidx.appcompat.view.ContextThemeWrapper(
            this, R.style.ThemeOverlay_GymCore_WorkoutInputs
        )
        val input = EditText(themedCtx).apply {
            isSingleLine = true
            setText(block.exerciseName)
            setSelection(length())
            setHint(R.string.hint_exercise_name)
            setTextColor(ContextCompat.getColor(this@WorkoutActivity, R.color.text_primary))
            setHintTextColor(ContextCompat.getColor(this@WorkoutActivity, R.color.text_muted))
            background = ContextCompat.getDrawable(this@WorkoutActivity, R.drawable.bg_input_rounded)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            UiHelper.applyModuleEditTextTint(this, R.color.accent_workout, R.drawable.cursor_workout)
        }

        val container = LinearLayout(this).apply {
            setPadding(dp(20), dp(10), dp(20), dp(4))
            addView(
                input,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.common_edit)
            .setView(container)
            .setNegativeButton(R.string.common_cancel, null)
            .setPositiveButton(R.string.common_save, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val updated = input.text.toString().trim()
                if (updated.isEmpty()) {
                    input.error = getString(R.string.error_enter_name)
                    return@setOnClickListener
                }
                if (updated != block.exerciseName) {
                    dialog.dismiss()
                    ExerciseCatalogLinkHelper.handleExerciseRename(this, updated) { resolvedId, finalName ->
                        renameExerciseBlock(block, finalName, resolvedId)
                        userModifiedRoutineStructure = true
                        saveDraftNow(false)
                        publishUiState()
                    }
                    return@setOnClickListener
                }
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun renameExerciseBlock(block: ExerciseBlockModel, newName: String, newExerciseId: Long = 0L) {
        val oldName = block.exerciseName
        block.exerciseName = newName
        block.exerciseId = newExerciseId
        if (sessionId > 0L) {
            viewModel.renameSessionExercise(sessionId, oldName, newName, newExerciseId)
        }
        if (routineId > 0L) {
            viewModel.renameRoutineExercise(routineId, oldName, newName)
        }
        attachPreviousSetsObserver(block)
    }

    private fun removeBlockAndDeleteSets(block: ExerciseBlockModel) {
        detachPreviousSetsObserver(block)
        for (r in block.rows) {
            if (r.setLogId > 0L) {
                viewModel.deleteSet(r.setLogId)
            }
        }
        exerciseBlocks.remove(block)
    }

    private fun clearAllBlocks() {
        for (block in exerciseBlocks) {
            detachPreviousSetsObserver(block)
        }
        exerciseBlocks.clear()
    }

    private fun findPreviousSetForIndex(previousSets: List<SetLog>, setIndex: Int): SetLog? {
        if (previousSets.isEmpty()) return null
        val targetSetNumber = setIndex + 1
        return previousSets.firstOrNull { it.setNumber == targetSetNumber }
            ?: previousSets.getOrNull(setIndex)
    }

    private fun attachPreviousSetsObserver(block: ExerciseBlockModel) {
        detachPreviousSetsObserver(block)
        if (sessionId <= 0L || block.exerciseName.trim().isEmpty()) return
        val ld = viewModel.observePreviousSessionSets(block.exerciseName, sessionId, block.exerciseId)
        val obs = Observer<List<SetLog>> { list ->
            val prevList = list ?: emptyList()
            block.previousSets = prevList
            // Preload exact per-set-number previous weights into uncompleted, unedited rows
            if (prevList.isNotEmpty()) {
                for (rIdx in block.rows.indices) {
                    val row = block.rows[rIdx]
                    if (!row.completed && !row.userEditedWeight) {
                        val prev = findPreviousSetForIndex(prevList, rIdx)
                        if (prev != null && prev.weightKg > 0.0) {
                            row.weightText = formatCompactWeight(
                                UnitConverter.fromStorageKg(prev.weightKg, currentUnit)
                            )
                        }
                    }
                }
            }
            publishUiState()
        }
        block.prevLiveData = ld
        block.prevObserver = obs
        ld.observe(this, obs)
    }

    private fun detachPreviousSetsObserver(block: ExerciseBlockModel) {
        val obs = block.prevObserver
        if (obs != null) {
            block.prevLiveData?.removeObserver(obs)
        }
        block.prevLiveData = null
        block.prevObserver = null
    }

    private fun addExerciseBlockInternal(
        blockId: String,
        exerciseName: String,
        restSeconds: Int,
        targetReps: String,
        targetWeightKg: Double,
        initialRows: List<ActiveWorkoutDraftStore.SetRowDraft>,
        fromDraft: Boolean,
        exerciseId: Long = 0L
    ) {
        val block = ExerciseBlockModel(
            blockId, exerciseName, restSeconds, targetReps, targetWeightKg, exerciseId
        )
        if (initialRows.isNotEmpty()) {
            for (d in initialRows) {
                block.rows.add(
                    SetRowModel(
                        nextKey("row"),
                        d.setLogId,
                        d.completed,
                        d.weightText ?: "",
                        d.repsText ?: "",
                        SetType.fromValue(d.setType),
                        d.notes ?: "",
                        false,
                        userEditedWeight = d.completed
                    )
                )
            }
        } else if (!fromDraft) {
            val initialWeight = if (targetWeightKg > 0.0) {
                formatCompactWeight(UnitConverter.fromStorageKg(targetWeightKg, currentUnit))
            } else ""
            repeat(3) {
                block.rows.add(SetRowModel(nextKey("row"), -1L, false, initialWeight, "", SetType.NORMAL, "", false))
            }
        }
        val isFirstBlock = exerciseBlocks.isEmpty()
        exerciseBlocks.add(block)
        if (isFirstBlock && ::timerController.isInitialized) {
            timerController.previewRestForExercise(block.restSeconds, block.exerciseName)
        }
        attachPreviousSetsObserver(block)
    }

    private fun loadConfiguredExerciseBlock(cfg: RoutineExerciseConfig) {
        val count = max(1, min(12, cfg.targetSets))
        val initialWeight = if (cfg.targetWeightKg > 0.0) {
            formatCompactWeight(UnitConverter.fromStorageKg(cfg.targetWeightKg, currentUnit))
        } else ""
        val rows = List(count) {
            ActiveWorkoutDraftStore.SetRowDraft(-1L, false, initialWeight, "", SetType.NORMAL.name, "")
        }
        addExerciseBlockInternal(
            UUID.randomUUID().toString(),
            cfg.name,
            cfg.restSeconds,
            cfg.targetReps,
            cfg.targetWeightKg,
            rows,
            true,
            cfg.exerciseId
        )
    }

    // ==================== LIVE ROUTINE EDITOR & DRAFTS ====================

    private fun openLiveRoutineEditor() {
        val current = exportExerciseDrafts()
        val currentName = sessionTitle.trim().ifEmpty { getString(R.string.workout_default_session) }
        LiveRoutineEditorDialog.show(this, currentName, current) { updatedSessionName, items ->
            val nameChanged = updatedSessionName != currentName
            if (nameChanged) {
                sessionTitle = updatedSessionName
                userModifiedRoutineStructure = true
                if (sessionId > 0L) {
                    viewModel.updateWorkoutSessionName(sessionId, updatedSessionName)
                } else {
                    pendingSessionName = updatedSessionName
                }
            }
            val exercisesChanged = applyLiveEdits(items)
            if (nameChanged || exercisesChanged) {
                userModifiedRoutineStructure = true
                saveDraftNow(true)
                publishUiState()
                UiHelper.showToast(this, getString(R.string.workout_live_edit_saved_toast))
            }
        }
    }

    private fun applyLiveEdits(items: List<ActiveWorkoutDraftStore.LiveEditItem>): Boolean {
        val existingById = exerciseBlocks.associateBy { it.blockId }
        val nextOrder = ArrayList<ExerciseBlockModel>(items.size)
        val retainedIds = HashSet<String>()
        var changed = false

        for (item in items) {
            val cleanName = item.name.trim()
            if (cleanName.isEmpty()) continue

            val existing = item.blockId?.let { existingById[it] }
            if (existing != null) {
                retainedIds.add(existing.blockId)
                if (existing.exerciseName != cleanName) {
                    renameExerciseBlock(existing, cleanName)
                    changed = true
                }
                nextOrder.add(existing)
            } else {
                val added = ExerciseBlockModel(
                    UUID.randomUUID().toString(),
                    cleanName,
                    if (item.restSeconds > 0) item.restSeconds else 90,
                    RoutineExerciseConfig.DEFAULT_TARGET_REPS,
                    0.0
                )
                repeat(3) {
                    added.rows.add(SetRowModel(nextKey("row"), -1L, false, "", "", SetType.NORMAL, "", false))
                }
                attachPreviousSetsObserver(added)
                nextOrder.add(added)
                changed = true
            }
        }

        for (old in ArrayList(exerciseBlocks)) {
            if (old.blockId !in retainedIds) {
                removeBlockAndDeleteSets(old)
                changed = true
            }
        }

        if (!changed && nextOrder.size == exerciseBlocks.size) {
            for (i in nextOrder.indices) {
                if (nextOrder[i].blockId != exerciseBlocks[i].blockId) {
                    changed = true
                    break
                }
            }
        } else {
            changed = true
        }

        exerciseBlocks.clear()
        exerciseBlocks.addAll(nextOrder)
        return changed
    }

    private fun exportExerciseDrafts(): List<ActiveWorkoutDraftStore.ExerciseDraft> =
        exerciseBlocks.map { it.toDraft() }

    private fun exportCurrentRoutineConfigs(): List<RoutineExerciseConfig> =
        exerciseBlocks.map { block ->
            val sets = max(1, block.rows.size)
            var weightKg = block.targetWeightKg
            for (r in block.rows) {
                val parsed = parsePositiveWeight(r.weightText)
                if (parsed > 0.0) {
                    weightKg = UnitConverter.toStorageKg(parsed, currentUnit)
                    break
                }
            }
            RoutineExerciseConfig(block.exerciseName, sets, block.targetReps, block.restSeconds, weightKg)
        }

    private fun restoreFromDraft(
        drafts: List<ActiveWorkoutDraftStore.ExerciseDraft>,
        roomSets: List<SetLogEntity>,
        draftUnit: String
    ) {
        val roomById = roomSets.filter { !it.isDeleted && it.id > 0L }.associateBy { it.id }
        val matchedRoomIds = HashSet<Long>()
        val needsUnitConversion = !draftUnit.equals(currentUnit, ignoreCase = true)

        clearAllBlocks()
        for (exDraft in drafts) {
            val reconciled = ArrayList<ActiveWorkoutDraftStore.SetRowDraft>()
            for (rowDraft in exDraft.rows) {
                if (rowDraft.completed && rowDraft.setLogId > 0L) {
                    val roomEntity = roomById[rowDraft.setLogId]
                    if (roomEntity != null) {
                        matchedRoomIds.add(roomEntity.id)
                        reconciled.add(setLogEntityToDraft(roomEntity))
                        continue
                    }
                }
                var wText = rowDraft.weightText ?: ""
                if (needsUnitConversion && wText.trim().isNotEmpty()) {
                    try {
                        val valNum = wText.trim().replace(',', '.').toDouble()
                        val kg = UnitConverter.toStorageKg(valNum, draftUnit)
                        wText = formatCompactWeight(UnitConverter.fromStorageKg(kg, currentUnit))
                    } catch (_: NumberFormatException) {
                    }
                }
                reconciled.add(
                    ActiveWorkoutDraftStore.SetRowDraft(
                        rowDraft.setLogId,
                        rowDraft.completed,
                        wText,
                        rowDraft.repsText ?: "",
                        rowDraft.setType,
                        rowDraft.notes ?: ""
                    )
                )
            }
            addExerciseBlockInternal(
                exDraft.blockId, exDraft.name, exDraft.restSeconds,
                RoutineExerciseConfig.DEFAULT_TARGET_REPS, 0.0, reconciled, true
            )
        }

        val orphanByEx = LinkedHashMap<String, MutableList<SetLogEntity>>()
        for (s in roomSets) {
            if (s.isDeleted || s.id in matchedRoomIds) continue
            val clean = s.exerciseName.trim()
            if (clean.isEmpty()) continue
            orphanByEx.getOrPut(clean) { ArrayList() }.add(s)
        }
        for ((exName, list) in orphanByEx) {
            addExerciseBlockInternal(
                UUID.randomUUID().toString(), exName, 90,
                RoutineExerciseConfig.DEFAULT_TARGET_REPS, 0.0, list.map(::setLogEntityToDraft), true
            )
        }
    }

    private fun restoreExerciseBlocksFromRoom(
        sets: List<SetLogEntity>,
        fallbackExercises: List<String>?,
        fallbackRests: List<String>?
    ) {
        val setsByKey = LinkedHashMap<String, MutableList<SetLogEntity>>()
        val nameByKey = LinkedHashMap<String, String>()
        val restByKey = HashMap<String, String>()

        if (fallbackExercises != null) {
            for (i in fallbackExercises.indices) {
                val ex = fallbackExercises[i].trim()
                if (ex.isEmpty()) continue
                val key = ex.lowercase(Locale.US)
                nameByKey[key] = ex
                setsByKey[key] = ArrayList()
                fallbackRests?.getOrNull(i)?.let { restByKey[key] = it }
            }
        }
        for (entity in sets) {
            if (entity.isDeleted) continue
            val clean = entity.exerciseName.trim()
            if (clean.isEmpty()) continue
            val key = clean.lowercase(Locale.US)
            if (key !in nameByKey) {
                nameByKey[key] = clean
            }
            setsByKey.getOrPut(key) { ArrayList() }.add(entity)
        }

        clearAllBlocks()
        for ((key, name) in nameByKey) {
            val restSec = WorkoutTimerController.parseRestToSeconds(restByKey[key], 90)
            val rows = setsByKey[key]?.map(::setLogEntityToDraft) ?: emptyList()
            addExerciseBlockInternal(
                UUID.randomUUID().toString(), name, restSec,
                RoutineExerciseConfig.DEFAULT_TARGET_REPS, 0.0, rows, rows.isNotEmpty()
            )
        }
    }

    private fun setLogEntityToDraft(s: SetLogEntity): ActiveWorkoutDraftStore.SetRowDraft {
        val dispW = UnitConverter.fromStorageKg(s.weightKg, currentUnit)
        val wText = if (dispW > 0.0) formatCompactWeight(dispW) else "0"
        val rText = if (s.reps > 0) s.reps.toString() else ""
        return ActiveWorkoutDraftStore.SetRowDraft(
            s.id, s.isCompleted, wText, rText, s.setType, s.notes
        )
    }

    // ==================== SESSION LIFECYCLE & PERSISTENCE ====================

    private fun minimizeWorkout() {
        saveDraftNow(true)
        UiHelper.showTopToast(this, getString(R.string.workout_minimized_toast))
        finish()
    }

    private fun discardAndCloseSession() {
        if (isFinishingSession) return
        isFinishingSession = true
        uiHandler.removeCallbacks(debouncedDraftSaveRunnable)
        timerController.stopSessionChronometer()
        timerController.stopRestTimer()
        ActiveWorkoutDraftStore.clear(this)
        RestTimerService.clearAllLiveNotifications(this)
        if (sessionId > 0L) {
            viewModel.discardWorkoutSession(sessionId)
        }
        finish()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (::timerController.isInitialized) {
            timerController.refreshSessionChronometerNow()
            publishUiState()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        saveDraftNow(true)
        outState.putLong(EXTRA_SESSION_ID, sessionId)
        outState.putLong(STATE_ROUTINE_ID, routineId)
        outState.putString(STATE_SESSION_NAME, sessionTitle)
        if (::timerController.isInitialized) {
            outState.putLong(STATE_SESSION_START_ELAPSED, timerController.getSessionStartElapsedRealtime())
            outState.putLong(STATE_ACCUMULATED_PAUSED_MS, timerController.getAccumulatedPausedMillis())
        }
        outState.putBoolean(STATE_MODIFIED_ROUTINE, userModifiedRoutineStructure)
        outState.putString(STATE_SESSION_CATEGORY, sessionCategory)
        outState.putLong(STATE_SESSION_START_TS, sessionStartTimestamp)
        outState.putStringArrayList(STATE_EXERCISE_NAMES, ArrayList(getCurrentExerciseNames()))
        outState.putStringArrayList(STATE_EXERCISE_RESTS, ArrayList(getCurrentExerciseRests()))
        outState.putString(STATE_EXERCISE_CONFIGS_JSON, initialExerciseConfigsJson)
    }

    private fun initializeOrRestoreSession(savedInstanceState: Bundle?) {
        val intentSessionName = intent.getStringExtra("session_name")
        val intentConfigsJson = intent.getStringExtra("exercise_configs_json")
        if (!intentConfigsJson.isNullOrBlank()) {
            initialExerciseConfigsJson = intentConfigsJson
        } else if (savedInstanceState != null) {
            initialExerciseConfigsJson = savedInstanceState.getString(STATE_EXERCISE_CONFIGS_JSON, "")
        }
        val intentCategory = intent.getStringExtra("routine_category")
        if (!intentCategory.isNullOrBlank()) {
            sessionCategory = RoutineCategory.fromRaw(intentCategory).storageValue
        }
        val intentRoutineId = intent.getLongExtra("routine_id", -1L)
        val intentSessionId = intent.getLongExtra(EXTRA_SESSION_ID, -1L)
        val intentExercises = intent.getStringArrayListExtra("exercises")
        val launchedFromNotification = intentSessionName == null &&
            intentRoutineId <= 0 && intentExercises == null

        val storedDraft = ActiveWorkoutDraftStore.load(this)
        if (storedDraft != null) {
            val savedSessionId = savedInstanceState?.getLong(EXTRA_SESSION_ID, -1L) ?: -1L
            val matchesDraft = (intentSessionId > 0L && intentSessionId == storedDraft.sessionId) ||
                (savedSessionId > 0L && savedSessionId == storedDraft.sessionId) ||
                launchedFromNotification
            if (matchesDraft) {
                restoreSessionFromDraft(storedDraft)
                return
            }
        }

        if (savedInstanceState != null) {
            val restoredSessionId = savedInstanceState.getLong(EXTRA_SESSION_ID, -1L)
            routineId = savedInstanceState.getLong(STATE_ROUTINE_ID, intentRoutineId)
            userModifiedRoutineStructure = savedInstanceState.getBoolean(STATE_MODIFIED_ROUTINE, false)
            sessionCategory = savedInstanceState.getString(STATE_SESSION_CATEGORY, sessionCategory)
            sessionStartTimestamp = savedInstanceState.getLong(STATE_SESSION_START_TS, sessionStartTimestamp)
            val restoredName = savedInstanceState.getString(STATE_SESSION_NAME, intentSessionName)
            sessionTitle = if (restoredName.isNullOrBlank()) {
                getString(R.string.workout_default_session)
            } else restoredName

            val restoredStart = savedInstanceState.getLong(STATE_SESSION_START_ELAPSED, 0L)
            val restoredPaused = savedInstanceState.getLong(STATE_ACCUMULATED_PAUSED_MS, 0L)
            if (restoredStart > 0L) {
                timerController.restoreSessionStart(restoredStart, restoredPaused)
            }

            val savedExercises = savedInstanceState.getStringArrayList(STATE_EXERCISE_NAMES)
            val savedRests = savedInstanceState.getStringArrayList(STATE_EXERCISE_RESTS)
            if (restoredSessionId > 0) {
                resumeSessionFromRoom(restoredSessionId, savedExercises, savedRests, false)
                return
            }
            startFreshSession(sessionTitle, savedExercises ?: intentExercises)
            return
        }

        if (intentSessionId > 0) {
            routineId = intentRoutineId
            resumeSessionFromRoom(intentSessionId, intentExercises, null, true)
            return
        }

        routineId = intentRoutineId
        val fallbackName = if (intentSessionName.isNullOrBlank()) {
            getString(R.string.workout_default_session)
        } else intentSessionName
        sessionTitle = fallbackName

        viewModel.findActiveUnfinishedSession(
            if (routineId > 0) routineId else null,
            launchedFromNotification
        ) { snapshot ->
            if (isFinishing || isDestroyed) return@findActiveUnfinishedSession
            if (snapshot?.session != null && snapshot.session.id > 0) {
                bindRestoredSessionSnapshot(snapshot, intentExercises, null, true)
            } else {
                startFreshSession(fallbackName, intentExercises)
            }
        }
    }

    private fun restoreSessionFromDraft(rawDraft: ActiveWorkoutDraftStore.ActiveWorkoutDraft) {
        val draft = ActiveWorkoutDraftStore.reanchorIfRebooted(
            rawDraft, SystemClock.elapsedRealtime(), System.currentTimeMillis()
        )
        sessionId = draft.sessionId
        routineId = draft.routineId
        sessionCategory = draft.category
        sessionStartTimestamp = if (draft.sessionStartTimestamp > 0L) {
            draft.sessionStartTimestamp
        } else System.currentTimeMillis()
        userModifiedRoutineStructure = draft.modifiedRoutine
        sessionTitle = draft.sessionName.ifEmpty { getString(R.string.workout_default_session) }

        timerController.restoreSessionClock(
            draft.timerStartElapsedRealtimeMs,
            draft.timerStartWallClockMs,
            draft.accumulatedPausedMs,
            draft.paused,
            draft.pausedAtElapsedRealtimeMs,
            draft.pausedAtWallClockMs
        )
        publishUiState()

        viewModel.loadWorkoutSessionWithSets(draft.sessionId) { snapshot ->
            if (isFinishing || isDestroyed) return@loadWorkoutSessionWithSets
            if (snapshot?.session != null && !snapshot.session.isDeleted && !snapshot.session.isFinished) {
                isSessionReady = true
                observeSessionSetsLive()
                restoreFromDraft(draft.exercises, snapshot.sets ?: emptyList(), draft.weightUnit)
                saveDraftNow(false)
                publishUiState()
                if (finishPending) saveAndCloseSession()
            } else {
                ActiveWorkoutDraftStore.clear(this)
                startFreshSession(sessionTitle, draft.getExerciseNames())
            }
        }
    }

    private fun resumeSessionFromRoom(
        existingSessionId: Long,
        fallbackExercises: List<String>?,
        fallbackRests: List<String>?,
        syncClockFromRoom: Boolean
    ) {
        viewModel.loadWorkoutSessionWithSets(existingSessionId) { snapshot ->
            if (isFinishing || isDestroyed) return@loadWorkoutSessionWithSets
            if (snapshot?.session != null) {
                bindRestoredSessionSnapshot(snapshot, fallbackExercises, fallbackRests, syncClockFromRoom)
            } else {
                val name = sessionTitle.trim().ifEmpty { getString(R.string.workout_default_session) }
                startFreshSession(name, fallbackExercises)
            }
        }
    }

    private fun bindRestoredSessionSnapshot(
        snapshot: GymRepository.ActiveSessionSnapshot,
        fallbackExercises: List<String>?,
        fallbackRests: List<String>?,
        syncClockFromRoom: Boolean
    ) {
        sessionId = snapshot.session.id
        isSessionReady = true
        snapshot.session.routineId?.takeIf { it > 0 }?.let { routineId = it }
        snapshot.session.sessionName?.takeIf { it.isNotBlank() }?.let { sessionTitle = it }
        snapshot.session.category?.let { sessionCategory = RoutineCategory.fromRaw(it).storageValue }
        snapshot.session.startTimestamp?.takeIf { it > 0 }?.let { sessionStartTimestamp = it }
        if (syncClockFromRoom) {
            timerController.restoreSessionStartFromWallClock(snapshot.session.startTimestamp)
        }

        observeSessionSetsLive()
        restoreExerciseBlocksFromRoom(snapshot.sets, fallbackExercises, fallbackRests)
        saveDraftNow(false)
        publishUiState()
        if (finishPending) saveAndCloseSession()
    }

    private fun startFreshSession(
        initialSessionName: String,
        initialExercises: List<String>?
    ) {
        val safeExercises = initialExercises ?: emptyList()
        sessionTitle = initialSessionName
        publishUiState()
        viewModel.startWorkoutSession(
            if (routineId > 0) routineId else null,
            initialSessionName,
            sessionCategory,
            sessionStartTimestamp
        ) { id ->
            if (isFinishing || isDestroyed) return@startWorkoutSession
            sessionId = id
            isSessionReady = true
            pendingSessionName?.let {
                if (routineId <= 0) viewModel.updateWorkoutSessionName(sessionId, it)
            }
            observeSessionSetsLive()
            val configured = RoutineExerciseConfig.parseJsonArray(initialExerciseConfigsJson)
            if (configured.isNotEmpty() && (configured.size == safeExercises.size || safeExercises.isEmpty())) {
                for (cfg in configured) {
                    loadConfiguredExerciseBlock(cfg)
                }
            } else {
                for (exercise in safeExercises) {
                    addExerciseBlockInternal(
                        UUID.randomUUID().toString(),
                        exercise,
                        90,
                        RoutineExerciseConfig.DEFAULT_TARGET_REPS,
                        0.0,
                        emptyList(),
                        false
                    )
                }
            }
            saveDraftNow(true)
            publishUiState()
            if (finishPending) saveAndCloseSession()
        }
    }

    private fun observeSessionSetsLive() {
        viewModel.observeSessionSets(sessionId).observe(this) { entities ->
            completedSetsToday.clear()
            if (entities == null) return@observe
            for (entity in entities) {
                completedSetsToday.add(
                    SetLog(
                        entity.id, entity.sessionId, entity.exerciseName, entity.setNumber,
                        entity.weightKg, entity.reps, entity.isCompleted
                    )
                )
            }
        }
    }

    private fun scheduleDraftSave() {
        if (isFinishingSession || !isSessionReady || sessionId <= 0L) return
        uiHandler.removeCallbacks(debouncedDraftSaveRunnable)
        uiHandler.postDelayed(debouncedDraftSaveRunnable, DRAFT_SAVE_DEBOUNCE_MS)
    }

    private fun saveDraftNow(immediate: Boolean) {
        if (isFinishingSession || !isSessionReady || sessionId <= 0L || !::timerController.isInitialized) {
            return
        }
        uiHandler.removeCallbacks(debouncedDraftSaveRunnable)
        val name = sessionTitle.trim().ifEmpty { getString(R.string.workout_default_session) }
        val draft = ActiveWorkoutDraftStore.ActiveWorkoutDraft(
            sessionId,
            routineId,
            name,
            sessionCategory,
            sessionStartTimestamp,
            timerController.getSessionStartWallClockMillis(),
            timerController.getSessionStartElapsedRealtime(),
            SystemClock.elapsedRealtime(),
            timerController.getRawAccumulatedPausedMillis(),
            timerController.isSessionPaused,
            timerController.getPausedAtElapsedRealtime(),
            timerController.getPausedAtWallClockMillis(),
            userModifiedRoutineStructure,
            currentUnit,
            exportExerciseDrafts()
        )
        if (immediate) {
            ActiveWorkoutDraftStore.saveImmediate(this, draft)
        } else {
            ActiveWorkoutDraftStore.save(this, draft)
        }
        RestTimerService.syncWorkoutNotification(this)
    }

    fun toggleWorkoutUnitFromChild() {
        toggleWorkoutUnit()
    }

    private fun toggleWorkoutUnit() {
        UiHelper.vibrateClick(this)
        val nextUnit = if (UnitConverter.UNIT_KG == currentUnit) UnitConverter.UNIT_LB else UnitConverter.UNIT_KG
        applyUnitChange(nextUnit)
        UiHelper.showToast(
            this,
            getString(R.string.workout_unit_switched_toast, currentUnit.lowercase(Locale.US))
        )
    }

    fun applyUnitChange(newUnit: String) {
        val normalized = if (UnitConverter.UNIT_LB.equals(newUnit, ignoreCase = true)) {
            UnitConverter.UNIT_LB
        } else UnitConverter.UNIT_KG
        if (normalized == currentUnit) return
        val oldUnit = currentUnit
        currentUnit = normalized
        UnitConverter.setPreferredUnit(this, currentUnit)
        for (block in exerciseBlocks) {
            for (r in block.rows) {
                if (r.weightText.trim().isNotEmpty()) {
                    try {
                        val oldVal = r.weightText.trim().replace(',', '.').toDouble()
                        val kg = UnitConverter.toStorageKg(oldVal, oldUnit)
                        r.weightText = formatCompactWeight(UnitConverter.fromStorageKg(kg, currentUnit))
                    } catch (_: NumberFormatException) {
                    }
                }
            }
        }
        saveDraftNow(false)
        publishUiState()
    }

    private fun getTimerPreferences(): SharedPreferences =
        getSharedPreferences("rest_timer_preferences", MODE_PRIVATE)

    private fun showEditSessionMetadataDialog() {
        WorkoutSessionMetadataDialog.show(
            this, sessionTitle, sessionCategory, sessionStartTimestamp
        ) { updatedName, category, startTs ->
            sessionTitle = updatedName
            sessionCategory = category
            sessionStartTimestamp = startTs
            if (routineId > 0) {
                viewModel.updateRoutineName(routineId, updatedName)
            }
            if (sessionId > 0) {
                viewModel.updateWorkoutSessionMetadata(
                    sessionId, updatedName, sessionCategory, sessionStartTimestamp
                )
            } else {
                pendingSessionName = updatedName
            }
            saveDraftNow(false)
            publishUiState()
            UiHelper.vibrateSuccess(this)
            UiHelper.showToast(this, getString(R.string.toast_session_updated))
        }
    }

    private fun showPrBanner(records: PrCalculator.PersonalRecords) {
        HapticFeedbackHelper.personalRecord(this)
        val recordNames = ArrayList<String>()
        if (records.maxWeight) recordNames.add(getString(R.string.pr_max_weight))
        if (records.estimatedOneRepMax) recordNames.add(getString(R.string.pr_estimated_1rm))
        if (records.singleSetVolume) recordNames.add(getString(R.string.pr_single_set_volume))
        prBannerText = getString(R.string.pr_banner_prefix, recordNames.joinToString(", "))
        prCelebrationKey++
        publishUiState()
        uiHandler.removeCallbacks(hidePrBannerRunnable)
        uiHandler.postDelayed(hidePrBannerRunnable, 3500L)
    }

    private fun handleFinishWorkoutRequested() {
        if (routineId > 0 && userModifiedRoutineStructure) {
            WorkoutDialogsHelper.showUpdateRoutineOnFinishDialog(
                this,
                {
                    val currentTitle = sessionTitle.trim()
                    if (currentTitle.isNotEmpty()) {
                        viewModel.updateRoutineName(routineId, currentTitle)
                    }
                    viewModel.updateRoutineExerciseConfigs(routineId, exportCurrentRoutineConfigs())
                    finishAndSaveSession()
                },
                ::finishAndSaveSession
            )
            return
        }
        finishAndSaveSession()
    }

    private fun finishAndSaveSession() {
        timerController.stopSessionChronometer()
        timerController.stopRestTimer()
        if (!isSessionReady) {
            finishPending = true
            return
        }
        saveAndCloseSession()
    }

    private fun saveAndCloseSession() {
        if (isFinishingSession) return
        isFinishingSession = true
        uiHandler.removeCallbacks(debouncedDraftSaveRunnable)
        ActiveWorkoutDraftStore.clear(this)
        RestTimerService.clearAllLiveNotifications(this)
        val elapsedSeconds = timerController.getElapsedSeconds()
        viewModel.finishWorkoutSession(sessionId, elapsedSeconds)
        UiHelper.showToast(
            this,
            getString(R.string.toast_session_saved, UnitConverter.formatDuration(elapsedSeconds))
        )
        finish()
    }

    private fun findBlockById(blockId: String): ExerciseBlockModel? =
        exerciseBlocks.firstOrNull { it.blockId == blockId }

    private fun findBlockIndex(blockId: String): Int =
        exerciseBlocks.indexOfFirst { it.blockId == blockId }

    private fun getCurrentExerciseNames(): List<String> =
        exerciseBlocks.map { it.exerciseName }

    private fun getCurrentExerciseRests(): List<String> =
        exerciseBlocks.map { WorkoutTimerController.formatRestSecondsMmSs(it.restSeconds) }

    private fun nextKey(prefix: String): String = "${prefix}_${keyCounter.getAndIncrement()}"

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).roundToInt()

    override fun finish() {
        super.finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, R.anim.slide_in_left, R.anim.slide_out_right)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(R.anim.slide_in_left, R.anim.slide_out_right)
        }
    }

    override fun onResume() {
        super.onResume()
        val preferred = UnitConverter.getPreferredUnit(this)
        if (preferred != currentUnit) {
            applyUnitChange(preferred)
        }
        if (::timerController.isInitialized) {
            timerController.refreshSessionChronometerNow()
            publishUiState()
        }
    }

    override fun onPause() {
        saveDraftNow(true)
        super.onPause()
    }

    override fun onDestroy() {
        super.onDestroy()
        uiHandler.removeCallbacks(hidePrBannerRunnable)
        uiHandler.removeCallbacks(debouncedDraftSaveRunnable)
        clearAllBlocks()
        if (::timerController.isInitialized) {
            timerController.destroy()
        }
    }

    override fun onStart() {
        super.onStart()
        RestTimerService.addWorkoutDraftListener(workoutNotificationListener)
        if (::timerController.isInitialized) {
            timerController.addStopwatchListener(stopwatchUiListener)
            timerController.bindRestService()
        }
    }

    override fun onStop() {
        saveDraftNow(true)
        uiHandler.removeCallbacks(stopwatchUiTickRunnable)
        RestTimerService.removeWorkoutDraftListener(workoutNotificationListener)
        if (::timerController.isInitialized) {
            timerController.removeStopwatchListener(stopwatchUiListener)
            timerController.unbindRestService()
        }
        super.onStop()
    }

    companion object {
        const val EXTRA_SESSION_ID = "extra_session_id"
        private const val STATE_ROUTINE_ID = "state_routine_id"
        private const val STATE_SESSION_NAME = "state_session_name"
        private const val STATE_SESSION_START_ELAPSED = "state_session_start_elapsed"
        private const val STATE_ACCUMULATED_PAUSED_MS = "state_accumulated_paused_ms"
        private const val STATE_MODIFIED_ROUTINE = "state_modified_routine"
        private const val STATE_EXERCISE_NAMES = "state_exercise_names"
        private const val STATE_EXERCISE_RESTS = "state_exercise_rests"
        private const val STATE_SESSION_CATEGORY = "state_session_category"
        private const val STATE_SESSION_START_TS = "state_session_start_ts"
        private const val STATE_EXERCISE_CONFIGS_JSON = "state_exercise_configs_json"
        private const val DRAFT_SAVE_DEBOUNCE_MS = 250L

        private fun formatCompactWeight(value: Double): String {
            if (!value.isFinite() || value <= 0.0) return ""
            val rounded = (value * 10.0).roundToLong() / 10.0
            return if (abs(rounded - Math.rint(rounded)) < 0.05) {
                Math.rint(rounded).toLong().toString()
            } else {
                String.format(Locale.US, "%.1f", rounded)
            }
        }

        private fun parsePositiveWeight(raw: String?): Double {
            if (raw.isNullOrBlank()) return 0.0
            return try {
                val v = raw.trim().replace(',', '.').toDouble()
                if (v.isFinite() && v > 0.0) v else 0.0
            } catch (_: NumberFormatException) {
                0.0
            }
        }
    }
}
