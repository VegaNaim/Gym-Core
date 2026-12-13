package com.gymcore.app;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.airbnb.lottie.LottieAnimationView;
import com.gymcore.app.data.local.RoutineCategory;
import com.gymcore.app.data.local.SetLogEntity;
import com.gymcore.app.data.repository.GymRepository;
import com.gymcore.app.models.SetLog;
import com.gymcore.app.ui.WorkoutDialogsHelper;
import com.gymcore.app.ui.WorkoutTimerController;
import com.gymcore.app.ui.workout.WorkoutExerciseListController;
import com.gymcore.app.ui.workout.WorkoutSessionMetadataDialog;
import com.gymcore.app.util.DateTimeFormatHelper;
import com.gymcore.app.util.PrCalculator;
import com.gymcore.app.utils.HapticFeedbackHelper;
import com.gymcore.app.utils.UiHelper;
import com.gymcore.app.utils.UnitConverter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class WorkoutActivity extends AppCompatActivity implements WorkoutExerciseListController.Host {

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

    private WorkoutViewModel viewModel;
    private WorkoutTimerController timerController;
    private long sessionId = -1L;
    private boolean isSessionReady;
    private boolean finishPending;
    private boolean isFinishingSession;
    private String currentUnit;
    private long routineId = -1L;
    private String pendingSessionName;
    private String sessionCategory = "";
    private long sessionStartTimestamp = System.currentTimeMillis();
    private boolean userModifiedRoutineStructure = false;
    private TextView tvSessionTitle;
    private TextView tvSessionDateTimeMeta;
    private ActivityResultLauncher<Intent> ringTonePicker;

    private TextView tvPrBanner;
    private LottieAnimationView lottiePrCelebration;
    private LinearLayout layoutExercisesContainer;
    private Button btnWorkoutUnit;
    private LinearLayout layoutRestTimerBar;
    private boolean isKeyboardVisible = false;

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final List<SetLog> completedSetsToday = new ArrayList<>();
    private WorkoutExerciseListController exerciseListController;

    private final Runnable hidePrBannerRunnable = () -> {
        if (tvPrBanner != null) {
            tvPrBanner.setVisibility(View.GONE);
        }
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

        setContentView(R.layout.activity_workout);
        final View rootView = findViewById(R.id.rootWorkout);
        UiHelper.applyNotchSafePadding(this, rootView);

        viewModel = new ViewModelProvider(this).get(WorkoutViewModel.class);
        currentUnit = UnitConverter.getPreferredUnit(this);

        tvSessionTitle = findViewById(R.id.tvSessionTitle);
        tvSessionDateTimeMeta = findViewById(R.id.tvSessionDateTimeMeta);
        TextView tvChronometer = findViewById(R.id.tvChronometer);
        layoutExercisesContainer = findViewById(R.id.layoutExercisesContainer);
        UiHelper.enableSmoothLayoutTransitions(layoutExercisesContainer);
        exerciseListController = new WorkoutExerciseListController(
                this, viewModel, layoutExercisesContainer, this);
        layoutRestTimerBar = findViewById(R.id.layoutRestTimerBar);
        tvPrBanner = findViewById(R.id.tvPrBanner);
        lottiePrCelebration = findViewById(R.id.lottiePrCelebration);
        if (lottiePrCelebration != null) {
            lottiePrCelebration.setAnimation("animations/anim_pr_celebration.json");
            lottiePrCelebration.addAnimatorListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    if (lottiePrCelebration != null) {
                        lottiePrCelebration.setVisibility(View.GONE);
                    }
                }
            });
        }
        TextView tvRestTimer = findViewById(R.id.tvRestTimer);
        Button btnRestToggle = findViewById(R.id.btnRestToggle);

        timerController = new WorkoutTimerController(this, tvChronometer, tvRestTimer, btnRestToggle);

        Button btnBack = findViewById(R.id.btnBack);
        Button btnFinishWorkout = findViewById(R.id.btnFinishWorkout);
        Button btnAddExercise = findViewById(R.id.btnAddExercise);
        Button btnRestMinus30 = findViewById(R.id.btnRestMinus30);
        Button btnRestMinus = findViewById(R.id.btnRestMinus);
        Button btnRestMinus5 = findViewById(R.id.btnRestMinus5);
        Button btnRestPlus5 = findViewById(R.id.btnRestPlus5);
        Button btnRestPlus = findViewById(R.id.btnRestPlus);
        Button btnRestPlus30 = findViewById(R.id.btnRestPlus30);
        btnWorkoutUnit = findViewById(R.id.btnWorkoutUnit);
        Button btnPlateCalculator = findViewById(R.id.btnPlateCalculator);
        Button btnTimerSound = findViewById(R.id.btnTimerSound);

        UiHelper.attachPressAnimation(btnBack, btnFinishWorkout, btnAddExercise, btnRestToggle,
                btnWorkoutUnit, btnPlateCalculator, btnTimerSound);

        setupKeyboardAutoHideTimer(rootView);
        timerController.setupRestTimerControls(
                btnRestMinus30, btnRestMinus, btnRestMinus5,
                btnRestPlus5, btnRestPlus, btnRestPlus30
        );

        btnWorkoutUnit.setText(currentUnit.toLowerCase(Locale.US));
        tvSessionTitle.setContentDescription(getString(R.string.cd_edit_session_name));
        UiHelper.attachPressAnimation(tvSessionTitle);
        tvSessionTitle.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            showEditSessionMetadataDialog();
        });
        if (tvSessionDateTimeMeta != null) {
            UiHelper.attachPressAnimation(tvSessionDateTimeMeta);
            tvSessionDateTimeMeta.setOnClickListener(v -> {
                UiHelper.vibrateClick(this);
                showEditSessionMetadataDialog();
            });
        }
        renderSessionMetaHeader();
        btnTimerSound.setOnClickListener(v ->
                WorkoutDialogsHelper.showTimerSoundOptionsDialog(
                        this, getTimerPreferences(), ringTonePicker));
        btnPlateCalculator.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            WorkoutDialogsHelper.showPlateCalculatorDialog(this, currentUnit, 0.0);
        });
        btnWorkoutUnit.setOnClickListener(v -> toggleWorkoutUnit());

        btnBack.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            WorkoutDialogsHelper.showExitConfirmation(
                    this,
                    this::handleFinishWorkoutRequested,
                    () -> {
                        timerController.stopSessionChronometer();
                        timerController.stopRestTimer();
                        if (sessionId > 0) {
                            viewModel.discardWorkoutSession(sessionId);
                        }
                        finish();
                    }
            );
        });

        btnAddExercise.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            WorkoutDialogsHelper.showAddExerciseDialog(this, (name, restVal) -> {
                userModifiedRoutineStructure = true;
                loadExerciseBlock(name, restVal, Collections.emptyList());
            });
        });

        btnFinishWorkout.setOnClickListener(v -> {
            UiHelper.vibrateSuccess(this);
            handleFinishWorkoutRequested();
        });

        initializeOrRestoreSession(savedInstanceState);
        timerController.startSessionChronometer();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putLong(EXTRA_SESSION_ID, sessionId);
        outState.putLong(STATE_ROUTINE_ID, routineId);
        if (tvSessionTitle != null) {
            outState.putString(STATE_SESSION_NAME, tvSessionTitle.getText().toString());
        }
        if (timerController != null) {
            outState.putLong(STATE_SESSION_START_ELAPSED, timerController.getSessionStartElapsedRealtime());
            outState.putLong(STATE_ACCUMULATED_PAUSED_MS, timerController.getAccumulatedPausedMillis());
        }
        outState.putBoolean(STATE_MODIFIED_ROUTINE, userModifiedRoutineStructure);
        outState.putString(STATE_SESSION_CATEGORY, sessionCategory);
        outState.putLong(STATE_SESSION_START_TS, sessionStartTimestamp);
        outState.putStringArrayList(STATE_EXERCISE_NAMES, new ArrayList<>(getCurrentExerciseNames()));
        outState.putStringArrayList(STATE_EXERCISE_RESTS, new ArrayList<>(getCurrentExerciseRests()));
    }

    private void initializeOrRestoreSession(@Nullable Bundle savedInstanceState) {
        String intentSessionName = getIntent().getStringExtra("session_name");
        String intentCategory = getIntent().getStringExtra("routine_category");
        if (intentCategory != null && !intentCategory.trim().isEmpty()) {
            sessionCategory = RoutineCategory.fromRaw(intentCategory).getStorageValue();
        }
        long intentRoutineId = getIntent().getLongExtra("routine_id", -1L);
        long intentSessionId = getIntent().getLongExtra(EXTRA_SESSION_ID, -1L);
        ArrayList<String> intentExercises = getIntent().getStringArrayListExtra("exercises");
        boolean launchedFromNotification = intentSessionName == null
                && intentRoutineId <= 0 && intentExercises == null;

        // 1. Restauración exacta tras rotación de pantalla o recreación del proceso
        if (savedInstanceState != null) {
            long restoredSessionId = savedInstanceState.getLong(EXTRA_SESSION_ID, -1L);
            routineId = savedInstanceState.getLong(STATE_ROUTINE_ID, intentRoutineId);
            userModifiedRoutineStructure = savedInstanceState.getBoolean(STATE_MODIFIED_ROUTINE, false);
            sessionCategory = savedInstanceState.getString(STATE_SESSION_CATEGORY, sessionCategory);
            sessionStartTimestamp = savedInstanceState.getLong(STATE_SESSION_START_TS, sessionStartTimestamp);
            renderSessionMetaHeader();
            String restoredName = savedInstanceState.getString(STATE_SESSION_NAME, intentSessionName);
            if (restoredName == null || restoredName.trim().isEmpty()) {
                restoredName = getString(R.string.workout_default_session);
            }
            tvSessionTitle.setText(restoredName);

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
            startFreshSession(restoredName, savedExercises != null ? savedExercises : intentExercises);
            return;
        }

        // 2. Reanudación explícita mediante EXTRA_SESSION_ID
        if (intentSessionId > 0) {
            routineId = intentRoutineId;
            resumeSessionFromRoom(intentSessionId, intentExercises, null, true);
            return;
        }

        // 3. Revisa si existe una sesión abierta sin finalizar en Room para evitar crear una vacía
        routineId = intentRoutineId;
        String fallbackName = (intentSessionName == null || intentSessionName.trim().isEmpty())
                ? getString(R.string.workout_default_session)
                : intentSessionName;
        tvSessionTitle.setText(fallbackName);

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
                String name = tvSessionTitle.getText().toString();
                if (name.trim().isEmpty()) {
                    name = getString(R.string.workout_default_session);
                }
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
            tvSessionTitle.setText(snapshot.session.sessionName);
        }
        if (snapshot.session.category != null) {
            sessionCategory = RoutineCategory.fromRaw(snapshot.session.category).getStorageValue();
        }
        if (snapshot.session.startTimestamp != null && snapshot.session.startTimestamp > 0) {
            sessionStartTimestamp = snapshot.session.startTimestamp;
        }
        renderSessionMetaHeader();
        if (syncClockFromRoom) {
            timerController.restoreSessionStartFromWallClock(snapshot.session.startTimestamp);
        }

        observeSessionSetsLive();
        exerciseListController.restoreExerciseBlocks(snapshot.sets, fallbackExercises, fallbackRests);

        if (finishPending) {
            saveAndCloseSession();
        }
    }

    private void startFreshSession(@NonNull String initialSessionName,
                                   @Nullable List<String> initialExercises) {
        List<String> safeExercises = initialExercises == null ? new ArrayList<>() : initialExercises;
        tvSessionTitle.setText(initialSessionName);
        renderSessionMetaHeader();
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
            for (String exercise : safeExercises) {
                loadExerciseBlock(exercise, "90", Collections.emptyList());
            }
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

    private void toggleWorkoutUnit() {
        UiHelper.vibrateClick(this);
        String oldUnit = currentUnit;
        currentUnit = UnitConverter.UNIT_KG.equals(currentUnit)
                ? UnitConverter.UNIT_LB
                : UnitConverter.UNIT_KG;
        UnitConverter.setPreferredUnit(this, currentUnit);
        btnWorkoutUnit.setText(currentUnit.toLowerCase(Locale.US));

        exerciseListController.onUnitChanged(oldUnit, currentUnit);
        UiHelper.showToast(this, getString(R.string.workout_unit_switched_toast,
                currentUnit.toLowerCase(Locale.US)));
    }

    private void setupKeyboardAutoHideTimer(final View rootView) {
        rootView.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            Rect r = new Rect();
            rootView.getWindowVisibleDisplayFrame(r);
            int screenHeight = rootView.getRootView().getHeight();
            int keypadHeight = screenHeight - r.bottom;
            boolean open = keypadHeight > screenHeight * 0.15f;

            if (open != isKeyboardVisible) {
                isKeyboardVisible = open;
                layoutRestTimerBar.setVisibility(open ? View.GONE : View.VISIBLE);
            }
        });
    }

    private SharedPreferences getTimerPreferences() {
        return getSharedPreferences("rest_timer_preferences", MODE_PRIVATE);
    }

    private void renderSessionMetaHeader() {
        if (tvSessionDateTimeMeta == null) return;
        String dateTimeStr = DateTimeFormatHelper.formatDateTime(sessionStartTimestamp);
        RoutineCategory cat = RoutineCategory.fromRaw(sessionCategory);
        if (cat != RoutineCategory.NONE) {
            tvSessionDateTimeMeta.setText(getString(cat.getLabelRes()) + " · " + dateTimeStr);
        } else {
            tvSessionDateTimeMeta.setText(dateTimeStr);
        }
    }

    private void showEditSessionMetadataDialog() {
        WorkoutSessionMetadataDialog.show(this, tvSessionTitle.getText().toString(),
                sessionCategory, sessionStartTimestamp, (updatedName, category, startTs) -> {
                    tvSessionTitle.setText(updatedName);
                    tvSessionTitle.setContentDescription(getString(R.string.cd_edit_routine_name, updatedName));
                    sessionCategory = category;
                    sessionStartTimestamp = startTs;
                    renderSessionMetaHeader();
                    if (routineId > 0) {
                        viewModel.updateRoutineName(routineId, updatedName);
                    }
                    if (sessionId > 0) {
                        viewModel.updateWorkoutSessionMetadata(
                                sessionId, updatedName, sessionCategory, sessionStartTimestamp);
                    } else {
                        pendingSessionName = updatedName;
                    }
                    UiHelper.vibrateSuccess(this);
                    UiHelper.showToast(this, getString(R.string.toast_session_updated));
                });
    }

    // ================= EJERCICIOS Y SERIES (WorkoutExerciseListController) =================

    private void loadExerciseBlock(String exerciseName, String initialRest,
                                   @NonNull List<SetLogEntity> restoredSets) {
        exerciseListController.loadExerciseBlock(exerciseName, initialRest, restoredSets);
    }

    private List<String> getCurrentExerciseNames() {
        return exerciseListController.getCurrentExerciseNames();
    }

    private List<String> getCurrentExerciseRests() {
        return exerciseListController.getCurrentExerciseRests();
    }

    @Override
    public long getSessionId() {
        return sessionId;
    }

    @NonNull
    @Override
    public String getCurrentUnit() {
        return currentUnit;
    }

    @Override
    public void onStructureModified() {
        userModifiedRoutineStructure = true;
    }

    @Override
    public void onPersonalRecord(@NonNull PrCalculator.PersonalRecords records) {
        showPrBanner(records);
    }

    @Override
    public void startRestForExercise(@NonNull String restSeconds, @NonNull String exerciseName) {
        timerController.startRestForExercise(restSeconds, exerciseName);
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
        tvPrBanner.setText(getString(R.string.pr_banner_prefix, String.join(", ", recordNames)));
        tvPrBanner.setVisibility(View.VISIBLE);
        if (lottiePrCelebration != null) {
            lottiePrCelebration.cancelAnimation();
            lottiePrCelebration.setProgress(0f);
            lottiePrCelebration.setVisibility(View.VISIBLE);
            lottiePrCelebration.playAnimation();
        }
        uiHandler.removeCallbacks(hidePrBannerRunnable);
        uiHandler.postDelayed(hidePrBannerRunnable, 3500L);
    }


    private void handleFinishWorkoutRequested() {
        if (routineId > 0 && userModifiedRoutineStructure) {
            WorkoutDialogsHelper.showUpdateRoutineOnFinishDialog(
                    this,
                    () -> {
                        viewModel.updateRoutineExercises(routineId, getCurrentExerciseNames());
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
        long elapsedSeconds = timerController.getElapsedSeconds();
        viewModel.finishWorkoutSession(sessionId, elapsedSeconds);
        UiHelper.showToast(this, getString(R.string.toast_session_saved,
                UnitConverter.formatDuration(elapsedSeconds)));
        finish();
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

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (timerController != null) {
            timerController.refreshSessionChronometerNow();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        uiHandler.removeCallbacks(hidePrBannerRunnable);
        if (timerController != null) {
            timerController.destroy();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (timerController != null) {
            timerController.bindRestService();
        }
    }

    @Override
    protected void onStop() {
        if (timerController != null) {
            timerController.unbindRestService();
        }
        super.onStop();
    }
}
