package com.gymcore.app;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.content.ClipData;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.text.InputType;
import android.text.method.DigitsKeyListener;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.OvershootInterpolator;
import android.app.AlertDialog;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;
import androidx.lifecycle.ViewModelProvider;

import com.airbnb.lottie.LottieAnimationView;
import com.google.android.material.button.MaterialButton;
import com.gymcore.app.data.local.RoutineCategory;
import com.gymcore.app.data.local.SetLogEntity;
import com.gymcore.app.data.local.SetType;
import com.gymcore.app.data.repository.GymRepository;
import com.gymcore.app.models.SetLog;
import com.gymcore.app.ui.ExerciseGuideBottomSheet;
import com.gymcore.app.ui.WorkoutDialogsHelper;
import com.gymcore.app.ui.WorkoutTimerController;
import com.gymcore.app.util.DateTimeFormatHelper;
import com.gymcore.app.util.PrCalculator;
import com.gymcore.app.utils.HapticFeedbackHelper;
import com.gymcore.app.utils.UiHelper;
import com.gymcore.app.utils.UnitConverter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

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
    private final Map<String, List<SetLog>> previousSetsByExercise = new HashMap<>();
    private final List<UnitRefreshListener> unitRefreshListeners = new ArrayList<>();

    private View draggedExerciseView;
    private View draggedSetView;
    private LinearLayout draggedSetParent;

    private interface UnitRefreshListener {
        void onUnitChanged(String oldUnit, String newUnit);
    }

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
            showEditWorkoutNameDialog();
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

        // Agrupa las series ya registradas en Room por ejercicio conservando el orden
        LinkedHashMap<String, List<SetLogEntity>> setsByExerciseKey = new LinkedHashMap<>();
        LinkedHashMap<String, String> displayNameByKey = new LinkedHashMap<>();
        Map<String, String> restByKey = new HashMap<>();

        if (fallbackExercises != null) {
            for (int i = 0; i < fallbackExercises.size(); i++) {
                String ex = fallbackExercises.get(i);
                if (ex == null || ex.trim().isEmpty()) continue;
                String key = ex.trim().toLowerCase(Locale.US);
                displayNameByKey.put(key, ex.trim());
                setsByExerciseKey.put(key, new ArrayList<>());
                if (fallbackRests != null && i < fallbackRests.size() && fallbackRests.get(i) != null) {
                    restByKey.put(key, fallbackRests.get(i));
                }
            }
        }

        for (SetLogEntity entity : snapshot.sets) {
            if (entity.isDeleted || entity.exerciseName == null || entity.exerciseName.trim().isEmpty()) {
                continue;
            }
            String clean = entity.exerciseName.trim();
            String key = clean.toLowerCase(Locale.US);
            if (!displayNameByKey.containsKey(key)) {
                displayNameByKey.put(key, clean);
            }
            setsByExerciseKey.computeIfAbsent(key, k -> new ArrayList<>()).add(entity);
        }

        for (Map.Entry<String, String> entry : displayNameByKey.entrySet()) {
            String key = entry.getKey();
            String exName = entry.getValue();
            String rest = restByKey.containsKey(key) ? restByKey.get(key) : "90";
            List<SetLogEntity> restoredSets = setsByExerciseKey.get(key);
            loadExerciseBlock(exName, rest, restoredSets == null ? Collections.emptyList() : restoredSets);
        }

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

        for (UnitRefreshListener listener : unitRefreshListeners) {
            listener.onUnitChanged(oldUnit, currentUnit);
        }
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

    private void showEditWorkoutNameDialog() {
        showEditSessionMetadataDialog();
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
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(12), dp(20), dp(8));
        scroll.addView(root);

        final RoutineCategory[] selectedCat = {RoutineCategory.fromRaw(sessionCategory)};
        final long[] pickedTs = {sessionStartTimestamp > 0 ? sessionStartTimestamp : System.currentTimeMillis()};

        TextView lblName = new TextView(this);
        lblName.setText(R.string.common_name);
        lblName.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        lblName.setTextSize(12f);
        lblName.setPadding(0, 0, 0, dp(4));
        root.addView(lblName);

        EditText etName = new EditText(this);
        etName.setSingleLine(true);
        etName.setText(tvSessionTitle.getText().toString());
        etName.setSelection(etName.length());
        etName.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        etName.setBackground(ContextCompat.getDrawable(this, R.drawable.bg_input_rounded));
        etName.setPadding(dp(12), dp(10), dp(12), dp(10));
        root.addView(etName, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView lblCat = new TextView(this);
        lblCat.setText(R.string.routine_category_label);
        lblCat.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        lblCat.setTextSize(12f);
        lblCat.setPadding(0, dp(12), 0, dp(6));
        root.addView(lblCat);

        HorizontalScrollView catScroll = new HorizontalScrollView(this);
        catScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout catPills = new LinearLayout(this);
        catPills.setOrientation(LinearLayout.HORIZONTAL);
        catScroll.addView(catPills);
        root.addView(catScroll);

        Runnable renderCats = new Runnable() {
            @Override
            public void run() {
                catPills.removeAllViews();
                for (RoutineCategory cat : RoutineCategory.selectableCategories()) {
                    MaterialButton pill = new MaterialButton(WorkoutActivity.this);
                    pill.setAllCaps(false);
                    pill.setText(cat.getLabelRes());
                    pill.setTextSize(12f);
                    pill.setSingleLine(true);
                    pill.setInsetTop(0);
                    pill.setInsetBottom(0);
                    pill.setMinWidth(0);
                    pill.setPadding(dp(10), 0, dp(10), 0);
                    pill.setCornerRadius(dp(10));
                    boolean active = selectedCat[0] == cat;
                    if (active) {
                        pill.setTypeface(pill.getTypeface(), Typeface.BOLD);
                        pill.setBackgroundTintList(ContextCompat.getColorStateList(WorkoutActivity.this, R.color.pastel_blue));
                        pill.setTextColor(ContextCompat.getColor(WorkoutActivity.this, R.color.bg_dark));
                        pill.setStrokeWidth(0);
                    } else {
                        pill.setBackgroundTintList(ContextCompat.getColorStateList(WorkoutActivity.this, R.color.btn_secondary_bg));
                        pill.setTextColor(ContextCompat.getColor(WorkoutActivity.this, R.color.btn_secondary_text));
                        pill.setStrokeColorResource(R.color.btn_secondary_stroke);
                        pill.setStrokeWidth(dp(1));
                    }
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, dp(32));
                    lp.setMargins(0, 0, dp(6), 0);
                    pill.setLayoutParams(lp);
                    pill.setOnClickListener(v -> {
                        selectedCat[0] = (selectedCat[0] == cat) ? RoutineCategory.NONE : cat;
                        this.run();
                    });
                    catPills.addView(pill);
                }
            }
        };
        renderCats.run();

        TextView lblDate = new TextView(this);
        lblDate.setText(R.string.datetime_label);
        lblDate.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        lblDate.setTextSize(12f);
        lblDate.setPadding(0, dp(12), 0, dp(6));
        root.addView(lblDate);

        LinearLayout dtRow = new LinearLayout(this);
        dtRow.setOrientation(LinearLayout.HORIZONTAL);
        MaterialButton btnDate = new MaterialButton(this);
        btnDate.setAllCaps(false);
        btnDate.setText(DateTimeFormatHelper.formatDateOnly(pickedTs[0]));
        btnDate.setTextSize(12.5f);
        btnDate.setInsetTop(0);
        btnDate.setInsetBottom(0);
        btnDate.setCornerRadius(dp(10));
        btnDate.setBackgroundTintList(ContextCompat.getColorStateList(this, R.color.btn_secondary_bg));
        btnDate.setTextColor(ContextCompat.getColor(this, R.color.btn_secondary_text));
        btnDate.setStrokeColorResource(R.color.btn_secondary_stroke);
        btnDate.setStrokeWidth(dp(1));
        LinearLayout.LayoutParams dpL = new LinearLayout.LayoutParams(0, dp(36), 1.3f);
        dpL.setMargins(0, 0, dp(6), 0);
        btnDate.setLayoutParams(dpL);

        MaterialButton btnTime = new MaterialButton(this);
        btnTime.setAllCaps(false);
        btnTime.setText(DateTimeFormatHelper.formatTimeOnly(pickedTs[0]));
        btnTime.setTextSize(12.5f);
        btnTime.setInsetTop(0);
        btnTime.setInsetBottom(0);
        btnTime.setCornerRadius(dp(10));
        btnTime.setBackgroundTintList(ContextCompat.getColorStateList(this, R.color.btn_secondary_bg));
        btnTime.setTextColor(ContextCompat.getColor(this, R.color.btn_secondary_text));
        btnTime.setStrokeColorResource(R.color.btn_secondary_stroke);
        btnTime.setStrokeWidth(dp(1));
        btnTime.setLayoutParams(new LinearLayout.LayoutParams(0, dp(36), 0.8f));

        btnDate.setOnClickListener(v -> DateTimeFormatHelper.showDatePicker(
                this, pickedTs[0], updated -> {
                    pickedTs[0] = updated;
                    btnDate.setText(DateTimeFormatHelper.formatDateOnly(updated));
                }));
        btnTime.setOnClickListener(v -> DateTimeFormatHelper.showTimePicker(
                this, pickedTs[0], updated -> {
                    pickedTs[0] = updated;
                    btnTime.setText(DateTimeFormatHelper.formatTimeOnly(updated));
                }));

        dtRow.addView(btnDate);
        dtRow.addView(btnTime);
        root.addView(dtRow);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.dialog_edit_session_title)
                .setView(scroll)
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.common_save, null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String updatedName = etName.getText().toString().trim();
                    if (updatedName.isEmpty()) {
                        etName.setError(getString(R.string.error_enter_name));
                        return;
                    }
                    tvSessionTitle.setText(updatedName);
                    tvSessionTitle.setContentDescription(getString(R.string.cd_edit_routine_name, updatedName));
                    sessionCategory = selectedCat[0].getStorageValue();
                    sessionStartTimestamp = pickedTs[0];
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
                    dialog.dismiss();
                }));
        dialog.show();
    }

    private void showEditExerciseNameDialog(String[] exerciseName, TextView titleView) {
        String oldName = exerciseName[0];
        WorkoutDialogsHelper.showEditNameDialog(this,
                getString(R.string.dialog_edit_exercise_title),
                oldName,
                updatedName -> {
                    if (updatedName.equals(oldName)) {
                        return;
                    }
                    exerciseName[0] = updatedName;
                    titleView.setText(updatedName);
                    titleView.setContentDescription(getString(R.string.cd_edit_exercise_name, updatedName));
                    List<SetLog> previous = previousSetsByExercise.remove(oldName);
                    if (previous != null) {
                        previousSetsByExercise.put(updatedName, previous);
                    }
                    userModifiedRoutineStructure = true;
                    if (sessionId > 0) {
                        viewModel.renameSessionExercise(sessionId, oldName, updatedName);
                    }
                });
    }

    // ================= ARRASTRAR Y SOLTAR (LONG PRESS) =================

    private void enableExerciseDrag(View handleView, final LinearLayout exerciseCard) {
        handleView.setOnLongClickListener(v -> {
            HapticFeedbackHelper.dragStarted(this);
            draggedExerciseView = exerciseCard;
            ClipData data = ClipData.newPlainText("exercise", "move");
            View.DragShadowBuilder shadowBuilder = new View.DragShadowBuilder(exerciseCard);
            exerciseCard.setAlpha(0.6f);
            exerciseCard.startDragAndDrop(data, shadowBuilder, exerciseCard, 0);
            return true;
        });

        exerciseCard.setOnDragListener((targetView, event) -> {
            if (draggedExerciseView == null || draggedExerciseView == targetView) {
                return event.getAction() == DragEvent.ACTION_DRAG_STARTED;
            }
            int action = event.getAction();
            if (action == DragEvent.ACTION_DRAG_STARTED) {
                return true;
            } else if (action == DragEvent.ACTION_DRAG_ENTERED) {
                int fromIdx = layoutExercisesContainer.indexOfChild(draggedExerciseView);
                int toIdx = layoutExercisesContainer.indexOfChild(targetView);
                if (fromIdx >= 0 && toIdx >= 0 && fromIdx != toIdx) {
                    layoutExercisesContainer.removeViewAt(fromIdx);
                    layoutExercisesContainer.addView(draggedExerciseView, toIdx);
                    userModifiedRoutineStructure = true;
                }
                return true;
            } else if (action == DragEvent.ACTION_DROP || action == DragEvent.ACTION_DRAG_ENDED) {
                draggedExerciseView.setAlpha(1.0f);
                if (action == DragEvent.ACTION_DRAG_ENDED) {
                    draggedExerciseView = null;
                }
                return true;
            }
            return false;
        });
    }

    private void enableSetDrag(View handleView, final LinearLayout setRow, final LinearLayout setsContainer) {
        handleView.setOnLongClickListener(v -> {
            HapticFeedbackHelper.dragStarted(this);
            draggedSetView = setRow;
            draggedSetParent = setsContainer;
            ClipData data = ClipData.newPlainText("set", "move");
            View.DragShadowBuilder shadowBuilder = new View.DragShadowBuilder(setRow);
            setRow.setAlpha(0.55f);
            setRow.startDragAndDrop(data, shadowBuilder, setRow, 0);
            return true;
        });

        setRow.setOnDragListener((targetView, event) -> {
            if (draggedSetView == null || draggedSetParent != setsContainer || draggedSetView == targetView) {
                return event.getAction() == DragEvent.ACTION_DRAG_STARTED;
            }
            int action = event.getAction();
            if (action == DragEvent.ACTION_DRAG_STARTED) {
                return true;
            } else if (action == DragEvent.ACTION_DRAG_ENTERED) {
                int fromIdx = setsContainer.indexOfChild(draggedSetView);
                int toIdx = setsContainer.indexOfChild(targetView);
                if (fromIdx >= 0 && toIdx >= 0 && fromIdx != toIdx) {
                    setsContainer.removeViewAt(fromIdx);
                    setsContainer.addView(draggedSetView, toIdx);
                    renumberSets(setsContainer);
                }
                return true;
            } else if (action == DragEvent.ACTION_DROP || action == DragEvent.ACTION_DRAG_ENDED) {
                draggedSetView.setAlpha(1.0f);
                renumberSets(setsContainer);
                if (action == DragEvent.ACTION_DRAG_ENDED) {
                    draggedSetView = null;
                    draggedSetParent = null;
                }
                return true;
            }
            return false;
        });
    }

    private void renumberSets(LinearLayout setsContainer) {
        for (int i = 0; i < setsContainer.getChildCount(); i++) {
            View child = setsContainer.getChildAt(i);
            TextView tvNum = child.findViewWithTag("set_number_tv");
            if (tvNum != null) {
                tvNum.setText(String.valueOf(i + 1));
            }
        }
    }

    // ================= EJERCICIOS Y SERIES =================

    private void loadExerciseBlock(String exerciseName, String initialRest,
                                   @NonNull List<SetLogEntity> restoredSets) {
        LiveData<List<SetLog>> liveData = viewModel.observePreviousSessionSets(exerciseName, sessionId);
        liveData.observe(this, new Observer<List<SetLog>>() {
            @Override
            public void onChanged(List<SetLog> previousSets) {
                liveData.removeObserver(this);
                addExerciseBlock(exerciseName, initialRest,
                        previousSets == null ? Collections.emptyList() : previousSets,
                        restoredSets);
            }
        });
    }

    private void addExerciseBlock(String exerciseName, String initialRest,
                                  List<SetLog> previousSets,
                                  List<SetLogEntity> restoredSets) {
        final String[] activeExerciseName = {exerciseName};
        final LinearLayout card = new LinearLayout(this);
        card.setTag(activeExerciseName);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(ContextCompat.getDrawable(this, R.drawable.bg_card_rounded));
        card.setPadding(dp(10), dp(12), dp(10), dp(12));

        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        cardParams.setMargins(0, 0, 0, dp(12));
        card.setLayoutParams(cardParams);

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.setPadding(0, 0, 0, dp(6));

        TextView tvDragHandle = new TextView(this);
        tvDragHandle.setText("☰");
        tvDragHandle.setTextSize(15f);
        tvDragHandle.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        tvDragHandle.setPadding(dp(4), 0, dp(6), 0);

        TextView tvExName = new TextView(this);
        tvExName.setText(activeExerciseName[0]);
        tvExName.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        tvExName.setTextSize(16f);
        tvExName.setTypeface(tvExName.getTypeface(), Typeface.BOLD);
        tvExName.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tvExName.setContentDescription(getString(R.string.cd_edit_exercise_name, exerciseName));
        UiHelper.attachPressAnimation(tvExName);
        tvExName.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            showEditExerciseNameDialog(activeExerciseName, tvExName);
        });

        ImageButton btnExerciseGuide = new ImageButton(this);
        btnExerciseGuide.setImageResource(R.drawable.ic_info);
        btnExerciseGuide.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        btnExerciseGuide.setBackground(ContextCompat.getDrawable(this, R.drawable.bg_input_rounded));
        btnExerciseGuide.setPadding(dp(6), dp(6), dp(6), dp(6));
        btnExerciseGuide.setContentDescription(getString(R.string.cd_exercise_guide));
        LinearLayout.LayoutParams guideParams = new LinearLayout.LayoutParams(dp(32), dp(32));
        guideParams.setMargins(dp(4), 0, dp(6), 0);
        btnExerciseGuide.setLayoutParams(guideParams);
        UiHelper.attachPressAnimation(btnExerciseGuide);
        btnExerciseGuide.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            ExerciseGuideBottomSheet.newInstance(activeExerciseName[0])
                    .show(getSupportFragmentManager(), "exercise_guide");
        });

        MaterialButton btnDeleteExercise = new MaterialButton(this);
        btnDeleteExercise.setAllCaps(false);
        btnDeleteExercise.setText(R.string.btn_remove_short);
        btnDeleteExercise.setTextSize(12f);
        btnDeleteExercise.setPadding(dp(8), 0, dp(8), 0);
        btnDeleteExercise.setCornerRadius(dp(12));
        btnDeleteExercise.setBackgroundTintList(ContextCompat.getColorStateList(this, R.color.btn_secondary_bg));
        btnDeleteExercise.setTextColor(ContextCompat.getColor(this, R.color.negative_drop));
        btnDeleteExercise.setStrokeColorResource(R.color.btn_secondary_stroke);
        btnDeleteExercise.setStrokeWidth(dp(1));
        btnDeleteExercise.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)));
        btnDeleteExercise.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            WorkoutDialogsHelper.showRemoveExerciseDialog(this, activeExerciseName[0], () -> {
                userModifiedRoutineStructure = true;
                layoutExercisesContainer.removeView(card);
            });
        });

        enableExerciseDrag(tvDragHandle, card);

        titleRow.addView(tvDragHandle);
        titleRow.addView(tvExName);
        titleRow.addView(btnExerciseGuide);
        titleRow.addView(btnDeleteExercise);
        card.addView(titleRow);

        LinearLayout restRow = new LinearLayout(this);
        restRow.setOrientation(LinearLayout.HORIZONTAL);
        restRow.setGravity(Gravity.CENTER_VERTICAL);
        restRow.setPadding(0, 0, 0, dp(8));

        TextView tvRestLabel = new TextView(this);
        tvRestLabel.setText(R.string.label_exercise_rest_seconds);
        tvRestLabel.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        tvRestLabel.setTextSize(12f);
        tvRestLabel.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        String cleanRestDigits = initialRest == null ? "90" : initialRest.replaceAll("[^0-9]", "");
        if (cleanRestDigits.isEmpty()) {
            cleanRestDigits = "90";
        } else if (cleanRestDigits.length() > 3) {
            cleanRestDigits = cleanRestDigits.substring(0, 3);
        }

        final EditText etExerciseRest = new EditText(this);
        etExerciseRest.setTag("exercise_rest_et");
        etExerciseRest.setText(cleanRestDigits);
        etExerciseRest.setHint("90");
        etExerciseRest.setSingleLine(true);
        etExerciseRest.setInputType(InputType.TYPE_CLASS_NUMBER);
        etExerciseRest.setKeyListener(DigitsKeyListener.getInstance("0123456789"));
        etExerciseRest.setFilters(new InputFilter[]{new InputFilter.LengthFilter(3)});
        etExerciseRest.setGravity(Gravity.CENTER);
        etExerciseRest.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        etExerciseRest.setHintTextColor(ContextCompat.getColor(this, R.color.text_muted));
        etExerciseRest.setTextSize(13f);
        etExerciseRest.setBackground(ContextCompat.getDrawable(this, R.drawable.bg_input_rounded));
        etExerciseRest.setLayoutParams(new LinearLayout.LayoutParams(dp(72), dp(40)));
        etExerciseRest.setOnClickListener(v -> UiHelper.vibrateClick(this));

        restRow.addView(tvRestLabel);
        restRow.addView(etExerciseRest);
        card.addView(restRow);

        previousSetsByExercise.put(activeExerciseName[0], previousSets);

        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setPadding(dp(2), 0, dp(2), dp(4));

        final TextView tvUnitHeader = makeHeaderText(currentUnit.toLowerCase(Locale.US), 1.05f);
        headerRow.addView(makeHeaderText(getString(R.string.col_set), 0.65f));
        headerRow.addView(makeHeaderText(getString(R.string.col_previous_short), 1.0f));
        headerRow.addView(tvUnitHeader);
        headerRow.addView(makeHeaderText(getString(R.string.col_reps), 0.9f));
        headerRow.addView(makeHeaderText("✓", 0.7f));
        card.addView(headerRow);

        unitRefreshListeners.add((oldUnit, newUnit) -> tvUnitHeader.setText(newUnit.toLowerCase(Locale.US)));

        LinearLayout setsContainer = new LinearLayout(this);
        setsContainer.setOrientation(LinearLayout.VERTICAL);
        UiHelper.enableSmoothLayoutTransitions(setsContainer);
        card.addView(setsContainer);

        int initialRows = Math.max(3, Math.max(previousSets.size(), restoredSets.size()));
        for (int i = 0; i < initialRows; i++) {
            SetLogEntity restored = i < restoredSets.size() ? restoredSets.get(i) : null;
            addSetInputRow(activeExerciseName, setsContainer, etExerciseRest, restored);
        }

        LinearLayout actionsRow = new LinearLayout(this);
        actionsRow.setOrientation(LinearLayout.HORIZONTAL);
        actionsRow.setPadding(0, dp(6), 0, 0);

        MaterialButton btnAddSet = new MaterialButton(this);
        btnAddSet.setAllCaps(false);
        btnAddSet.setText(R.string.btn_add_set);
        btnAddSet.setTextSize(13f);
        btnAddSet.setCornerRadius(dp(12));
        btnAddSet.setBackgroundTintList(ContextCompat.getColorStateList(this, R.color.btn_secondary_bg));
        btnAddSet.setTextColor(ContextCompat.getColor(this, R.color.btn_secondary_text));
        btnAddSet.setStrokeColorResource(R.color.btn_secondary_stroke);
        btnAddSet.setStrokeWidth(dp(1));
        LinearLayout.LayoutParams addParams = new LinearLayout.LayoutParams(0, dp(38), 1f);
        addParams.setMargins(0, 0, dp(6), 0);
        btnAddSet.setLayoutParams(addParams);
        btnAddSet.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            addSetInputRow(activeExerciseName, setsContainer, etExerciseRest, null);
        });

        MaterialButton btnRemoveSet = new MaterialButton(this);
        btnRemoveSet.setAllCaps(false);
        btnRemoveSet.setText(R.string.btn_remove_short);
        btnRemoveSet.setTextSize(13f);
        btnRemoveSet.setCornerRadius(dp(12));
        btnRemoveSet.setBackgroundTintList(ContextCompat.getColorStateList(this, R.color.btn_secondary_bg));
        btnRemoveSet.setTextColor(ContextCompat.getColor(this, R.color.negative_drop));
        btnRemoveSet.setStrokeColorResource(R.color.btn_secondary_stroke);
        btnRemoveSet.setStrokeWidth(dp(1));
        btnRemoveSet.setLayoutParams(new LinearLayout.LayoutParams(dp(106), dp(38)));
        btnRemoveSet.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            int count = setsContainer.getChildCount();
            if (count > 1) {
                LinearLayout lastRow = (LinearLayout) setsContainer.getChildAt(count - 1);
                Object tag = lastRow.getTag();
                if (tag instanceof Long && (Long) tag > 0) {
                    viewModel.deleteSet((Long) tag);
                }
                setsContainer.removeViewAt(count - 1);
                renumberSets(setsContainer);
            }
        });

        UiHelper.attachPressAnimation(btnAddSet, btnRemoveSet);
        actionsRow.addView(btnAddSet);
        actionsRow.addView(btnRemoveSet);
        card.addView(actionsRow);

        layoutExercisesContainer.addView(card);
    }

    private TextView makeHeaderText(String text, float weight) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setGravity(Gravity.CENTER);
        tv.setTextColor(ContextCompat.getColor(this, R.color.text_muted));
        tv.setTextSize(10f);
        tv.setTypeface(tv.getTypeface(), Typeface.BOLD);
        tv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight));
        return tv;
    }

    private void addSetInputRow(String[] exerciseName, LinearLayout setsContainer,
                                final EditText etExerciseRest,
                                @Nullable SetLogEntity restoredSet) {
        int initialSetNumber = setsContainer.getChildCount() + 1;

        List<SetLog> prevList = previousSetsByExercise.get(exerciseName[0]);
        final SetLog prevSet = (prevList != null && initialSetNumber - 1 < prevList.size())
                ? prevList.get(initialSetNumber - 1)
                : null;

        final LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(2), dp(4), dp(2), dp(4));
        row.setTag(restoredSet != null ? restoredSet.id : -1L);

        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowParams.setMargins(0, 0, 0, dp(4));
        row.setLayoutParams(rowParams);
        row.setBackground(ContextCompat.getDrawable(this, R.drawable.bg_card_rounded));

        final TextView tvSetNum = new TextView(this);
        tvSetNum.setTag("set_number_tv");
        tvSetNum.setText(String.valueOf(initialSetNumber));
        tvSetNum.setGravity(Gravity.CENTER);
        tvSetNum.setTextColor(ContextCompat.getColor(this, R.color.text_white));
        tvSetNum.setTextSize(13f);
        tvSetNum.setTypeface(tvSetNum.getTypeface(), Typeface.BOLD);
        tvSetNum.setLayoutParams(new LinearLayout.LayoutParams(0, dp(36), 0.65f));

        enableSetDrag(tvSetNum, row, setsContainer);

        final TextView tvPrev = new TextView(this);
        tvPrev.setGravity(Gravity.CENTER);
        tvPrev.setTextSize(10.5f);
        if (prevSet != null) {
            double prevW = UnitConverter.fromStorageKg(prevSet.weightKg, currentUnit);
            tvPrev.setText(String.format(Locale.US, "%.1f×%d", prevW, prevSet.reps));
            tvPrev.setTextColor(ContextCompat.getColor(this, R.color.pastel_gray));
        } else {
            tvPrev.setText("-");
            tvPrev.setTextColor(ContextCompat.getColor(this, R.color.text_muted));
        }
        tvPrev.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        final EditText etWeight = createDarkInput(
                prevSet != null
                        ? String.format(Locale.US, "%.1f", UnitConverter.fromStorageKg(prevSet.weightKg, currentUnit))
                        : "0",
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL,
                1.05f
        );
        etWeight.setContentDescription(getString(R.string.cd_weight_plate_hint));
        etWeight.setOnLongClickListener(v -> {
            double targetWeight = 0.0;
            try {
                targetWeight = Double.parseDouble(etWeight.getText().toString().trim());
            } catch (NumberFormatException ignored) {
            }
            WorkoutDialogsHelper.showPlateCalculatorDialog(this, currentUnit, targetWeight);
            return true;
        });

        unitRefreshListeners.add((oldUnit, newUnit) -> {
            if (prevSet != null) {
                double prevW = UnitConverter.fromStorageKg(prevSet.weightKg, newUnit);
                tvPrev.setText(String.format(Locale.US, "%.1f×%d", prevW, prevSet.reps));
            }
            String typed = etWeight.getText().toString().trim();
            if (!typed.isEmpty()) {
                try {
                    double val = Double.parseDouble(typed);
                    double kg = UnitConverter.toStorageKg(val, oldUnit);
                    double converted = UnitConverter.fromStorageKg(kg, newUnit);
                    etWeight.setText(String.format(Locale.US, "%.1f", converted));
                } catch (NumberFormatException ignored) {
                }
            }
        });

        final EditText etReps = createDarkInput(
                prevSet != null ? String.valueOf(prevSet.reps) : "0",
                InputType.TYPE_CLASS_NUMBER,
                0.9f
        );

        final FrameLayout checkTapContainer = new FrameLayout(this);
        LinearLayout.LayoutParams checkParams = new LinearLayout.LayoutParams(0, dp(36), 0.7f);
        checkParams.setMargins(dp(3), 0, 0, 0);
        checkTapContainer.setLayoutParams(checkParams);
        checkTapContainer.setClickable(true);
        checkTapContainer.setFocusable(true);
        checkTapContainer.setContentDescription(getString(R.string.cd_complete_set));

        final View checkBoxView = new View(this);
        checkBoxView.setBackground(ContextCompat.getDrawable(this, R.drawable.bg_checkbox_selector));
        FrameLayout.LayoutParams checkIconParams = new FrameLayout.LayoutParams(dp(26), dp(26));
        checkIconParams.gravity = Gravity.CENTER;
        checkBoxView.setLayoutParams(checkIconParams);
        checkTapContainer.addView(checkBoxView);

        final boolean[] isCompleted = {false};
        final SetType[] selectedSetType = {restoredSet != null
                ? SetType.fromValue(restoredSet.setType) : SetType.NORMAL};
        final String[] setNotes = {restoredSet != null && restoredSet.notes != null
                ? restoredSet.notes : ""};
        final PrCalculator.PersonalRecords[] rowPersonalRecords = {
                PrCalculator.PersonalRecords.NONE
        };

        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        statusRow.setPadding(dp(4), dp(2), dp(4), 0);

        TextView tvSetType = new TextView(this);
        tvSetType.setText(selectedSetType[0].getLabelRes());
        tvSetType.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        tvSetType.setTextSize(12f);
        tvSetType.setGravity(Gravity.CENTER_VERTICAL);
        tvSetType.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        ));

        TextView tvPrBadge = new TextView(this);
        tvPrBadge.setText(R.string.pr_badge);
        tvPrBadge.setTextColor(ContextCompat.getColor(this, R.color.accent_pro));
        tvPrBadge.setTextSize(12f);
        tvPrBadge.setTypeface(tvPrBadge.getTypeface(), Typeface.BOLD);
        tvPrBadge.setVisibility(View.GONE);

        tvSetType.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            WorkoutDialogsHelper.showSetTypePickerDialog(this, selectedSetType[0], pickedType -> {
                selectedSetType[0] = pickedType;
                tvSetType.setText(selectedSetType[0].getLabelRes());
                tvPrBadge.setVisibility(rowPersonalRecords[0].hasAny()
                        && selectedSetType[0] != SetType.WARMUP ? View.VISIBLE : View.GONE);
                Object tag = row.getTag();
                if (isCompleted[0] && tag instanceof Long && (Long) tag > 0) {
                    viewModel.updateSetType((Long) tag, selectedSetType[0].name());
                }
            });
        });

        // Si venimos de una restauración de Room, precarga la serie completada exactamente igual
        if (restoredSet != null && restoredSet.isCompleted) {
            isCompleted[0] = true;
            etWeight.setText(String.format(Locale.US, "%.1f",
                    UnitConverter.fromStorageKg(restoredSet.weightKg, currentUnit)));
            etReps.setText(String.valueOf(restoredSet.reps));
            etWeight.setEnabled(false);
            etReps.setEnabled(false);
            applyCompletedRowStyle(row);
            checkBoxView.setSelected(true);
        }

        checkTapContainer.setOnClickListener(v -> {
            if (!isCompleted[0]) {
                String wStr = etWeight.getText().toString().trim();
                String rStr = etReps.getText().toString().trim();
                if (wStr.isEmpty() || rStr.isEmpty()) {
                    UiHelper.vibrateClick(this);
                    UiHelper.showToast(this, getString(R.string.toast_enter_weight_reps));
                    return;
                }
                double inputWeight;
                int reps;
                try {
                    inputWeight = Double.parseDouble(wStr);
                    reps = Integer.parseInt(rStr);
                } catch (NumberFormatException e) {
                    UiHelper.vibrateClick(this);
                    UiHelper.showToast(this, getString(R.string.toast_invalid_number));
                    return;
                }
                if (inputWeight <= 0 || reps <= 0) {
                    UiHelper.vibrateClick(this);
                    UiHelper.showToast(this, getString(R.string.toast_must_be_positive));
                    return;
                }

                HapticFeedbackHelper.setCompleted(this);
                int currentSetNum = Integer.parseInt(tvSetNum.getText().toString());
                double weightKg = UnitConverter.toStorageKg(inputWeight, currentUnit);
                viewModel.logSet(sessionId, exerciseName[0], currentSetNum, weightKg, reps,
                        selectedSetType[0].name(), result -> {
                            if (isCompleted[0]) {
                                row.setTag(result.id);
                                rowPersonalRecords[0] = result.personalRecords;
                                if (result.id > 0 && result.personalRecords.hasAny()
                                        && selectedSetType[0] != SetType.WARMUP) {
                                    tvPrBadge.setVisibility(View.VISIBLE);
                                    showPrBanner(result.personalRecords);
                                }
                            } else if (result.id > 0) {
                                viewModel.deleteSet(result.id);
                            }
                        });

                isCompleted[0] = true;
                etWeight.setEnabled(false);
                etReps.setEnabled(false);
                applyCompletedRowStyle(row);
                checkBoxView.setSelected(true);
                checkBoxView.animate()
                        .scaleX(1.18f)
                        .scaleY(1.18f)
                        .setDuration(90L)
                        .withEndAction(() -> checkBoxView.animate()
                                .scaleX(1.0f)
                                .scaleY(1.0f)
                                .setDuration(140L)
                                .setInterpolator(new OvershootInterpolator(1.4f))
                                .start())
                        .start();

                timerController.startRestForExercise(etExerciseRest.getText().toString(), exerciseName[0]);
            } else {
                UiHelper.vibrateClick(this);
                Object tag = row.getTag();
                if (tag instanceof Long && (Long) tag > 0) {
                    viewModel.deleteSet((Long) tag);
                }
                row.setTag(-1L);
                isCompleted[0] = false;
                etWeight.setEnabled(true);
                etReps.setEnabled(true);
                row.setBackground(ContextCompat.getDrawable(this, R.drawable.bg_card_rounded));
                checkBoxView.setSelected(false);
                checkBoxView.animate()
                        .scaleX(0.9f)
                        .scaleY(0.9f)
                        .setDuration(80L)
                        .withEndAction(() -> checkBoxView.animate()
                                .scaleX(1.0f)
                                .scaleY(1.0f)
                                .setDuration(120L)
                                .start())
                        .start();
            }
        });

        row.setOnClickListener(v -> {
            Object tag = row.getTag();
            if (isCompleted[0] && tag instanceof Long && (Long) tag > 0) {
                long setId = (Long) tag;
                int setNum = Integer.parseInt(tvSetNum.getText().toString());
                UiHelper.vibrateClick(this);
                WorkoutDialogsHelper.showEditOrDeleteCompletedSetDialog(
                        this, currentUnit, exerciseName[0], setNum,
                        etWeight.getText().toString(), etReps.getText().toString(), setNotes[0],
                        new WorkoutDialogsHelper.CompletedSetEditCallback() {
                            @Override
                            public void onSave(double newWeightDisplay, int newReps, String newNotes) {
                                double kg = UnitConverter.toStorageKg(newWeightDisplay, currentUnit);
                                setNotes[0] = newNotes;
                                viewModel.updateSetWithNotes(setId, kg, newReps, setNum, newNotes);
                                etWeight.setText(String.format(Locale.US, "%.1f", newWeightDisplay));
                                etReps.setText(String.valueOf(newReps));
                                Toast.makeText(WorkoutActivity.this,
                                        getString(R.string.toast_set_updated), Toast.LENGTH_SHORT).show();
                            }

                            @Override
                            public void onDelete() {
                                viewModel.deleteSet(setId);
                                etWeight.setText("0");
                                etReps.setText("0");
                                Toast.makeText(WorkoutActivity.this,
                                        getString(R.string.toast_set_deleted), Toast.LENGTH_SHORT).show();
                            }
                        }
                );
            }
        });

        LinearLayout inputRow = new LinearLayout(this);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        inputRow.addView(tvSetNum);
        inputRow.addView(tvPrev);
        inputRow.addView(etWeight);
        inputRow.addView(etReps);
        inputRow.addView(checkTapContainer);
        statusRow.addView(tvSetType);
        statusRow.addView(tvPrBadge);
        row.addView(inputRow);
        row.addView(statusRow);
        setsContainer.addView(row);
    }

    private void applyCompletedRowStyle(LinearLayout row) {
        GradientDrawable completedBackground = new GradientDrawable();
        completedBackground.setColor(ContextCompat.getColor(this, R.color.completed_set_bg));
        completedBackground.setCornerRadius(dp(12));
        completedBackground.setStroke(dp(1), ContextCompat.getColor(this, R.color.completed_set_border));
        row.setBackground(completedBackground);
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

    private EditText createDarkInput(String hint, int inputType, float weight) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setInputType(inputType);
        et.setSingleLine(true);
        et.setGravity(Gravity.CENTER);
        et.setTextColor(ContextCompat.getColor(this, R.color.text_white));
        et.setHintTextColor(ContextCompat.getColor(this, R.color.text_muted));
        et.setTextSize(12.5f);
        et.setBackground(ContextCompat.getDrawable(this, R.drawable.bg_input_rounded));
        et.setPadding(dp(2), dp(4), dp(2), dp(4));

        et.setOnClickListener(v -> UiHelper.vibrateClick(this));
        et.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) UiHelper.vibrateClick(this);
        });

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(36), weight);
        params.setMargins(dp(2), 0, dp(2), 0);
        et.setLayoutParams(params);
        return et;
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

    private List<String> getCurrentExerciseNames() {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < layoutExercisesContainer.getChildCount(); i++) {
            View child = layoutExercisesContainer.getChildAt(i);
            Object tag = child.getTag();
            if (tag instanceof String[]) {
                String name = ((String[]) tag)[0];
                if (name != null && !name.trim().isEmpty()) {
                    names.add(name.trim());
                }
            }
        }
        return names;
    }

    private List<String> getCurrentExerciseRests() {
        List<String> rests = new ArrayList<>();
        for (int i = 0; i < layoutExercisesContainer.getChildCount(); i++) {
            View child = layoutExercisesContainer.getChildAt(i);
            EditText etRest = child.findViewWithTag("exercise_rest_et");
            rests.add(etRest != null ? etRest.getText().toString().trim() : "90");
        }
        return rests;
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
