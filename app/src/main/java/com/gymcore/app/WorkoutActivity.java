package com.gymcore.app;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.widget.Button;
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
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.NestedScrollView;
import androidx.lifecycle.ViewModelProvider;

import com.airbnb.lottie.LottieAnimationView;
import com.google.android.material.button.MaterialButton;
import com.gymcore.app.data.local.RoutineCategory;
import com.gymcore.app.data.local.SetLogEntity;
import com.gymcore.app.data.repository.GymRepository;
import com.gymcore.app.models.RoutineExerciseConfig;
import com.gymcore.app.models.SetLog;
import com.gymcore.app.ui.WorkoutDialogsHelper;
import com.gymcore.app.ui.WorkoutTimerController;
import com.gymcore.app.ui.workout.ActiveWorkoutDraftStore;
import com.gymcore.app.ui.workout.LiveRoutineEditorDialog;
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
    private static final String STATE_EXERCISE_CONFIGS_JSON = "state_exercise_configs_json";
    private static final long DRAFT_SAVE_DEBOUNCE_MS = 250L;

    private WorkoutViewModel viewModel;
    private WorkoutTimerController timerController;
    private long sessionId = -1L;
    private boolean isSessionReady;
    private boolean finishPending;
    private boolean isFinishingSession;
    private String currentUnit;
    private long routineId = -1L;
    private String initialExerciseConfigsJson = "";
    private String pendingSessionName;
    private String sessionCategory = "";
    private long sessionStartTimestamp = System.currentTimeMillis();
    private boolean userModifiedRoutineStructure = false;

    private TextView tvSessionTitle;
    private TextView tvCompactTitle;
    private TextView tvCompactChronometer;
    private TextView tvSessionDateTimeMeta;
    private MaterialButton btnPauseResumeSession;
    private View layoutExpandedHeader;
    private View layoutExpandedTopBar;
    private View layoutCollapsedTopBar;
    private View dividerCompactBar;
    private NestedScrollView scrollExercises;
    private boolean isImeVisible = false;
    private float lastCollapseProgress = 0f;

    private ActivityResultLauncher<Intent> ringTonePicker;
    private TextView tvPrBanner;
    private LottieAnimationView lottiePrCelebration;
    private LinearLayout layoutExercisesContainer;
    private Button btnWorkoutUnit;
    private MaterialButton btnCompactUnit;

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final List<SetLog> completedSetsToday = new ArrayList<>();
    private WorkoutExerciseListController exerciseListController;

    private final Runnable hidePrBannerRunnable = () -> {
        if (tvPrBanner != null) {
            tvPrBanner.setVisibility(View.GONE);
        }
    };

    private final Runnable debouncedDraftSaveRunnable = () -> saveDraftNow(false);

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
        tvCompactTitle = findViewById(R.id.tvCompactTitle);
        tvCompactChronometer = findViewById(R.id.tvCompactChronometer);
        tvSessionDateTimeMeta = findViewById(R.id.tvSessionDateTimeMeta);
        btnPauseResumeSession = findViewById(R.id.btnPauseResumeSession);
        layoutExpandedHeader = findViewById(R.id.layoutExpandedHeader);
        layoutExpandedTopBar = findViewById(R.id.layoutExpandedTopBar);
        layoutCollapsedTopBar = findViewById(R.id.layoutCollapsedTopBar);
        dividerCompactBar = findViewById(R.id.dividerCompactBar);
        scrollExercises = findViewById(R.id.scrollExercises);

        TextView tvChronometer = findViewById(R.id.tvChronometer);
        layoutExercisesContainer = findViewById(R.id.layoutExercisesContainer);
        UiHelper.enableSmoothLayoutTransitions(layoutExercisesContainer);
        exerciseListController = new WorkoutExerciseListController(
                this, viewModel, layoutExercisesContainer, this);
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
        timerController.setSecondaryChronometerView(tvCompactChronometer);

        Button btnBack = findViewById(R.id.btnBack);
        MaterialButton btnEditRoutineLive = findViewById(R.id.btnEditRoutineLive);
        MaterialButton btnCompactFinish = findViewById(R.id.btnCompactFinish);
        Button btnFinishWorkout = findViewById(R.id.btnFinishWorkout);
        MaterialButton btnDiscardWorkout = findViewById(R.id.btnDiscardWorkout);
        Button btnAddExercise = findViewById(R.id.btnAddExercise);
        Button btnRestMinus30 = findViewById(R.id.btnRestMinus30);
        Button btnRestMinus = findViewById(R.id.btnRestMinus);
        Button btnRestMinus5 = findViewById(R.id.btnRestMinus5);
        Button btnRestPlus5 = findViewById(R.id.btnRestPlus5);
        Button btnRestPlus = findViewById(R.id.btnRestPlus);
        Button btnRestPlus30 = findViewById(R.id.btnRestPlus30);
        btnWorkoutUnit = findViewById(R.id.btnWorkoutUnit);
        btnCompactUnit = findViewById(R.id.btnCompactUnit);
        Button btnPlateCalculator = findViewById(R.id.btnPlateCalculator);
        Button btnTimerSound = findViewById(R.id.btnTimerSound);

        UiHelper.attachPressAnimation(btnBack, btnEditRoutineLive, btnCompactUnit, btnCompactFinish,
                btnFinishWorkout, btnDiscardWorkout, btnAddExercise, btnPauseResumeSession,
                btnRestToggle, btnWorkoutUnit, btnPlateCalculator, btnTimerSound);

        setupCollapsibleHeaderAndImeGuard(rootView);
        timerController.setupRestTimerControls(
                btnRestMinus30, btnRestMinus, btnRestMinus5,
                btnRestPlus5, btnRestPlus, btnRestPlus30
        );

        btnWorkoutUnit.setText(currentUnit.toLowerCase(Locale.US));
        if (btnCompactUnit != null) {
            btnCompactUnit.setText(currentUnit.toLowerCase(Locale.US));
            btnCompactUnit.setOnClickListener(v -> toggleWorkoutUnit());
        }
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

        btnPauseResumeSession.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            if (timerController.isSessionPaused()) {
                timerController.resumeSessionChronometer();
            } else {
                timerController.pauseSessionChronometer();
            }
            updateSessionPauseUi();
            saveDraftNow(true);
        });

        btnEditRoutineLive.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            openLiveRoutineEditor();
        });

        btnTimerSound.setOnClickListener(v ->
                WorkoutDialogsHelper.showTimerSoundOptionsDialog(
                        this, getTimerPreferences(), ringTonePicker));
        btnPlateCalculator.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            WorkoutDialogsHelper.showPlateCalculatorDialog(this, currentUnit, 0.0,
                    this::applyUnitChange);
        });
        btnWorkoutUnit.setOnClickListener(v -> toggleWorkoutUnit());

        // Back (button + hardware/gesture) minimizes active workout without ending or discarding
        btnBack.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            minimizeWorkout();
        });
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                minimizeWorkout();
            }
        });

        btnDiscardWorkout.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            WorkoutDialogsHelper.showDiscardWorkoutConfirmation(this, this::discardAndCloseSession);
        });

        btnAddExercise.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            WorkoutDialogsHelper.showAddExerciseDialog(this, (name, restVal) -> {
                userModifiedRoutineStructure = true;
                loadExerciseBlock(name, restVal, Collections.emptyList());
                saveDraftNow(false);
            });
        });

        View.OnClickListener finishListener = v -> {
            UiHelper.vibrateSuccess(this);
            handleFinishWorkoutRequested();
        };
        btnFinishWorkout.setOnClickListener(finishListener);
        btnCompactFinish.setOnClickListener(finishListener);

        initializeOrRestoreSession(savedInstanceState);
        timerController.startSessionChronometer();
        updateSessionPauseUi();
    }

    private void setupCollapsibleHeaderAndImeGuard(@NonNull View rootView) {
        // Observe IME visibility without overriding UiHelper.applyNotchSafePadding's insets listener
        rootView.addOnLayoutChangeListener((v, left, top, right, bottom,
                                            oldLeft, oldTop, oldRight, oldBottom) -> {
            WindowInsetsCompat rootInsets = ViewCompat.getRootWindowInsets(v);
            boolean imeNow = rootInsets != null
                    && rootInsets.isVisible(WindowInsetsCompat.Type.ime());
            boolean imeJustClosed = isImeVisible && !imeNow;
            isImeVisible = imeNow;
            if (imeJustClosed && scrollExercises != null) {
                v.post(() -> applyHeaderCollapseForScrollY(scrollExercises.getScrollY(), true));
            }
        });

        if (scrollExercises != null) {
            scrollExercises.setOnScrollChangeListener(
                    (NestedScrollView.OnScrollChangeListener) (v, scrollX, scrollY, oldScrollX, oldScrollY) -> {
                        WindowInsetsCompat rootInsets = ViewCompat.getRootWindowInsets(rootView);
                        boolean imeNow = rootInsets != null
                                && rootInsets.isVisible(WindowInsetsCompat.Type.ime());
                        isImeVisible = imeNow;
                        if (imeNow) {
                            return;
                        }
                        applyHeaderCollapseForScrollY(scrollY, false);
                    });
        }
    }

    private void applyHeaderCollapseForScrollY(int scrollY, boolean force) {
        if (layoutExpandedHeader == null || layoutExpandedTopBar == null || layoutCollapsedTopBar == null) {
            return;
        }
        int headerHeight = layoutExpandedHeader.getHeight();
        int collapseRange = headerHeight > dp(60) ? Math.max(dp(72), headerHeight - dp(44)) : dp(120);
        float progress = Math.max(0f, Math.min(1f, scrollY / (float) collapseRange));
        if (!force && Math.abs(progress - lastCollapseProgress) < 0.005f) {
            return;
        }
        lastCollapseProgress = progress;

        float expandedAlpha = Math.max(0f, Math.min(1f, 1f - progress * 2.0f));
        float collapsedAlpha = Math.max(0f, Math.min(1f, (progress - 0.35f) / 0.65f));

        layoutExpandedTopBar.setAlpha(expandedAlpha);
        layoutExpandedTopBar.setVisibility(expandedAlpha > 0.03f ? View.VISIBLE : View.INVISIBLE);

        layoutCollapsedTopBar.setAlpha(collapsedAlpha);
        layoutCollapsedTopBar.setTranslationY((1f - collapsedAlpha) * dp(6));
        layoutCollapsedTopBar.setVisibility(collapsedAlpha > 0.03f ? View.VISIBLE : View.INVISIBLE);

        if (dividerCompactBar != null) {
            dividerCompactBar.setAlpha(collapsedAlpha);
        }
    }

    private void setSessionTitleText(@NonNull String title) {
        if (tvSessionTitle != null) {
            tvSessionTitle.setText(title);
        }
        if (tvCompactTitle != null) {
            tvCompactTitle.setText(title);
        }
    }

    private void updateSessionPauseUi() {
        if (timerController == null) {
            return;
        }
        boolean paused = timerController.isSessionPaused();
        if (btnPauseResumeSession != null) {
            btnPauseResumeSession.setText(paused ? R.string.minibar_resume : R.string.minibar_pause);
            btnPauseResumeSession.setTextColor(ContextCompat.getColor(this,
                    paused ? R.color.accent_workout : R.color.btn_secondary_text));
        }
        if (tvCompactChronometer != null) {
            tvCompactChronometer.setTextColor(ContextCompat.getColor(this,
                    paused ? R.color.text_muted : R.color.accent_workout));
        }
    }

    private void openLiveRoutineEditor() {
        List<ActiveWorkoutDraftStore.ExerciseDraft> current = exerciseListController.exportExerciseDrafts();
        String currentName = tvSessionTitle != null
                ? tvSessionTitle.getText().toString().trim()
                : getString(R.string.workout_default_session);
        LiveRoutineEditorDialog.show(this, currentName, current, (updatedSessionName, items) -> {
            boolean nameChanged = !updatedSessionName.equals(currentName);
            if (nameChanged) {
                setSessionTitleText(updatedSessionName);
                userModifiedRoutineStructure = true;
                if (sessionId > 0L) {
                    viewModel.updateWorkoutSessionName(sessionId, updatedSessionName);
                } else {
                    pendingSessionName = updatedSessionName;
                }
            }
            boolean exercisesChanged = exerciseListController.applyLiveEdits(items);
            if (nameChanged || exercisesChanged) {
                userModifiedRoutineStructure = true;
                saveDraftNow(true);
                UiHelper.showToast(this, getString(R.string.workout_live_edit_saved_toast));
            }
        });
    }

    private void minimizeWorkout() {
        saveDraftNow(true);
        UiHelper.showToast(this, getString(R.string.workout_minimized_toast));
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
            updateSessionPauseUi();
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        saveDraftNow(true);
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

        // 1. Restauración prioritaria desde ActiveWorkoutDraftStore (rotación, minibarra,
        //    notificación de descanso, proceso cerrado por Android o reinicio del teléfono)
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

        // 2. Fallback de rotación si aún no existía borrador persistido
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
            setSessionTitleText(restoredName);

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

        // 3. Reanudación explícita mediante EXTRA_SESSION_ID
        if (intentSessionId > 0) {
            routineId = intentRoutineId;
            resumeSessionFromRoom(intentSessionId, intentExercises, null, true);
            return;
        }

        // 4. Revisa si existe una sesión abierta sin finalizar en Room para evitar duplicados
        routineId = intentRoutineId;
        String fallbackName = (intentSessionName == null || intentSessionName.trim().isEmpty())
                ? getString(R.string.workout_default_session)
                : intentSessionName;
        setSessionTitleText(fallbackName);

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

        String title = draft.sessionName.isEmpty()
                ? getString(R.string.workout_default_session)
                : draft.sessionName;
        setSessionTitleText(title);
        renderSessionMetaHeader();

        timerController.restoreSessionClock(
                draft.timerStartElapsedRealtimeMs,
                draft.timerStartWallClockMs,
                draft.accumulatedPausedMs,
                draft.paused,
                draft.pausedAtElapsedRealtimeMs,
                draft.pausedAtWallClockMs
        );
        updateSessionPauseUi();

        viewModel.loadWorkoutSessionWithSets(draft.sessionId, snapshot -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            if (snapshot != null && snapshot.session != null
                    && !snapshot.session.isDeleted && !snapshot.session.isFinished) {
                isSessionReady = true;
                observeSessionSetsLive();
                exerciseListController.restoreFromDraft(
                        draft.exercises,
                        snapshot.sets == null ? Collections.emptyList() : snapshot.sets,
                        draft.weightUnit
                );
                saveDraftNow(false);
                if (finishPending) {
                    saveAndCloseSession();
                }
            } else {
                // La sesión en Room ya no existe o fue finalizada: limpia borrador obsoleto
                ActiveWorkoutDraftStore.clear(this);
                startFreshSession(title, draft.getExerciseNames());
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
            setSessionTitleText(snapshot.session.sessionName);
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
        saveDraftNow(false);

        if (finishPending) {
            saveAndCloseSession();
        }
    }

    private void startFreshSession(@NonNull String initialSessionName,
                                   @Nullable List<String> initialExercises) {
        List<String> safeExercises = initialExercises == null ? new ArrayList<>() : initialExercises;
        setSessionTitleText(initialSessionName);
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
                    List<RoutineExerciseConfig> configured =
                            RoutineExerciseConfig.parseJsonArray(initialExerciseConfigsJson);
                    if (!configured.isEmpty() && (configured.size() == safeExercises.size() || safeExercises.isEmpty())) {
                        for (RoutineExerciseConfig cfg : configured) {
                            exerciseListController.loadConfiguredExerciseBlock(cfg);
                        }
                    } else {
                        for (String exercise : safeExercises) {
                            loadExerciseBlock(exercise, "1:30", Collections.emptyList());
                        }
                    }
                    saveDraftNow(true);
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
        if (isFinishingSession || !isSessionReady || sessionId <= 0L
                || timerController == null || exerciseListController == null) {
            return;
        }
        uiHandler.removeCallbacks(debouncedDraftSaveRunnable);
        String name = tvSessionTitle != null ? tvSessionTitle.getText().toString().trim() : "";
        if (name.isEmpty()) {
            name = getString(R.string.workout_default_session);
        }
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
                        exerciseListController.exportExerciseDrafts()
                );
        if (immediate) {
            ActiveWorkoutDraftStore.saveImmediate(this, draft);
        } else {
            ActiveWorkoutDraftStore.save(this, draft);
        }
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
        String unitLower = currentUnit.toLowerCase(Locale.US);
        if (btnWorkoutUnit != null) {
            btnWorkoutUnit.setText(unitLower);
        }
        if (btnCompactUnit != null) {
            btnCompactUnit.setText(unitLower);
        }
        if (exerciseListController != null) {
            exerciseListController.onUnitChanged(oldUnit, currentUnit);
        }
        saveDraftNow(false);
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
                    setSessionTitleText(updatedName);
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
                    saveDraftNow(false);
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
    public void onDraftChanged() {
        scheduleDraftSave();
    }

    @Override
    public void onPersonalRecord(@NonNull PrCalculator.PersonalRecords records) {
        showPrBanner(records);
    }

    @Override
    public void startRestForExercise(@NonNull String restText, @NonNull String exerciseName) {
        timerController.startRestForExercise(restText, exerciseName);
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
                        String currentTitle = tvSessionTitle != null
                                ? tvSessionTitle.getText().toString().trim() : "";
                        if (!currentTitle.isEmpty()) {
                            viewModel.updateRoutineName(routineId, currentTitle);
                        }
                        viewModel.updateRoutineExerciseConfigs(
                                routineId, exerciseListController.exportCurrentRoutineConfigs());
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
        String preferred = UnitConverter.getPreferredUnit(this);
        if (!preferred.equals(currentUnit)) {
            applyUnitChange(preferred);
        }
        if (timerController != null) {
            timerController.refreshSessionChronometerNow();
            updateSessionPauseUi();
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
        saveDraftNow(true);
        if (timerController != null) {
            timerController.unbindRestService();
        }
        super.onStop();
    }
}
