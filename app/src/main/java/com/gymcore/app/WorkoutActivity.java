package com.gymcore.app;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Observer;
import androidx.lifecycle.ViewModelProvider;

import com.gymcore.app.data.local.RoutineCategory;
import com.gymcore.app.data.local.SetLogEntity;
import com.gymcore.app.data.local.SetType;
import com.gymcore.app.data.repository.GymRepository;
import com.gymcore.app.models.RoutineExerciseConfig;
import com.gymcore.app.models.SetLog;
import com.gymcore.app.service.RestTimerService;
import com.gymcore.app.ui.ExerciseGuideBottomSheet;
import com.gymcore.app.ui.WorkoutDialogsHelper;
import com.gymcore.app.ui.WorkoutTimerController;
import com.gymcore.app.ui.workout.ActiveExerciseBlockUi;
import com.gymcore.app.ui.workout.ActiveSetRowUi;
import com.gymcore.app.ui.workout.ActiveWorkoutActions;
import com.gymcore.app.ui.workout.ActiveWorkoutComposeHost;
import com.gymcore.app.ui.workout.ActiveWorkoutDraftStore;
import com.gymcore.app.ui.workout.ActiveWorkoutUiState;
import com.gymcore.app.ui.workout.LiveRoutineEditorDialog;
import com.gymcore.app.ui.workout.RestTimerUiState;
import com.gymcore.app.ui.workout.WorkoutSessionMetadataDialog;
import com.gymcore.app.util.DateTimeFormatHelper;
import com.gymcore.app.util.PrCalculator;
import com.gymcore.app.utils.HapticFeedbackHelper;
import com.gymcore.app.utils.UiHelper;
import com.gymcore.app.utils.UnitConverter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

public class WorkoutActivity extends AppCompatActivity {

    public static final String EXTRA_SESSION_ID = "extra_session_id";
    private static final String STATE_ROUTINE_ID = "state_routine_id";
    private static final String STATE_SESSION_NAME = "state_session_name";
    private static final String STATE_SESSION_START_ELAPSED = "state_session_start_elapsed";
    private static final String STATE_ACCUMULATED_PAUSED_MS = "state_accumulated_paused_ms";
    private static final String STATE_MODIFIED_ROUTINE = "state_modified_routine";
    private static final String STATE_EXERCISE_NAMES = "state_exercise_names";
    private static final String STATE_EXERCISE_RESTS = "state_exercise_rests";
    private static final String STATE_SESSION_CATEGORY = "state_session_category";
    private static final String STATE_SESSION_START_TS = "state_session_start_ts";
    private static final String STATE_EXERCISE_CONFIGS_JSON = "state_exercise_configs_json";
    private static final long DRAFT_SAVE_DEBOUNCE_MS = 250L;

    private static final class SetRowModel {
        final String rowKey;
        long setLogId;
        boolean completed;
        String weightText;
        String repsText;
        SetType setType;
        String notes;
        boolean isPr;

        SetRowModel(@NonNull String rowKey, long setLogId, boolean completed,
                    @NonNull String weightText, @NonNull String repsText,
                    @NonNull SetType setType, @NonNull String notes, boolean isPr) {
            this.rowKey = rowKey;
            this.setLogId = setLogId;
            this.completed = completed;
            this.weightText = weightText;
            this.repsText = repsText;
            this.setType = setType;
            this.notes = notes;
            this.isPr = isPr;
        }

        @NonNull
        ActiveWorkoutDraftStore.SetRowDraft toDraft() {
            return new ActiveWorkoutDraftStore.SetRowDraft(
                    setLogId, completed, weightText, repsText, setType.name(), notes);
        }
    }

    private static final class ExerciseBlockModel {
        final String blockId;
        String exerciseName;
        int restSeconds;
        String targetReps;
        double targetWeightKg;
        final List<SetRowModel> rows = new ArrayList<>();
        List<SetLog> previousSets = Collections.emptyList();
        @Nullable
        LiveData<List<SetLog>> prevLiveData;
        @Nullable
        Observer<List<SetLog>> prevObserver;

        ExerciseBlockModel(@NonNull String blockId, @NonNull String exerciseName,
                           int restSeconds, @NonNull String targetReps, double targetWeightKg) {
            this.blockId = blockId;
            this.exerciseName = exerciseName;
            this.restSeconds = Math.max(5, Math.min(600, restSeconds));
            this.targetReps = targetReps;
            this.targetWeightKg = Math.max(0.0, targetWeightKg);
        }

        @NonNull
        ActiveWorkoutDraftStore.ExerciseDraft toDraft() {
            List<ActiveWorkoutDraftStore.SetRowDraft> rowDrafts = new ArrayList<>(rows.size());
            for (SetRowModel r : rows) {
                rowDrafts.add(r.toDraft());
            }
            return new ActiveWorkoutDraftStore.ExerciseDraft(
                    blockId, exerciseName, restSeconds, rowDrafts);
        }

        int countCompletedSets() {
            int count = 0;
            for (SetRowModel r : rows) {
                if (r.completed) count++;
            }
            return count;
        }
    }

    private final AtomicInteger keyCounter = new AtomicInteger(1);
    private final MutableLiveData<ActiveWorkoutUiState> uiStateLiveData =
            new MutableLiveData<>(new ActiveWorkoutUiState());

    private WorkoutViewModel viewModel;
    private WorkoutTimerController timerController;
    private boolean timerProxiesReady = false;

    // Lightweight off-screen proxy views so WorkoutTimerController runs 100% unmodified
    private TextView proxyChronometer;
    private TextView proxyRestTimer;
    private Button proxyRestToggle;
    private View proxyBottomStartRest;
    private View proxyBottomRestGroup;
    private TextView proxyBottomRestTimer;
    private Button proxyRestMinus30;
    private Button proxyRestMinus15;
    private Button proxyRestMinus5;
    private Button proxyRestPlus5;
    private Button proxyRestPlus15;
    private Button proxyRestPlus30;

    private long sessionId = -1L;
    private boolean isSessionReady;
    private boolean finishPending;
    private boolean isFinishingSession;
    private String currentUnit = UnitConverter.UNIT_KG;
    private long routineId = -1L;
    private String initialExerciseConfigsJson = "";
    private String pendingSessionName;
    private String sessionTitle = "";
    private String sessionCategory = "";
    private long sessionStartTimestamp = System.currentTimeMillis();
    private boolean userModifiedRoutineStructure = false;

    @Nullable
    private String prBannerText = null;
    private int prCelebrationKey = 0;

    private ActivityResultLauncher<Intent> ringTonePicker;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final List<SetLog> completedSetsToday = new ArrayList<>();
    private final List<ExerciseBlockModel> exerciseBlocks = new ArrayList<>();

    private final Runnable hidePrBannerRunnable = () -> {
        prBannerText = null;
        publishUiState();
    };

    private final Runnable debouncedDraftSaveRunnable = () -> saveDraftNow(false);

    private final RestTimerService.WorkoutDraftListener workoutNotificationListener = updatedDraft -> {
        if (isFinishing() || isDestroyed() || updatedDraft.sessionId != sessionId) {
            return;
        }
        if (timerController != null) {
            timerController.restoreSessionClock(
                    updatedDraft.timerStartElapsedRealtimeMs,
                    updatedDraft.timerStartWallClockMs,
                    updatedDraft.accumulatedPausedMs,
                    updatedDraft.paused,
                    updatedDraft.pausedAtElapsedRealtimeMs,
                    updatedDraft.pausedAtWallClockMs
            );
        }
        publishUiState();
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ringTonePicker = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() != RESULT_OK || result.getData() == null) {
                        return;
                    }
                    Uri selectedTone = result.getData().getParcelableExtra(
                            RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
                    getTimerPreferences().edit()
                            .putString("tone_uri", selectedTone == null ? null : selectedTone.toString())
                            .putBoolean("silent", selectedTone == null)
                            .putBoolean("vibrate", selectedTone == null)
                            .apply();
                    Toast.makeText(this, selectedTone == null
                            ? getString(R.string.timer_sound_silent_toast)
                            : getString(R.string.timer_sound_saved), Toast.LENGTH_SHORT).show();
                });
        if (android.os.Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {})
                    .launch(android.Manifest.permission.POST_NOTIFICATIONS);
        }

        viewModel = new ViewModelProvider(this).get(WorkoutViewModel.class);
        currentUnit = UnitConverter.getPreferredUnit(this);
        sessionTitle = getString(R.string.workout_default_session);

        initTimerControllerProxies();

        setContentView(ActiveWorkoutComposeHost.createComposeView(
                this,
                uiStateLiveData,
                buildActions()));

        // Back (button + hardware/gesture) minimizes active workout without ending or discarding
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                minimizeWorkout();
            }
        });

        initializeOrRestoreSession(savedInstanceState);
        timerController.startSessionChronometer();
        publishUiState();
    }

    private void initTimerControllerProxies() {
        proxyChronometer = createStateProxyTextView(this);
        proxyRestTimer = createStateProxyTextView(this);
        proxyRestToggle = new Button(this) {
            @Override
            public void setText(CharSequence text, BufferType type) {
                super.setText(text, type);
                if (timerProxiesReady) {
                    publishUiState();
                }
            }
        };
        proxyBottomStartRest = createStateProxyView(this);
        proxyBottomRestGroup = createStateProxyView(this);
        proxyBottomRestGroup.setVisibility(View.GONE);
        proxyBottomRestTimer = createStateProxyTextView(this);

        proxyRestMinus30 = new Button(this);
        proxyRestMinus15 = new Button(this);
        proxyRestMinus5 = new Button(this);
        proxyRestPlus5 = new Button(this);
        proxyRestPlus15 = new Button(this);
        proxyRestPlus30 = new Button(this);

        timerController = new WorkoutTimerController(
                this, proxyChronometer, proxyRestTimer, proxyRestToggle);
        timerController.setBottomBarViews(
                proxyBottomStartRest, proxyBottomRestGroup, proxyBottomRestTimer);
        timerController.setupRestTimerControls(
                proxyRestMinus30, proxyRestMinus15, proxyRestMinus5,
                proxyRestPlus5, proxyRestPlus15, proxyRestPlus30);
        timerProxiesReady = true;
    }

    private TextView createStateProxyTextView(@NonNull Context ctx) {
        return new TextView(ctx) {
            @Override
            public void setText(CharSequence text, BufferType type) {
                super.setText(text, type);
                if (timerProxiesReady) {
                    publishUiState();
                }
            }
        };
    }

    private View createStateProxyView(@NonNull Context ctx) {
        return new View(ctx) {
            @Override
            public void setVisibility(int visibility) {
                boolean changed = getVisibility() != visibility;
                super.setVisibility(visibility);
                if (changed && timerProxiesReady) {
                    publishUiState();
                }
            }
        };
    }

    private ActiveWorkoutActions buildActions() {
        return new ActiveWorkoutActions() {
            @Override
            public void onBack() {
                UiHelper.vibrateClick(WorkoutActivity.this);
                minimizeWorkout();
            }

            @Override
            public void onEditSessionMetadata() {
                UiHelper.vibrateClick(WorkoutActivity.this);
                showEditSessionMetadataDialog();
            }

            @Override
            public void onToggleSessionPause() {
                UiHelper.vibrateClick(WorkoutActivity.this);
                if (timerController.isSessionPaused()) {
                    timerController.resumeSessionChronometer();
                } else {
                    timerController.pauseSessionChronometer();
                }
                publishUiState();
                saveDraftNow(true);
            }

            @Override
            public void onEditSessionTime() {
                UiHelper.vibrateClick(WorkoutActivity.this);
                long currentSeconds = timerController != null ? timerController.getElapsedSeconds() : 0L;
                WorkoutDialogsHelper.showSessionElapsedTimePickerDialog(
                        WorkoutActivity.this, currentSeconds, newSeconds -> {
                            if (timerController != null) {
                                timerController.setElapsedSecondsManually(newSeconds);
                                publishUiState();
                                saveDraftNow(true);
                                if (sessionId > 0L) {
                                    sessionStartTimestamp = timerController.getSessionStartWallClockMillis();
                                    viewModel.updateWorkoutSessionMetadata(
                                            sessionId, sessionTitle.trim(), sessionCategory, sessionStartTimestamp);
                                }
                                UiHelper.showToast(WorkoutActivity.this, getString(
                                        R.string.workout_timer_updated_toast,
                                        UnitConverter.formatDuration(newSeconds)));
                            }
                        });
            }

            @Override
            public void onOpenLiveRoutineEditor() {
                UiHelper.vibrateClick(WorkoutActivity.this);
                openLiveRoutineEditor();
            }

            @Override
            public void onOpenPlateCalculator() {
                UiHelper.vibrateClick(WorkoutActivity.this);
                WorkoutDialogsHelper.showPlateCalculatorDialog(
                        WorkoutActivity.this, currentUnit, 0.0, WorkoutActivity.this::applyUnitChange);
            }

            @Override
            public void onToggleUnit() {
                toggleWorkoutUnit();
            }

            @Override
            public void onAddExercise() {
                UiHelper.vibrateClick(WorkoutActivity.this);
                WorkoutDialogsHelper.showAddExerciseDialog(WorkoutActivity.this, (name, restVal) -> {
                    userModifiedRoutineStructure = true;
                    addExerciseBlockInternal(
                            UUID.randomUUID().toString(),
                            name,
                            WorkoutTimerController.parseRestToSeconds(restVal, 90),
                            RoutineExerciseConfig.DEFAULT_TARGET_REPS,
                            0.0,
                            Collections.emptyList(),
                            false);
                    saveDraftNow(false);
                    publishUiState();
                });
            }

            @Override
            public void onFinishWorkout() {
                UiHelper.vibrateSuccess(WorkoutActivity.this);
                handleFinishWorkoutRequested();
            }

            @Override
            public void onDiscardWorkout() {
                UiHelper.vibrateClick(WorkoutActivity.this);
                WorkoutDialogsHelper.showDiscardWorkoutConfirmation(
                        WorkoutActivity.this, WorkoutActivity.this::discardAndCloseSession);
            }

            @Override
            public void onPickRestTimerDuration() {
                UiHelper.vibrateClick(WorkoutActivity.this);
                String currentRest = proxyRestTimer.getText() == null ? "1:30" : proxyRestTimer.getText().toString();
                int curSec = WorkoutTimerController.parseRestToSeconds(currentRest, 90);
                WorkoutDialogsHelper.showRestDurationPickerDialog(
                        WorkoutActivity.this, curSec, timerController, false, pickedSec -> {
                            timerController.setRestTimerManually(pickedSec * 1000L);
                            publishUiState();
                            UiHelper.showToast(WorkoutActivity.this, getString(
                                    R.string.workout_rest_updated_toast,
                                    WorkoutTimerController.formatRestSecondsMmSs(pickedSec)));
                        });
            }

            @Override
            public void onToggleRestTimer() {
                proxyRestToggle.performClick();
                publishUiState();
            }

            @Override
            public void onOpenTimerSoundOptions() {
                UiHelper.vibrateClick(WorkoutActivity.this);
                WorkoutDialogsHelper.showTimerSoundOptionsDialog(
                        WorkoutActivity.this, getTimerPreferences(), ringTonePicker);
            }

            @Override
            public void onAdjustRestTimer(int deltaSeconds) {
                switch (deltaSeconds) {
                    case -30:
                        proxyRestMinus30.performClick();
                        break;
                    case -15:
                        proxyRestMinus15.performClick();
                        break;
                    case -5:
                        proxyRestMinus5.performClick();
                        break;
                    case 5:
                        proxyRestPlus5.performClick();
                        break;
                    case 15:
                        proxyRestPlus15.performClick();
                        break;
                    case 30:
                        proxyRestPlus30.performClick();
                        break;
                    default:
                        break;
                }
                publishUiState();
            }

            @Override
            public void onBottomStartOrPickRest() {
                UiHelper.vibrateClick(WorkoutActivity.this);
                String currentRest = proxyRestTimer.getText() == null ? "1:30" : proxyRestTimer.getText().toString();
                int curSec = WorkoutTimerController.parseRestToSeconds(currentRest, 90);
                WorkoutDialogsHelper.showRestDurationPickerDialog(
                        WorkoutActivity.this, curSec, timerController, false, pickedSec -> {
                            timerController.startRestTimer(pickedSec * 1000L, null);
                            publishUiState();
                            UiHelper.showToast(WorkoutActivity.this, getString(
                                    R.string.workout_rest_updated_toast,
                                    WorkoutTimerController.formatRestSecondsMmSs(pickedSec)));
                        });
            }

            @Override
            public void onBottomSkipRest() {
                UiHelper.vibrateClick(WorkoutActivity.this);
                timerController.stopRestTimer();
                proxyBottomRestGroup.setVisibility(View.GONE);
                proxyBottomStartRest.setVisibility(View.VISIBLE);
                publishUiState();
            }

            @Override
            public void onOpenStopwatch() {
                UiHelper.vibrateClick(WorkoutActivity.this);
                String currentRest = proxyRestTimer.getText() == null ? "1:30" : proxyRestTimer.getText().toString();
                int curSec = WorkoutTimerController.parseRestToSeconds(currentRest, 90);
                WorkoutDialogsHelper.showRestDurationPickerDialog(
                        WorkoutActivity.this, curSec, timerController, true, pickedSec -> {
                            timerController.startRestTimer(pickedSec * 1000L, null);
                            publishUiState();
                        });
            }

            @Override
            public void onToggleStopwatchPause() {
                UiHelper.vibrateClick(WorkoutActivity.this);
                RestTimerService.StopwatchState st = timerController.getStopwatchState();
                if (st.running) {
                    timerController.pauseStopwatch();
                } else {
                    timerController.resumeStopwatch();
                }
                publishUiState();
            }

            @Override
            public void onResetStopwatch() {
                UiHelper.vibrateClick(WorkoutActivity.this);
                timerController.resetStopwatch();
                publishUiState();
            }

            @Override
            public void onRenameExercise(@NonNull String blockId) {
                ExerciseBlockModel block = findBlockById(blockId);
                if (block == null) return;
                UiHelper.vibrateClick(WorkoutActivity.this);
                showRenameExerciseDialog(block);
            }

            @Override
            public void onOpenExerciseGuide(@NonNull String blockId) {
                ExerciseBlockModel block = findBlockById(blockId);
                if (block == null) return;
                UiHelper.vibrateClick(WorkoutActivity.this);
                ExerciseGuideBottomSheet.newInstance(block.exerciseName)
                        .show(getSupportFragmentManager(), "exercise_guide");
            }

            @Override
            public void onMoveExerciseUp(@NonNull String blockId) {
                int idx = findBlockIndex(blockId);
                if (idx <= 0) return;
                UiHelper.vibrateClick(WorkoutActivity.this);
                ExerciseBlockModel moved = exerciseBlocks.remove(idx);
                exerciseBlocks.add(idx - 1, moved);
                userModifiedRoutineStructure = true;
                saveDraftNow(false);
                publishUiState();
            }

            @Override
            public void onMoveExerciseDown(@NonNull String blockId) {
                int idx = findBlockIndex(blockId);
                if (idx < 0 || idx >= exerciseBlocks.size() - 1) return;
                UiHelper.vibrateClick(WorkoutActivity.this);
                ExerciseBlockModel moved = exerciseBlocks.remove(idx);
                exerciseBlocks.add(idx + 1, moved);
                userModifiedRoutineStructure = true;
                saveDraftNow(false);
                publishUiState();
            }

            @Override
            public void onRemoveExercise(@NonNull String blockId) {
                ExerciseBlockModel block = findBlockById(blockId);
                if (block == null) return;
                UiHelper.vibrateClick(WorkoutActivity.this);
                new AlertDialog.Builder(WorkoutActivity.this)
                        .setTitle(R.string.dialog_remove_exercise_title)
                        .setMessage(getString(R.string.dialog_remove_exercise_message, block.exerciseName))
                        .setPositiveButton(R.string.common_remove, (d, w) -> {
                            UiHelper.vibrateSuccess(WorkoutActivity.this);
                            removeBlockAndDeleteSets(block);
                            userModifiedRoutineStructure = true;
                            saveDraftNow(true);
                            publishUiState();
                        })
                        .setNegativeButton(R.string.common_cancel, null)
                        .show();
            }

            @Override
            public void onPickExerciseRest(@NonNull String blockId) {
                ExerciseBlockModel block = findBlockById(blockId);
                if (block == null) return;
                UiHelper.vibrateClick(WorkoutActivity.this);
                WorkoutDialogsHelper.showRestDurationPickerDialog(
                        WorkoutActivity.this, block.restSeconds, pickedSec -> {
                            block.restSeconds = pickedSec;
                            saveDraftNow(false);
                            publishUiState();
                        });
            }

            @Override
            public void onPickSetType(@NonNull String blockId, int setIndex) {
                ExerciseBlockModel block = findBlockById(blockId);
                if (block == null || setIndex < 0 || setIndex >= block.rows.size()) return;
                SetRowModel row = block.rows.get(setIndex);
                UiHelper.vibrateClick(WorkoutActivity.this);
                WorkoutDialogsHelper.showSetTypePickerDialog(WorkoutActivity.this, row.setType, picked -> {
                    row.setType = picked;
                    if (row.completed && row.setLogId > 0L) {
                        viewModel.updateSetType(row.setLogId, picked.name());
                    }
                    scheduleDraftSave();
                    publishUiState();
                });
            }

            @Override
            public void onWeightChange(@NonNull String blockId, int setIndex, @NonNull String value) {
                ExerciseBlockModel block = findBlockById(blockId);
                if (block == null || setIndex < 0 || setIndex >= block.rows.size()) return;
                SetRowModel row = block.rows.get(setIndex);
                row.weightText = value;
                syncCompletedSetIfValid(row, setIndex + 1);
                scheduleDraftSave();
                publishUiState();
            }

            @Override
            public void onRepsChange(@NonNull String blockId, int setIndex, @NonNull String value) {
                ExerciseBlockModel block = findBlockById(blockId);
                if (block == null || setIndex < 0 || setIndex >= block.rows.size()) return;
                SetRowModel row = block.rows.get(setIndex);
                row.repsText = value;
                syncCompletedSetIfValid(row, setIndex + 1);
                scheduleDraftSave();
                publishUiState();
            }

            @Override
            public void onToggleSetCompleted(@NonNull String blockId, int setIndex) {
                ExerciseBlockModel block = findBlockById(blockId);
                if (block == null || setIndex < 0 || setIndex >= block.rows.size()) return;
                toggleSetCompletion(block, setIndex);
            }

            @Override
            public void onSetNoteChange(@NonNull String blockId, int setIndex, @NonNull String value) {
                ExerciseBlockModel block = findBlockById(blockId);
                if (block == null || setIndex < 0 || setIndex >= block.rows.size()) return;
                SetRowModel row = block.rows.get(setIndex);
                row.notes = value;
                syncCompletedSetIfValid(row, setIndex + 1);
                scheduleDraftSave();
                publishUiState();
            }

            @Override
            public void onAddSet(@NonNull String blockId) {
                ExerciseBlockModel block = findBlockById(blockId);
                if (block == null) return;
                UiHelper.vibrateClick(WorkoutActivity.this);
                String copyW = "";
                String copyR = "";
                if (!block.rows.isEmpty()) {
                    SetRowModel last = block.rows.get(block.rows.size() - 1);
                    copyW = last.weightText;
                    copyR = last.repsText;
                } else if (block.targetWeightKg > 0.0) {
                    copyW = formatCompactWeight(UnitConverter.fromStorageKg(block.targetWeightKg, currentUnit));
                }
                block.rows.add(new SetRowModel(
                        nextKey("row"), -1L, false, copyW, copyR, SetType.NORMAL, "", false));
                scheduleDraftSave();
                publishUiState();
            }

            @Override
            public void onPromptRemoveSet(@NonNull String blockId) {
                ExerciseBlockModel block = findBlockById(blockId);
                if (block == null || block.rows.isEmpty()) return;
                showPickSetToRemoveDialog(block);
            }
        };
    }

    private void publishUiState() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        String chronoText = proxyChronometer != null && proxyChronometer.getText() != null
                && proxyChronometer.getText().length() > 0
                ? proxyChronometer.getText().toString()
                : "00:00:00";

        boolean sessionPaused = timerController != null && timerController.isSessionPaused();
        long elapsed = timerController != null ? timerController.getElapsedSeconds() : 0L;
        int pauseLabelRes = sessionPaused
                ? (elapsed == 0L ? R.string.workout_timer_start : R.string.minibar_resume)
                : R.string.minibar_pause;

        String restText = proxyRestTimer != null && proxyRestTimer.getText() != null
                && proxyRestTimer.getText().length() > 0
                ? proxyRestTimer.getText().toString()
                : "01:30";
        String restToggleLabel = proxyRestToggle != null && proxyRestToggle.getText() != null
                && proxyRestToggle.getText().length() > 0
                ? proxyRestToggle.getText().toString()
                : getString(R.string.workout_rest_start);
        boolean bottomRestActive = proxyBottomRestGroup != null
                && proxyBottomRestGroup.getVisibility() == View.VISIBLE;
        String bottomRestText = proxyBottomRestTimer != null && proxyBottomRestTimer.getText() != null
                && proxyBottomRestTimer.getText().length() > 0
                ? proxyBottomRestTimer.getText().toString()
                : restText;

        String pauseText = getString(R.string.workout_rest_pause);
        boolean restRunning = pauseText.equalsIgnoreCase(restToggleLabel);

        String unitLower = currentUnit.toLowerCase(Locale.US);
        List<ActiveExerciseBlockUi> blockUis = new ArrayList<>(exerciseBlocks.size());
        for (int i = 0; i < exerciseBlocks.size(); i++) {
            ExerciseBlockModel block = exerciseBlocks.get(i);
            List<ActiveSetRowUi> rowUis = new ArrayList<>(block.rows.size());
            for (int rIdx = 0; rIdx < block.rows.size(); rIdx++) {
                SetRowModel r = block.rows.get(rIdx);
                String prevText = "—";
                if (block.previousSets != null && rIdx < block.previousSets.size()) {
                    SetLog prev = block.previousSets.get(rIdx);
                    double prevW = UnitConverter.fromStorageKg(prev.weightKg, currentUnit);
                    prevText = formatCompactWeight(prevW) + "×" + prev.reps;
                }
                rowUis.add(new ActiveSetRowUi(
                        r.rowKey,
                        rIdx + 1,
                        getString(r.setType.getLabelRes()),
                        r.setType == SetType.WARMUP,
                        prevText,
                        r.weightText,
                        r.repsText,
                        r.completed,
                        r.isPr,
                        r.notes));
            }
            blockUis.add(new ActiveExerciseBlockUi(
                    block.blockId,
                    block.exerciseName,
                    WorkoutTimerController.formatRestSecondsMmSs(block.restSeconds),
                    i > 0,
                    i < exerciseBlocks.size() - 1,
                    rowUis));
        }

        RestTimerService.StopwatchState swState = timerController != null
                ? timerController.getStopwatchState()
                : new RestTimerService.StopwatchState(0L, false, false, 0L, 0L, java.util.Collections.emptyList());
        String swFormatted = WorkoutTimerController.formatStopwatchCentiseconds(swState.elapsedMs);

        uiStateLiveData.setValue(new ActiveWorkoutUiState(
                sessionTitle,
                buildSessionMetaText(),
                chronoText,
                sessionPaused,
                getString(pauseLabelRes),
                unitLower,
                prBannerText,
                prCelebrationKey,
                new RestTimerUiState(
                        restText,
                        restToggleLabel,
                        restRunning,
                        bottomRestActive,
                        bottomRestText),
                blockUis,
                new com.gymcore.app.ui.workout.StopwatchUiState(
                        swState.isActive(),
                        swState.running,
                        swState.paused,
                        swFormatted)));
    }

    private String buildSessionMetaText() {
        String dateTimeStr = DateTimeFormatHelper.formatDateTime(sessionStartTimestamp);
        RoutineCategory cat = RoutineCategory.fromRaw(sessionCategory);
        if (cat != RoutineCategory.NONE) {
            return getString(cat.getLabelRes()) + " · " + dateTimeStr;
        }
        return dateTimeStr;
    }

    // ==================== SET COMPLETION, EDITING & PRs ====================

    private void toggleSetCompletion(@NonNull ExerciseBlockModel block, int setIndex) {
        SetRowModel row = block.rows.get(setIndex);
        if (row.completed) {
            UiHelper.vibrateClick(this);
            if (row.setLogId > 0L) {
                viewModel.deleteSet(row.setLogId);
            }
            row.setLogId = -1L;
            row.completed = false;
            row.isPr = false;
            scheduleDraftSave();
            publishUiState();
            return;
        }

        if (sessionId <= 0L) {
            return;
        }

        String rawW = row.weightText == null ? "" : row.weightText.trim().replace(',', '.');
        String rawR = row.repsText == null ? "" : row.repsText.trim();
        if (rawW.isEmpty() || rawR.isEmpty()) {
            UiHelper.showToast(this, getString(R.string.toast_enter_weight_reps));
            return;
        }
        double weightDisplay;
        int reps;
        try {
            weightDisplay = Double.parseDouble(rawW);
            reps = Integer.parseInt(rawR);
        } catch (NumberFormatException e) {
            UiHelper.showToast(this, getString(R.string.toast_invalid_number));
            return;
        }
        if (!Double.isFinite(weightDisplay) || weightDisplay < 0.0 || reps <= 0) {
            UiHelper.showToast(this, getString(R.string.toast_must_be_positive));
            return;
        }

        double weightKg = UnitConverter.toStorageKg(weightDisplay, currentUnit);
        int setNumber = setIndex + 1;
        row.completed = true;
        HapticFeedbackHelper.setCompleted(this);
        publishUiState();

        String restText = WorkoutTimerController.formatRestSecondsMmSs(block.restSeconds);
        timerController.startRestForExercise(restText, block.exerciseName);

        viewModel.logSet(sessionId, block.exerciseName, setNumber, weightKg, reps,
                row.setType.name(), result -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    if (result != null && result.id > 0L) {
                        row.setLogId = result.id;
                        if (row.notes != null && !row.notes.trim().isEmpty()) {
                            viewModel.updateSetWithNotes(
                                    result.id, weightKg, reps, setNumber, row.notes.trim());
                        }
                        if (result.personalRecords != null && result.personalRecords.hasAny()) {
                            row.isPr = true;
                            showPrBanner(result.personalRecords);
                        }
                    }
                    saveDraftNow(false);
                    publishUiState();
                });
    }

    private void syncCompletedSetIfValid(@NonNull SetRowModel row, int setNumber) {
        if (!row.completed || row.setLogId <= 0L) {
            return;
        }
        String rawW = row.weightText == null ? "" : row.weightText.trim().replace(',', '.');
        String rawR = row.repsText == null ? "" : row.repsText.trim();
        if (rawW.isEmpty() || rawR.isEmpty()) {
            return;
        }
        try {
            double wDisplay = Double.parseDouble(rawW);
            int reps = Integer.parseInt(rawR);
            if (Double.isFinite(wDisplay) && wDisplay >= 0.0 && reps > 0) {
                double wKg = UnitConverter.toStorageKg(wDisplay, currentUnit);
                viewModel.updateSetWithNotes(row.setLogId, wKg, reps, setNumber,
                        row.notes == null ? "" : row.notes.trim());
            }
        } catch (NumberFormatException ignored) {
        }
    }

    private void showPickSetToRemoveDialog(@NonNull ExerciseBlockModel block) {
        UiHelper.vibrateClick(this);
        String unitSuffix = UnitConverter.UNIT_LB.equals(currentUnit) ? "lb" : "kg";
        CharSequence[] items = new CharSequence[block.rows.size()];
        for (int i = 0; i < block.rows.size(); i++) {
            SetRowModel r = block.rows.get(i);
            boolean hasData = !r.weightText.trim().isEmpty() || !r.repsText.trim().isEmpty();
            if (hasData) {
                items[i] = getString(
                        R.string.workout_remove_set_row_format,
                        i + 1,
                        r.weightText.trim().isEmpty() ? "0" : r.weightText.trim(),
                        unitSuffix,
                        r.repsText.trim().isEmpty() ? "0" : r.repsText.trim());
            } else {
                items[i] = getString(R.string.workout_remove_set_row_empty, i + 1);
            }
        }

        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.workout_remove_set_dialog_title, block.exerciseName))
                .setItems(items, (dialog, which) -> {
                    if (which >= 0 && which < block.rows.size()) {
                        SetRowModel removed = block.rows.remove(which);
                        if (removed.setLogId > 0L) {
                            viewModel.deleteSet(removed.setLogId);
                        }
                        // Renumber remaining completed sets in Room
                        for (int i = which; i < block.rows.size(); i++) {
                            syncCompletedSetIfValid(block.rows.get(i), i + 1);
                        }
                        UiHelper.vibrateSuccess(this);
                        Toast.makeText(this, getString(R.string.toast_set_deleted), Toast.LENGTH_SHORT).show();
                        saveDraftNow(false);
                        publishUiState();
                    }
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private void showRenameExerciseDialog(@NonNull ExerciseBlockModel block) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(block.exerciseName);
        input.setSelection(input.length());
        input.setHint(R.string.hint_exercise_name);
        input.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        input.setHintTextColor(ContextCompat.getColor(this, R.color.text_muted));
        input.setBackground(ContextCompat.getDrawable(this, R.drawable.bg_input_rounded));
        input.setPadding(dp(12), dp(10), dp(12), dp(10));

        LinearLayout container = new LinearLayout(this);
        container.setPadding(dp(20), dp(10), dp(20), dp(4));
        container.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.common_edit)
                .setView(container)
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.common_save, null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String updated = input.getText().toString().trim();
            if (updated.isEmpty()) {
                input.setError(getString(R.string.error_enter_name));
                return;
            }
            if (!updated.equals(block.exerciseName)) {
                renameExerciseBlock(block, updated);
                userModifiedRoutineStructure = true;
                saveDraftNow(false);
                publishUiState();
            }
            dialog.dismiss();
        }));
        dialog.show();
    }

    private void renameExerciseBlock(@NonNull ExerciseBlockModel block, @NonNull String newName) {
        String oldName = block.exerciseName;
        block.exerciseName = newName;
        if (sessionId > 0L) {
            viewModel.renameSessionExercise(sessionId, oldName, newName);
        }
        if (routineId > 0L) {
            viewModel.renameRoutineExercise(routineId, oldName, newName);
        }
        attachPreviousSetsObserver(block);
    }

    private void removeBlockAndDeleteSets(@NonNull ExerciseBlockModel block) {
        detachPreviousSetsObserver(block);
        for (SetRowModel r : block.rows) {
            if (r.setLogId > 0L) {
                viewModel.deleteSet(r.setLogId);
            }
        }
        exerciseBlocks.remove(block);
    }

    private void clearAllBlocks() {
        for (ExerciseBlockModel block : exerciseBlocks) {
            detachPreviousSetsObserver(block);
        }
        exerciseBlocks.clear();
    }

    private void attachPreviousSetsObserver(@NonNull ExerciseBlockModel block) {
        detachPreviousSetsObserver(block);
        if (sessionId <= 0L || block.exerciseName.trim().isEmpty()) {
            return;
        }
        LiveData<List<SetLog>> ld = viewModel.observePreviousSessionSets(block.exerciseName, sessionId);
        Observer<List<SetLog>> obs = list -> {
            block.previousSets = list == null ? Collections.emptyList() : list;
            publishUiState();
        };
        block.prevLiveData = ld;
        block.prevObserver = obs;
        ld.observe(this, obs);
    }

    private void detachPreviousSetsObserver(@NonNull ExerciseBlockModel block) {
        if (block.prevLiveData != null && block.prevObserver != null) {
            block.prevLiveData.removeObserver(block.prevObserver);
        }
        block.prevLiveData = null;
        block.prevObserver = null;
    }

    private void addExerciseBlockInternal(@NonNull String blockId,
                                          @NonNull String exerciseName,
                                          int restSeconds,
                                          @NonNull String targetReps,
                                          double targetWeightKg,
                                          @NonNull List<ActiveWorkoutDraftStore.SetRowDraft> initialRows,
                                          boolean fromDraft) {
        ExerciseBlockModel block = new ExerciseBlockModel(
                blockId, exerciseName, restSeconds, targetReps, targetWeightKg);
        if (!initialRows.isEmpty()) {
            for (ActiveWorkoutDraftStore.SetRowDraft d : initialRows) {
                block.rows.add(new SetRowModel(
                        nextKey("row"),
                        d.setLogId,
                        d.completed,
                        d.weightText == null ? "" : d.weightText,
                        d.repsText == null ? "" : d.repsText,
                        SetType.fromValue(d.setType),
                        d.notes == null ? "" : d.notes,
                        false));
            }
        } else if (!fromDraft) {
            String initialWeight = targetWeightKg > 0.0
                    ? formatCompactWeight(UnitConverter.fromStorageKg(targetWeightKg, currentUnit))
                    : "";
            int defaultSets = 3;
            for (int i = 0; i < defaultSets; i++) {
                block.rows.add(new SetRowModel(
                        nextKey("row"), -1L, false, initialWeight, "", SetType.NORMAL, "", false));
            }
        }
        exerciseBlocks.add(block);
        attachPreviousSetsObserver(block);
    }

    private void loadConfiguredExerciseBlock(@NonNull RoutineExerciseConfig cfg) {
        int count = Math.max(1, Math.min(12, cfg.targetSets));
        String initialWeight = cfg.targetWeightKg > 0.0
                ? formatCompactWeight(UnitConverter.fromStorageKg(cfg.targetWeightKg, currentUnit))
                : "";
        List<ActiveWorkoutDraftStore.SetRowDraft> rows = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            rows.add(new ActiveWorkoutDraftStore.SetRowDraft(
                    -1L, false, initialWeight, "", SetType.NORMAL.name(), ""));
        }
        addExerciseBlockInternal(
                UUID.randomUUID().toString(),
                cfg.name,
                cfg.restSeconds,
                cfg.targetReps,
                cfg.targetWeightKg,
                rows,
                true);
    }

    // ==================== LIVE ROUTINE EDITOR & DRAFTS ====================

    private void openLiveRoutineEditor() {
        List<ActiveWorkoutDraftStore.ExerciseDraft> current = exportExerciseDrafts();
        String currentName = sessionTitle.trim().isEmpty()
                ? getString(R.string.workout_default_session) : sessionTitle.trim();
        LiveRoutineEditorDialog.show(this, currentName, current, (updatedSessionName, items) -> {
            boolean nameChanged = !updatedSessionName.equals(currentName);
            if (nameChanged) {
                sessionTitle = updatedSessionName;
                userModifiedRoutineStructure = true;
                if (sessionId > 0L) {
                    viewModel.updateWorkoutSessionName(sessionId, updatedSessionName);
                } else {
                    pendingSessionName = updatedSessionName;
                }
            }
            boolean exercisesChanged = applyLiveEdits(items);
            if (nameChanged || exercisesChanged) {
                userModifiedRoutineStructure = true;
                saveDraftNow(true);
                publishUiState();
                UiHelper.showToast(this, getString(R.string.workout_live_edit_saved_toast));
            }
        });
    }

    private boolean applyLiveEdits(@NonNull List<ActiveWorkoutDraftStore.LiveEditItem> items) {
        Map<String, ExerciseBlockModel> existingById = new HashMap<>();
        for (ExerciseBlockModel b : exerciseBlocks) {
            existingById.put(b.blockId, b);
        }

        List<ExerciseBlockModel> nextOrder = new ArrayList<>(items.size());
        Set<String> retainedIds = new HashSet<>();
        boolean changed = false;

        for (int i = 0; i < items.size(); i++) {
            ActiveWorkoutDraftStore.LiveEditItem item = items.get(i);
            String cleanName = item.name.trim();
            if (cleanName.isEmpty()) continue;

            if (item.blockId != null && existingById.containsKey(item.blockId)) {
                ExerciseBlockModel existing = existingById.get(item.blockId);
                retainedIds.add(existing.blockId);
                if (!existing.exerciseName.equals(cleanName)) {
                    renameExerciseBlock(existing, cleanName);
                    changed = true;
                }
                nextOrder.add(existing);
            } else {
                ExerciseBlockModel added = new ExerciseBlockModel(
                        UUID.randomUUID().toString(),
                        cleanName,
                        item.restSeconds > 0 ? item.restSeconds : 90,
                        RoutineExerciseConfig.DEFAULT_TARGET_REPS,
                        0.0);
                for (int s = 0; s < 3; s++) {
                    added.rows.add(new SetRowModel(
                            nextKey("row"), -1L, false, "", "", SetType.NORMAL, "", false));
                }
                attachPreviousSetsObserver(added);
                nextOrder.add(added);
                changed = true;
            }
        }

        for (ExerciseBlockModel old : new ArrayList<>(exerciseBlocks)) {
            if (!retainedIds.contains(old.blockId)) {
                removeBlockAndDeleteSets(old);
                changed = true;
            }
        }

        if (!changed && nextOrder.size() == exerciseBlocks.size()) {
            for (int i = 0; i < nextOrder.size(); i++) {
                if (!nextOrder.get(i).blockId.equals(exerciseBlocks.get(i).blockId)) {
                    changed = true;
                    break;
                }
            }
        } else {
            changed = true;
        }

        exerciseBlocks.clear();
        exerciseBlocks.addAll(nextOrder);
        return changed;
    }

    private List<ActiveWorkoutDraftStore.ExerciseDraft> exportExerciseDrafts() {
        List<ActiveWorkoutDraftStore.ExerciseDraft> drafts = new ArrayList<>(exerciseBlocks.size());
        for (ExerciseBlockModel block : exerciseBlocks) {
            drafts.add(block.toDraft());
        }
        return drafts;
    }

    private List<RoutineExerciseConfig> exportCurrentRoutineConfigs() {
        List<RoutineExerciseConfig> configs = new ArrayList<>(exerciseBlocks.size());
        for (ExerciseBlockModel block : exerciseBlocks) {
            int sets = Math.max(1, block.rows.size());
            double weightKg = block.targetWeightKg;
            for (SetRowModel r : block.rows) {
                double parsed = parsePositiveWeight(r.weightText);
                if (parsed > 0.0) {
                    weightKg = UnitConverter.toStorageKg(parsed, currentUnit);
                    break;
                }
            }
            configs.add(new RoutineExerciseConfig(
                    block.exerciseName, sets, block.targetReps, block.restSeconds, weightKg));
        }
        return configs;
    }

    private void restoreFromDraft(@NonNull List<ActiveWorkoutDraftStore.ExerciseDraft> drafts,
                                  @NonNull List<SetLogEntity> roomSets,
                                  @NonNull String draftUnit) {
        Map<Long, SetLogEntity> roomById = new HashMap<>();
        for (SetLogEntity s : roomSets) {
            if (s != null && !s.isDeleted && s.id > 0L) {
                roomById.put(s.id, s);
            }
        }
        Set<Long> matchedRoomIds = new HashSet<>();
        boolean needsUnitConversion = !draftUnit.equalsIgnoreCase(currentUnit);

        clearAllBlocks();
        for (ActiveWorkoutDraftStore.ExerciseDraft exDraft : drafts) {
            List<ActiveWorkoutDraftStore.SetRowDraft> reconciled = new ArrayList<>();
            for (ActiveWorkoutDraftStore.SetRowDraft rowDraft : exDraft.rows) {
                if (rowDraft.completed && rowDraft.setLogId > 0L) {
                    SetLogEntity roomEntity = roomById.get(rowDraft.setLogId);
                    if (roomEntity != null) {
                        matchedRoomIds.add(roomEntity.id);
                        reconciled.add(setLogEntityToDraft(roomEntity));
                        continue;
                    }
                }
                String wText = rowDraft.weightText == null ? "" : rowDraft.weightText;
                if (needsUnitConversion && !wText.trim().isEmpty()) {
                    try {
                        double val = Double.parseDouble(wText.trim().replace(',', '.'));
                        double kg = UnitConverter.toStorageKg(val, draftUnit);
                        wText = formatCompactWeight(UnitConverter.fromStorageKg(kg, currentUnit));
                    } catch (NumberFormatException ignored) {
                    }
                }
                reconciled.add(new ActiveWorkoutDraftStore.SetRowDraft(
                        rowDraft.setLogId, rowDraft.completed, wText,
                        rowDraft.repsText == null ? "" : rowDraft.repsText,
                        rowDraft.setType, rowDraft.notes == null ? "" : rowDraft.notes));
            }
            addExerciseBlockInternal(
                    exDraft.blockId, exDraft.name, exDraft.restSeconds,
                    RoutineExerciseConfig.DEFAULT_TARGET_REPS, 0.0, reconciled, true);
        }

        // Any persisted Room sets missing from draft are appended cleanly
        LinkedHashMap<String, List<SetLogEntity>> orphanByEx = new LinkedHashMap<>();
        for (SetLogEntity s : roomSets) {
            if (s == null || s.isDeleted || matchedRoomIds.contains(s.id)) continue;
            if (s.exerciseName == null || s.exerciseName.trim().isEmpty()) continue;
            orphanByEx.computeIfAbsent(s.exerciseName.trim(), k -> new ArrayList<>()).add(s);
        }
        for (Map.Entry<String, List<SetLogEntity>> entry : orphanByEx.entrySet()) {
            List<ActiveWorkoutDraftStore.SetRowDraft> rows = new ArrayList<>();
            for (SetLogEntity s : entry.getValue()) {
                rows.add(setLogEntityToDraft(s));
            }
            addExerciseBlockInternal(
                    UUID.randomUUID().toString(), entry.getKey(), 90,
                    RoutineExerciseConfig.DEFAULT_TARGET_REPS, 0.0, rows, true);
        }
    }

    private void restoreExerciseBlocksFromRoom(@NonNull List<SetLogEntity> sets,
                                               @Nullable List<String> fallbackExercises,
                                               @Nullable List<String> fallbackRests) {
        LinkedHashMap<String, List<SetLogEntity>> setsByKey = new LinkedHashMap<>();
        LinkedHashMap<String, String> nameByKey = new LinkedHashMap<>();
        Map<String, String> restByKey = new HashMap<>();

        if (fallbackExercises != null) {
            for (int i = 0; i < fallbackExercises.size(); i++) {
                String ex = fallbackExercises.get(i);
                if (ex == null || ex.trim().isEmpty()) continue;
                String key = ex.trim().toLowerCase(Locale.US);
                nameByKey.put(key, ex.trim());
                setsByKey.put(key, new ArrayList<>());
                if (fallbackRests != null && i < fallbackRests.size() && fallbackRests.get(i) != null) {
                    restByKey.put(key, fallbackRests.get(i));
                }
            }
        }
        for (SetLogEntity entity : sets) {
            if (entity.isDeleted || entity.exerciseName == null || entity.exerciseName.trim().isEmpty()) {
                continue;
            }
            String clean = entity.exerciseName.trim();
            String key = clean.toLowerCase(Locale.US);
            if (!nameByKey.containsKey(key)) {
                nameByKey.put(key, clean);
            }
            setsByKey.computeIfAbsent(key, k -> new ArrayList<>()).add(entity);
        }

        clearAllBlocks();
        for (Map.Entry<String, String> entry : nameByKey.entrySet()) {
            String key = entry.getKey();
            int restSec = WorkoutTimerController.parseRestToSeconds(restByKey.get(key), 90);
            List<SetLogEntity> persisted = setsByKey.get(key);
            List<ActiveWorkoutDraftStore.SetRowDraft> rows = new ArrayList<>();
            if (persisted != null) {
                for (SetLogEntity s : persisted) {
                    rows.add(setLogEntityToDraft(s));
                }
            }
            addExerciseBlockInternal(
                    UUID.randomUUID().toString(), entry.getValue(), restSec,
                    RoutineExerciseConfig.DEFAULT_TARGET_REPS, 0.0, rows, !rows.isEmpty());
        }
    }

    private ActiveWorkoutDraftStore.SetRowDraft setLogEntityToDraft(@NonNull SetLogEntity s) {
        double dispW = UnitConverter.fromStorageKg(s.weightKg, currentUnit);
        String wText = dispW > 0.0 ? formatCompactWeight(dispW) : "0";
        String rText = s.reps > 0 ? String.valueOf(s.reps) : "";
        return new ActiveWorkoutDraftStore.SetRowDraft(
                s.id, s.isCompleted, wText, rText,
                s.setType == null ? SetType.NORMAL.name() : s.setType,
                s.notes == null ? "" : s.notes);
    }

    // ==================== SESSION LIFECYCLE & PERSISTENCE ====================

    private void minimizeWorkout() {
        saveDraftNow(true);
        UiHelper.showTopToast(this, getString(R.string.workout_minimized_toast));
        finish();
    }

    private void discardAndCloseSession() {
        if (isFinishingSession) {
            return;
        }
        isFinishingSession = true;
        uiHandler.removeCallbacks(debouncedDraftSaveRunnable);
        timerController.stopSessionChronometer();
        timerController.stopRestTimer();
        ActiveWorkoutDraftStore.clear(this);
        RestTimerService.clearAllLiveNotifications(this);
        if (sessionId > 0L) {
            viewModel.discardWorkoutSession(sessionId);
        }
        finish();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (timerController != null) {
            timerController.refreshSessionChronometerNow();
            publishUiState();
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        saveDraftNow(true);
        outState.putLong(EXTRA_SESSION_ID, sessionId);
        outState.putLong(STATE_ROUTINE_ID, routineId);
        outState.putString(STATE_SESSION_NAME, sessionTitle);
        if (timerController != null) {
            outState.putLong(STATE_SESSION_START_ELAPSED, timerController.getSessionStartElapsedRealtime());
            outState.putLong(STATE_ACCUMULATED_PAUSED_MS, timerController.getAccumulatedPausedMillis());
        }
        outState.putBoolean(STATE_MODIFIED_ROUTINE, userModifiedRoutineStructure);
        outState.putString(STATE_SESSION_CATEGORY, sessionCategory);
        outState.putLong(STATE_SESSION_START_TS, sessionStartTimestamp);
        outState.putStringArrayList(STATE_EXERCISE_NAMES, new ArrayList<>(getCurrentExerciseNames()));
        outState.putStringArrayList(STATE_EXERCISE_RESTS, new ArrayList<>(getCurrentExerciseRests()));
        outState.putString(STATE_EXERCISE_CONFIGS_JSON, initialExerciseConfigsJson);
    }

    private void initializeOrRestoreSession(@Nullable Bundle savedInstanceState) {
        String intentSessionName = getIntent().getStringExtra("session_name");
        String intentConfigsJson = getIntent().getStringExtra("exercise_configs_json");
        if (intentConfigsJson != null && !intentConfigsJson.trim().isEmpty()) {
            initialExerciseConfigsJson = intentConfigsJson;
        } else if (savedInstanceState != null) {
            initialExerciseConfigsJson = savedInstanceState.getString(STATE_EXERCISE_CONFIGS_JSON, "");
        }
        String intentCategory = getIntent().getStringExtra("routine_category");
        if (intentCategory != null && !intentCategory.trim().isEmpty()) {
            sessionCategory = RoutineCategory.fromRaw(intentCategory).getStorageValue();
        }
        long intentRoutineId = getIntent().getLongExtra("routine_id", -1L);
        long intentSessionId = getIntent().getLongExtra(EXTRA_SESSION_ID, -1L);
        ArrayList<String> intentExercises = getIntent().getStringArrayListExtra("exercises");
        boolean launchedFromNotification = intentSessionName == null
                && intentRoutineId <= 0 && intentExercises == null;

        ActiveWorkoutDraftStore.ActiveWorkoutDraft storedDraft = ActiveWorkoutDraftStore.load(this);

        if (storedDraft != null) {
            long savedSessionId = savedInstanceState != null
                    ? savedInstanceState.getLong(EXTRA_SESSION_ID, -1L) : -1L;
            boolean matchesDraft = (intentSessionId > 0L && intentSessionId == storedDraft.sessionId)
                    || (savedSessionId > 0L && savedSessionId == storedDraft.sessionId)
                    || launchedFromNotification;
            if (matchesDraft) {
                restoreSessionFromDraft(storedDraft);
                return;
            }
        }

        if (savedInstanceState != null) {
            long restoredSessionId = savedInstanceState.getLong(EXTRA_SESSION_ID, -1L);
            routineId = savedInstanceState.getLong(STATE_ROUTINE_ID, intentRoutineId);
            userModifiedRoutineStructure = savedInstanceState.getBoolean(STATE_MODIFIED_ROUTINE, false);
            sessionCategory = savedInstanceState.getString(STATE_SESSION_CATEGORY, sessionCategory);
            sessionStartTimestamp = savedInstanceState.getLong(STATE_SESSION_START_TS, sessionStartTimestamp);
            String restoredName = savedInstanceState.getString(STATE_SESSION_NAME, intentSessionName);
            sessionTitle = (restoredName == null || restoredName.trim().isEmpty())
                    ? getString(R.string.workout_default_session) : restoredName;

            long restoredStart = savedInstanceState.getLong(STATE_SESSION_START_ELAPSED, 0L);
            long restoredPaused = savedInstanceState.getLong(STATE_ACCUMULATED_PAUSED_MS, 0L);
            if (restoredStart > 0L) {
                timerController.restoreSessionStart(restoredStart, restoredPaused);
            }

            ArrayList<String> savedExercises = savedInstanceState.getStringArrayList(STATE_EXERCISE_NAMES);
            ArrayList<String> savedRests = savedInstanceState.getStringArrayList(STATE_EXERCISE_RESTS);
            if (restoredSessionId > 0) {
                resumeSessionFromRoom(restoredSessionId, savedExercises, savedRests, false);
                return;
            }
            startFreshSession(sessionTitle, savedExercises != null ? savedExercises : intentExercises);
            return;
        }

        if (intentSessionId > 0) {
            routineId = intentRoutineId;
            resumeSessionFromRoom(intentSessionId, intentExercises, null, true);
            return;
        }

        routineId = intentRoutineId;
        String fallbackName = (intentSessionName == null || intentSessionName.trim().isEmpty())
                ? getString(R.string.workout_default_session)
                : intentSessionName;
        sessionTitle = fallbackName;

        viewModel.findActiveUnfinishedSession(
                routineId > 0 ? routineId : null,
                launchedFromNotification,
                snapshot -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    if (snapshot != null && snapshot.session != null && snapshot.session.id > 0) {
                        bindRestoredSessionSnapshot(snapshot, intentExercises, null, true);
                    } else {
                        startFreshSession(fallbackName, intentExercises);
                    }
                }
        );
    }

    private void restoreSessionFromDraft(@NonNull ActiveWorkoutDraftStore.ActiveWorkoutDraft rawDraft) {
        ActiveWorkoutDraftStore.ActiveWorkoutDraft draft =
                ActiveWorkoutDraftStore.reanchorIfRebooted(
                        rawDraft, SystemClock.elapsedRealtime(), System.currentTimeMillis());

        sessionId = draft.sessionId;
        routineId = draft.routineId;
        sessionCategory = draft.category;
        sessionStartTimestamp = draft.sessionStartTimestamp > 0L
                ? draft.sessionStartTimestamp : System.currentTimeMillis();
        userModifiedRoutineStructure = draft.modifiedRoutine;

        sessionTitle = draft.sessionName.isEmpty()
                ? getString(R.string.workout_default_session) : draft.sessionName;

        timerController.restoreSessionClock(
                draft.timerStartElapsedRealtimeMs,
                draft.timerStartWallClockMs,
                draft.accumulatedPausedMs,
                draft.paused,
                draft.pausedAtElapsedRealtimeMs,
                draft.pausedAtWallClockMs
        );
        publishUiState();

        viewModel.loadWorkoutSessionWithSets(draft.sessionId, snapshot -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            if (snapshot != null && snapshot.session != null
                    && !snapshot.session.isDeleted && !snapshot.session.isFinished) {
                isSessionReady = true;
                observeSessionSetsLive();
                restoreFromDraft(
                        draft.exercises,
                        snapshot.sets == null ? Collections.emptyList() : snapshot.sets,
                        draft.weightUnit
                );
                saveDraftNow(false);
                publishUiState();
                if (finishPending) {
                    saveAndCloseSession();
                }
            } else {
                ActiveWorkoutDraftStore.clear(this);
                startFreshSession(sessionTitle, draft.getExerciseNames());
            }
        });
    }

    private void resumeSessionFromRoom(long existingSessionId,
                                       @Nullable List<String> fallbackExercises,
                                       @Nullable List<String> fallbackRests,
                                       boolean syncClockFromRoom) {
        viewModel.loadWorkoutSessionWithSets(existingSessionId, snapshot -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            if (snapshot != null && snapshot.session != null) {
                bindRestoredSessionSnapshot(snapshot, fallbackExercises, fallbackRests, syncClockFromRoom);
            } else {
                String name = sessionTitle.trim().isEmpty()
                        ? getString(R.string.workout_default_session) : sessionTitle;
                startFreshSession(name, fallbackExercises);
            }
        });
    }

    private void bindRestoredSessionSnapshot(@NonNull GymRepository.ActiveSessionSnapshot snapshot,
                                             @Nullable List<String> fallbackExercises,
                                             @Nullable List<String> fallbackRests,
                                             boolean syncClockFromRoom) {
        sessionId = snapshot.session.id;
        isSessionReady = true;
        if (snapshot.session.routineId != null && snapshot.session.routineId > 0) {
            routineId = snapshot.session.routineId;
        }
        if (snapshot.session.sessionName != null && !snapshot.session.sessionName.trim().isEmpty()) {
            sessionTitle = snapshot.session.sessionName;
        }
        if (snapshot.session.category != null) {
            sessionCategory = RoutineCategory.fromRaw(snapshot.session.category).getStorageValue();
        }
        if (snapshot.session.startTimestamp != null && snapshot.session.startTimestamp > 0) {
            sessionStartTimestamp = snapshot.session.startTimestamp;
        }
        if (syncClockFromRoom) {
            timerController.restoreSessionStartFromWallClock(snapshot.session.startTimestamp);
        }

        observeSessionSetsLive();
        restoreExerciseBlocksFromRoom(snapshot.sets, fallbackExercises, fallbackRests);
        saveDraftNow(false);
        publishUiState();

        if (finishPending) {
            saveAndCloseSession();
        }
    }

    private void startFreshSession(@NonNull String initialSessionName,
                                   @Nullable List<String> initialExercises) {
        List<String> safeExercises = initialExercises == null ? new ArrayList<>() : initialExercises;
        sessionTitle = initialSessionName;
        publishUiState();
        viewModel.startWorkoutSession(
                routineId > 0 ? routineId : null,
                initialSessionName,
                sessionCategory,
                sessionStartTimestamp,
                id -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    sessionId = id;
                    isSessionReady = true;
                    if (pendingSessionName != null && routineId <= 0) {
                        viewModel.updateWorkoutSessionName(sessionId, pendingSessionName);
                    }
                    observeSessionSetsLive();
                    List<RoutineExerciseConfig> configured =
                            RoutineExerciseConfig.parseJsonArray(initialExerciseConfigsJson);
                    if (!configured.isEmpty() && (configured.size() == safeExercises.size() || safeExercises.isEmpty())) {
                        for (RoutineExerciseConfig cfg : configured) {
                            loadConfiguredExerciseBlock(cfg);
                        }
                    } else {
                        for (String exercise : safeExercises) {
                            addExerciseBlockInternal(
                                    UUID.randomUUID().toString(),
                                    exercise,
                                    90,
                                    RoutineExerciseConfig.DEFAULT_TARGET_REPS,
                                    0.0,
                                    Collections.emptyList(),
                                    false);
                        }
                    }
                    saveDraftNow(true);
                    publishUiState();
                    if (finishPending) {
                        saveAndCloseSession();
                    }
                });
    }

    private void observeSessionSetsLive() {
        viewModel.observeSessionSets(sessionId).observe(this, entities -> {
            completedSetsToday.clear();
            if (entities == null) {
                return;
            }
            for (SetLogEntity entity : entities) {
                completedSetsToday.add(new SetLog(
                        entity.id, entity.sessionId, entity.exerciseName, entity.setNumber,
                        entity.weightKg, entity.reps, entity.isCompleted
                ));
            }
        });
    }

    private void scheduleDraftSave() {
        if (isFinishingSession || !isSessionReady || sessionId <= 0L) {
            return;
        }
        uiHandler.removeCallbacks(debouncedDraftSaveRunnable);
        uiHandler.postDelayed(debouncedDraftSaveRunnable, DRAFT_SAVE_DEBOUNCE_MS);
    }

    private void saveDraftNow(boolean immediate) {
        if (isFinishingSession || !isSessionReady || sessionId <= 0L || timerController == null) {
            return;
        }
        uiHandler.removeCallbacks(debouncedDraftSaveRunnable);
        String name = sessionTitle.trim().isEmpty()
                ? getString(R.string.workout_default_session) : sessionTitle.trim();
        ActiveWorkoutDraftStore.ActiveWorkoutDraft draft =
                new ActiveWorkoutDraftStore.ActiveWorkoutDraft(
                        sessionId,
                        routineId,
                        name,
                        sessionCategory,
                        sessionStartTimestamp,
                        timerController.getSessionStartWallClockMillis(),
                        timerController.getSessionStartElapsedRealtime(),
                        SystemClock.elapsedRealtime(),
                        timerController.getRawAccumulatedPausedMillis(),
                        timerController.isSessionPaused(),
                        timerController.getPausedAtElapsedRealtime(),
                        timerController.getPausedAtWallClockMillis(),
                        userModifiedRoutineStructure,
                        currentUnit,
                        exportExerciseDrafts()
                );
        if (immediate) {
            ActiveWorkoutDraftStore.saveImmediate(this, draft);
        } else {
            ActiveWorkoutDraftStore.save(this, draft);
        }
        RestTimerService.syncWorkoutNotification(this);
    }

    public void toggleWorkoutUnitFromChild() {
        toggleWorkoutUnit();
    }

    private void toggleWorkoutUnit() {
        UiHelper.vibrateClick(this);
        String nextUnit = UnitConverter.UNIT_KG.equals(currentUnit)
                ? UnitConverter.UNIT_LB
                : UnitConverter.UNIT_KG;
        applyUnitChange(nextUnit);
        UiHelper.showToast(this, getString(R.string.workout_unit_switched_toast,
                currentUnit.toLowerCase(Locale.US)));
    }

    public void applyUnitChange(@NonNull String newUnit) {
        String normalized = UnitConverter.UNIT_LB.equalsIgnoreCase(newUnit)
                ? UnitConverter.UNIT_LB : UnitConverter.UNIT_KG;
        if (normalized.equals(currentUnit)) {
            return;
        }
        String oldUnit = currentUnit;
        currentUnit = normalized;
        UnitConverter.setPreferredUnit(this, currentUnit);
        for (ExerciseBlockModel block : exerciseBlocks) {
            for (SetRowModel r : block.rows) {
                if (r.weightText != null && !r.weightText.trim().isEmpty()) {
                    try {
                        double oldVal = Double.parseDouble(r.weightText.trim().replace(',', '.'));
                        double kg = UnitConverter.toStorageKg(oldVal, oldUnit);
                        r.weightText = formatCompactWeight(UnitConverter.fromStorageKg(kg, currentUnit));
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
        }
        saveDraftNow(false);
        publishUiState();
    }

    private SharedPreferences getTimerPreferences() {
        return getSharedPreferences("rest_timer_preferences", MODE_PRIVATE);
    }

    private void showEditSessionMetadataDialog() {
        WorkoutSessionMetadataDialog.show(this, sessionTitle,
                sessionCategory, sessionStartTimestamp, (updatedName, category, startTs) -> {
                    sessionTitle = updatedName;
                    sessionCategory = category;
                    sessionStartTimestamp = startTs;
                    if (routineId > 0) {
                        viewModel.updateRoutineName(routineId, updatedName);
                    }
                    if (sessionId > 0) {
                        viewModel.updateWorkoutSessionMetadata(
                                sessionId, updatedName, sessionCategory, sessionStartTimestamp);
                    } else {
                        pendingSessionName = updatedName;
                    }
                    saveDraftNow(false);
                    publishUiState();
                    UiHelper.vibrateSuccess(this);
                    UiHelper.showToast(this, getString(R.string.toast_session_updated));
                });
    }

    private void showPrBanner(PrCalculator.PersonalRecords records) {
        HapticFeedbackHelper.personalRecord(this);
        List<String> recordNames = new ArrayList<>();
        if (records.maxWeight) {
            recordNames.add(getString(R.string.pr_max_weight));
        }
        if (records.estimatedOneRepMax) {
            recordNames.add(getString(R.string.pr_estimated_1rm));
        }
        if (records.singleSetVolume) {
            recordNames.add(getString(R.string.pr_single_set_volume));
        }
        prBannerText = getString(R.string.pr_banner_prefix, String.join(", ", recordNames));
        prCelebrationKey++;
        publishUiState();
        uiHandler.removeCallbacks(hidePrBannerRunnable);
        uiHandler.postDelayed(hidePrBannerRunnable, 3500L);
    }

    private void handleFinishWorkoutRequested() {
        if (routineId > 0 && userModifiedRoutineStructure) {
            WorkoutDialogsHelper.showUpdateRoutineOnFinishDialog(
                    this,
                    () -> {
                        String currentTitle = sessionTitle.trim();
                        if (!currentTitle.isEmpty()) {
                            viewModel.updateRoutineName(routineId, currentTitle);
                        }
                        viewModel.updateRoutineExerciseConfigs(
                                routineId, exportCurrentRoutineConfigs());
                        finishAndSaveSession();
                    },
                    this::finishAndSaveSession
            );
            return;
        }
        finishAndSaveSession();
    }

    private void finishAndSaveSession() {
        timerController.stopSessionChronometer();
        timerController.stopRestTimer();
        if (!isSessionReady) {
            finishPending = true;
            return;
        }
        saveAndCloseSession();
    }

    private void saveAndCloseSession() {
        if (isFinishingSession) {
            return;
        }
        isFinishingSession = true;
        uiHandler.removeCallbacks(debouncedDraftSaveRunnable);
        ActiveWorkoutDraftStore.clear(this);
        RestTimerService.clearAllLiveNotifications(this);
        long elapsedSeconds = timerController.getElapsedSeconds();
        viewModel.finishWorkoutSession(sessionId, elapsedSeconds);
        UiHelper.showToast(this, getString(R.string.toast_session_saved,
                UnitConverter.formatDuration(elapsedSeconds)));
        finish();
    }

    // ==================== HELPERS ====================

    @Nullable
    private ExerciseBlockModel findBlockById(@NonNull String blockId) {
        for (ExerciseBlockModel b : exerciseBlocks) {
            if (b.blockId.equals(blockId)) return b;
        }
        return null;
    }

    private int findBlockIndex(@NonNull String blockId) {
        for (int i = 0; i < exerciseBlocks.size(); i++) {
            if (exerciseBlocks.get(i).blockId.equals(blockId)) return i;
        }
        return -1;
    }

    private List<String> getCurrentExerciseNames() {
        List<String> names = new ArrayList<>(exerciseBlocks.size());
        for (ExerciseBlockModel b : exerciseBlocks) {
            names.add(b.exerciseName);
        }
        return names;
    }

    private List<String> getCurrentExerciseRests() {
        List<String> rests = new ArrayList<>(exerciseBlocks.size());
        for (ExerciseBlockModel b : exerciseBlocks) {
            rests.add(WorkoutTimerController.formatRestSecondsMmSs(b.restSeconds));
        }
        return rests;
    }

    private String nextKey(@NonNull String prefix) {
        return prefix + "_" + keyCounter.getAndIncrement();
    }

    private static String formatCompactWeight(double value) {
        if (!Double.isFinite(value) || value <= 0.0) {
            return "";
        }
        double rounded = Math.round(value * 10.0) / 10.0;
        if (Math.abs(rounded - Math.rint(rounded)) < 0.05) {
            return String.valueOf((long) Math.rint(rounded));
        }
        return String.format(Locale.US, "%.1f", rounded);
    }

    private static double parsePositiveWeight(@Nullable String raw) {
        if (raw == null || raw.trim().isEmpty()) return 0.0;
        try {
            double v = Double.parseDouble(raw.trim().replace(',', '.'));
            return Double.isFinite(v) && v > 0.0 ? v : 0.0;
        } catch (NumberFormatException ignored) {
            return 0.0;
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    public void finish() {
        super.finish();
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, R.anim.slide_in_left, R.anim.slide_out_right);
        } else {
            overridePendingTransition(R.anim.slide_in_left, R.anim.slide_out_right);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        String preferred = UnitConverter.getPreferredUnit(this);
        if (!preferred.equals(currentUnit)) {
            applyUnitChange(preferred);
        }
        if (timerController != null) {
            timerController.refreshSessionChronometerNow();
            publishUiState();
        }
    }

    @Override
    protected void onPause() {
        saveDraftNow(true);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        uiHandler.removeCallbacks(hidePrBannerRunnable);
        uiHandler.removeCallbacks(debouncedDraftSaveRunnable);
        clearAllBlocks();
        if (timerController != null) {
            timerController.destroy();
        }
    }

    private final Runnable stopwatchUiTickRunnable = new Runnable() {
        @Override
        public void run() {
            if (timerController == null || !timerController.getStopwatchState().running) {
                return;
            }
            if (isSessionReady) {
                publishUiState();
            }
            uiHandler.postDelayed(this, 60L);
        }
    };

    private final RestTimerService.StopwatchListener stopwatchUiListener = state -> {
        if (state.running) {
            uiHandler.removeCallbacks(stopwatchUiTickRunnable);
            uiHandler.post(stopwatchUiTickRunnable);
        } else {
            uiHandler.removeCallbacks(stopwatchUiTickRunnable);
        }
        if (isSessionReady) {
            publishUiState();
        }
    };

    @Override
    protected void onStart() {
        super.onStart();
        RestTimerService.addWorkoutDraftListener(workoutNotificationListener);
        if (timerController != null) {
            timerController.addStopwatchListener(stopwatchUiListener);
            timerController.bindRestService();
        }
    }

    @Override
    protected void onStop() {
        saveDraftNow(true);
        uiHandler.removeCallbacks(stopwatchUiTickRunnable);
        RestTimerService.removeWorkoutDraftListener(workoutNotificationListener);
        if (timerController != null) {
            timerController.removeStopwatchListener(stopwatchUiListener);
            timerController.unbindRestService();
        }
        super.onStop();
    }
}
