package com.gymcore.app;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.media.RingtoneManager;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.contract.ActivityResultContracts;
import androidx.activity.result.ActivityResultLauncher;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.button.MaterialButton;
import com.gymcore.app.data.local.SetLogEntity;
import com.gymcore.app.data.local.SetType;
import com.gymcore.app.models.SetLog;
import com.gymcore.app.service.RestTimerService;
import com.gymcore.app.util.PlateCalculator;
import com.gymcore.app.util.PrCalculator;
import com.gymcore.app.utils.UiHelper;
import com.gymcore.app.utils.UnitConverter;
import com.gymcore.app.utils.HapticFeedbackHelper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class WorkoutActivity extends AppCompatActivity {

    private static final long MIN_REST_MILLIS = 5_000L;
    private static final long MAX_REST_MILLIS = 600_000L;

    private WorkoutViewModel viewModel;
    private long sessionId;
    private boolean isSessionReady;
    private boolean finishPending;
    private boolean isFinishingSession;
    private String currentUnit;
    private long routineId = -1L;
    private String pendingSessionName;
    private TextView tvSessionTitle;
    private ActivityResultLauncher<Intent> ringTonePicker;

    private TextView tvChronometer;
    private TextView tvPrBanner;
    private LinearLayout layoutExercisesContainer;
    private Button btnWorkoutUnit;

    // Temporizador de descanso (se oculta mientras escribes)
    private LinearLayout layoutRestTimerBar;
    private TextView tvRestTimer;
    private Button btnRestToggle;
    private long defaultRestMillis = 90_000L;
    private long restRemainingMillis = 90_000L;
    private boolean isRestRunning = false;
    private String currentRestExerciseName = "Descanso";
    private boolean isKeyboardVisible = false;
    private RestTimerService restTimerService;
    private boolean isRestTimerBound;

    private final RestTimerService.Listener restTimerListener = this::onRestTimerStateChanged;
    private final ServiceConnection restTimerConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            RestTimerService.LocalBinder localBinder = (RestTimerService.LocalBinder) binder;
            restTimerService = localBinder.getService();
            restTimerService.setListener(restTimerListener);
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            restTimerService = null;
        }
    };

    private final Handler timerHandler = new Handler(Looper.getMainLooper());
    private long elapsedSeconds = 0;

    private final List<SetLog> completedSetsToday = new ArrayList<>();
    private final Map<String, List<SetLog>> previousSetsByExercise = new HashMap<>();
    private final List<UnitRefreshListener> unitRefreshListeners = new ArrayList<>();

    private View draggedExerciseView;
    private View draggedSetView;
    private LinearLayout draggedSetParent;

    private interface UnitRefreshListener {
        void onUnitChanged(String oldUnit, String newUnit);
    }

    private final Runnable timerRunnable = new Runnable() {
        @Override
        public void run() {
            elapsedSeconds++;
            tvChronometer.setText(UnitConverter.formatDuration(elapsedSeconds));
            timerHandler.postDelayed(this, 1000);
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
                            ? "Temporizador en silencio" : "Tono guardado", Toast.LENGTH_SHORT).show();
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
        tvChronometer = findViewById(R.id.tvChronometer);
        layoutExercisesContainer = findViewById(R.id.layoutExercisesContainer);
        layoutRestTimerBar = findViewById(R.id.layoutRestTimerBar);
        tvPrBanner = findViewById(R.id.tvPrBanner);
        tvRestTimer = findViewById(R.id.tvRestTimer);
        btnRestToggle = findViewById(R.id.btnRestToggle);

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

        setupKeyboardAutoHideTimer(rootView);
        setupRestTimerControls(
                btnRestMinus30, btnRestMinus, btnRestMinus5,
                btnRestPlus5, btnRestPlus, btnRestPlus30
        );

        btnWorkoutUnit.setText(currentUnit);
        tvSessionTitle.setCompoundDrawablesWithIntrinsicBounds(0, 0, R.drawable.ic_edit, 0);
        tvSessionTitle.setCompoundDrawablePadding(dp(6));
        tvSessionTitle.setContentDescription("Editar nombre de rutina");
        tvSessionTitle.setOnClickListener(v -> showEditWorkoutNameDialog());
        btnTimerSound.setOnClickListener(v -> showTimerSoundOptions());
        btnPlateCalculator.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            showPlateCalculatorDialog(0.0);
        });
        btnWorkoutUnit.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            String oldUnit = currentUnit;
            currentUnit = UnitConverter.UNIT_KG.equals(currentUnit)
                    ? UnitConverter.UNIT_LB
                    : UnitConverter.UNIT_KG;
            UnitConverter.setPreferredUnit(this, currentUnit);
            btnWorkoutUnit.setText(currentUnit);

            for (UnitRefreshListener listener : unitRefreshListeners) {
                listener.onUnitChanged(oldUnit, currentUnit);
            }
            Toast.makeText(this, "Unidad cambiada a " + currentUnit, Toast.LENGTH_SHORT).show();
        });

        String sessionName = getIntent().getStringExtra("session_name");
        if (sessionName == null || sessionName.trim().isEmpty()) {
            sessionName = "Sesión";
        }
        routineId = getIntent().getLongExtra("routine_id", -1L);
        ArrayList<String> exercises = getIntent().getStringArrayListExtra("exercises");
        if (exercises == null) {
            exercises = new ArrayList<>();
        }

        tvSessionTitle.setText(sessionName);
        ArrayList<String> initialExercises = exercises;
        String initialSessionName = sessionName;
        viewModel.startWorkoutSession(routineId > 0 ? routineId : null, initialSessionName, id -> {
            if (isFinishing()) {
                return;
            }
            sessionId = id;
            isSessionReady = true;
            if (pendingSessionName != null && routineId <= 0) {
                viewModel.updateWorkoutSessionName(sessionId, pendingSessionName);
            }
            viewModel.observeSessionSets(sessionId).observe(this, entities -> {
                completedSetsToday.clear();
                for (SetLogEntity entity : entities) {
                    completedSetsToday.add(new SetLog(
                            entity.id, entity.sessionId, entity.exerciseName, entity.setNumber,
                            entity.weightKg, entity.reps, entity.isCompleted
                    ));
                }
            });
            for (String exercise : initialExercises) {
                loadExerciseBlock(exercise, "90s");
            }
            if (finishPending) {
                saveAndCloseSession();
            }
        });

        timerHandler.postDelayed(timerRunnable, 1000);

        btnBack.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            showExitConfirmation();
        });

        btnAddExercise.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            showAddExerciseDialog();
        });

        btnFinishWorkout.setOnClickListener(v -> {
            UiHelper.vibrateSuccess(this);
            finishAndSaveSession();
        });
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

    private void showExitConfirmation() {
        new AlertDialog.Builder(this)
                .setTitle("¿Salir de la sesión?")
                .setMessage("Puedes guardar y terminar tu avance actual o seguir entrenando.")
                .setPositiveButton("Guardar y salir", (d, w) -> {
                    UiHelper.vibrateSuccess(this);
                    finishAndSaveSession();
                })
                .setNeutralButton("Seguir", (d, w) -> UiHelper.vibrateClick(this))
                .setNegativeButton("Descartar", (d, w) -> {
                    UiHelper.vibrateClick(this);
                    sendRestTimerCommand(RestTimerService.ACTION_STOP, 0L, null);
                    finish();
                })
                .show();
    }

    // ================= TEMPORIZADOR DE DESCANSO =================

    private long parseRestToMillis(String raw) {
        if (raw == null) return defaultRestMillis;
        String clean = raw.trim().toLowerCase(Locale.US).replace(" ", "");
        if (clean.isEmpty()) return defaultRestMillis;

        try {
            long totalSeconds;
            if (clean.contains(":")) {
                String[] parts = clean.split(":");
                long mins = parts.length > 0 && !parts[0].isEmpty() ? Long.parseLong(parts[0]) : 0;
                long secs = parts.length > 1 && !parts[1].isEmpty() ? Long.parseLong(parts[1]) : 0;
                totalSeconds = (mins * 60L) + secs;
            } else if (clean.endsWith("min")) {
                double mins = Double.parseDouble(clean.replace("min", ""));
                totalSeconds = Math.round(mins * 60.0);
            } else if (clean.endsWith("m")) {
                double mins = Double.parseDouble(clean.replace("m", ""));
                totalSeconds = Math.round(mins * 60.0);
            } else if (clean.endsWith("sec")) {
                totalSeconds = Math.round(Double.parseDouble(clean.replace("sec", "")));
            } else if (clean.endsWith("s")) {
                totalSeconds = Math.round(Double.parseDouble(clean.replace("s", "")));
            } else {
                totalSeconds = Math.round(Double.parseDouble(clean));
            }

            if (totalSeconds <= 0) return defaultRestMillis;
            return Math.min(MAX_REST_MILLIS, Math.max(MIN_REST_MILLIS, totalSeconds * 1000L));
        } catch (NumberFormatException e) {
            return defaultRestMillis;
        }
    }

    private void setupRestTimerControls(Button btnMinus30, Button btnMinus15, Button btnMinus5,
                                        Button btnPlus5, Button btnPlus15, Button btnPlus30) {
        updateRestDisplay(restRemainingMillis);

        btnMinus30.setOnClickListener(v -> {
            HapticFeedbackHelper.timerAdjusted(this);
            adjustRestTimer(-30_000L);
        });

        btnMinus15.setOnClickListener(v -> {
            HapticFeedbackHelper.timerAdjusted(this);
            adjustRestTimer(-15_000L);
        });

        btnMinus5.setOnClickListener(v -> {
            HapticFeedbackHelper.timerAdjusted(this);
            adjustRestTimer(-5_000L);
        });

        btnPlus5.setOnClickListener(v -> {
            HapticFeedbackHelper.timerAdjusted(this);
            adjustRestTimer(5_000L);
        });

        btnPlus15.setOnClickListener(v -> {
            HapticFeedbackHelper.timerAdjusted(this);
            adjustRestTimer(15_000L);
        });

        btnPlus30.setOnClickListener(v -> {
            HapticFeedbackHelper.timerAdjusted(this);
            adjustRestTimer(30_000L);
        });

        btnRestToggle.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            if (isRestRunning) {
                pauseRestTimer();
            } else {
                long toStart = restRemainingMillis <= 1000L ? defaultRestMillis : restRemainingMillis;
                if (restTimerService != null && restTimerService.getState().paused) {
                    sendRestTimerCommand(RestTimerService.ACTION_RESUME, 0L, null);
                } else {
                    startRestTimer(toStart, currentRestExerciseName);
                }
            }
        });
    }

    private android.content.SharedPreferences getTimerPreferences() {
        return getSharedPreferences("rest_timer_preferences", MODE_PRIVATE);
    }

    private void showTimerSoundOptions() {
        new AlertDialog.Builder(this)
                .setTitle("Sonido del temporizador")
                .setItems(new String[]{"Elegir sonido", "Alarma predeterminada",
                                "Silencio + vibración", "Silencio"},
                        (dialog, selected) -> {
                            android.content.SharedPreferences.Editor preferences =
                                    getTimerPreferences().edit();
                            if (selected == 0) {
                                Intent picker = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                                        .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE,
                                                RingtoneManager.TYPE_ALL)
                                        .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE,
                                                "Selecciona un sonido")
                                        .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                                        .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
                                        .putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI,
                                                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM));
                                String savedTone = getTimerPreferences().getString("tone_uri", null);
                                if (savedTone != null) {
                                    picker.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                                            Uri.parse(savedTone));
                                }
                                ringTonePicker.launch(picker);
                            } else if (selected == 1) {
                                preferences.remove("tone_uri").putBoolean("silent", false)
                                        .putBoolean("vibrate", false).apply();
                                Toast.makeText(this, "Alarma predeterminada seleccionada",
                                        Toast.LENGTH_SHORT).show();
                            } else {
                                preferences.putBoolean("silent", true)
                                        .putBoolean("vibrate", selected == 2).apply();
                                Toast.makeText(this, selected == 2
                                        ? "Silencio con vibración" : "Temporizador en silencio",
                                        Toast.LENGTH_SHORT).show();
                            }
                        })
                .setNegativeButton("Cerrar", null)
                .show();
    }

    private void showEditWorkoutNameDialog() {
        showEditNameDialog(routineId > 0 ? "Editar nombre de rutina" : "Editar sesión",
                tvSessionTitle.getText().toString(),
                updatedName -> {
                    tvSessionTitle.setText(updatedName);
                    tvSessionTitle.setContentDescription("Editar nombre de rutina " + updatedName);
                    if (routineId > 0) {
                        viewModel.updateRoutineName(routineId, updatedName);
                    } else if (sessionId > 0) {
                        viewModel.updateWorkoutSessionName(sessionId, updatedName);
                    } else {
                        pendingSessionName = updatedName;
                    }
                });
    }

    private void showEditExerciseNameDialog(String[] exerciseName, TextView titleView) {
        String oldName = exerciseName[0];
        showEditNameDialog("Editar ejercicio", oldName, updatedName -> {
            if (updatedName.equals(oldName)) {
                return;
            }
            exerciseName[0] = updatedName;
            titleView.setText(updatedName);
            titleView.setContentDescription("Editar nombre del ejercicio " + updatedName);
            List<SetLog> previous = previousSetsByExercise.remove(oldName);
            if (previous != null) {
                previousSetsByExercise.put(updatedName, previous);
            }
            if (routineId > 0) {
                viewModel.renameRoutineExercise(routineId, oldName, updatedName);
            } else if (sessionId > 0) {
                viewModel.renameSessionExercise(sessionId, oldName, updatedName);
            }
        });
    }

    private void showEditNameDialog(String title, String currentName,
                                    java.util.function.Consumer<String> onSave) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(currentName);
        input.setSelection(input.length());
        input.setBackground(ContextCompat.getDrawable(this, R.drawable.bg_input_rounded));
        input.setPadding(dp(14), dp(10), dp(14), dp(10));
        LinearLayout container = new LinearLayout(this);
        container.setPadding(dp(24), dp(8), dp(24), dp(4));
        container.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(container)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Guardar", null)
                .create();
        dialog.setOnShowListener(ignored -> {
            input.requestFocus();
            input.postDelayed(() -> {
                if (!isFinishing() && dialog.isShowing()) {
                    ((android.view.inputmethod.InputMethodManager) getSystemService(
                            INPUT_METHOD_SERVICE)).showSoftInput(input,
                            android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
                }
            }, 150);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String updatedName = input.getText().toString().trim();
                if (updatedName.isEmpty()) {
                    input.setError("Escribe un nombre");
                    return;
                }
                onSave.accept(updatedName);
                dialog.dismiss();
            });
        });
        dialog.show();
    }

    private void adjustRestTimer(long deltaMillis) {
        long updated = Math.min(MAX_REST_MILLIS, Math.max(MIN_REST_MILLIS, restRemainingMillis + deltaMillis));
        if (restTimerService != null
                && (isRestRunning || restTimerService.getState().paused)) {
            sendRestTimerCommand(RestTimerService.ACTION_ADJUST, deltaMillis, null);
        } else {
            restRemainingMillis = updated;
            updateRestDisplay(restRemainingMillis);
        }
    }

    private void startRestTimer(long durationMillis, String exerciseName) {
        restRemainingMillis = Math.min(MAX_REST_MILLIS, Math.max(MIN_REST_MILLIS, durationMillis));
        currentRestExerciseName = exerciseName == null || exerciseName.trim().isEmpty()
                ? "Descanso" : exerciseName;
        sendRestTimerCommand(RestTimerService.ACTION_START, restRemainingMillis, currentRestExerciseName);
    }

    private void pauseRestTimer() {
        sendRestTimerCommand(RestTimerService.ACTION_PAUSE, 0L, null);
    }

    private void updateRestDisplay(long millis) {
        long totalSec = (millis + 999) / 1000;
        long mins = totalSec / 60;
        long secs = totalSec % 60;
        tvRestTimer.setText(String.format(Locale.US, "%02d:%02d", mins, secs));
    }

    private void sendRestTimerCommand(String action, long value, String exerciseName) {
        Intent intent = new Intent(this, RestTimerService.class).setAction(action);
        if (RestTimerService.ACTION_START.equals(action)) {
            intent.putExtra(RestTimerService.EXTRA_DURATION_MILLIS, value);
            intent.putExtra(RestTimerService.EXTRA_EXERCISE_NAME, exerciseName);
            ContextCompat.startForegroundService(this, intent);
        } else {
            if (RestTimerService.ACTION_ADJUST.equals(action)) {
                intent.putExtra(RestTimerService.EXTRA_ADJUSTMENT_MILLIS, value);
            }
            startService(intent);
        }
    }

    private void onRestTimerStateChanged(RestTimerService.TimerState state) {
        if (!state.active && !state.paused && state.remainingMillis == 0L && state.totalMillis == 0L) {
            return;
        }
        boolean wasRunning = isRestRunning;
        restRemainingMillis = state.remainingMillis;
        isRestRunning = state.active;
        currentRestExerciseName = state.exerciseName;
        updateRestDisplay(restRemainingMillis);
        if (isRestRunning) {
            btnRestToggle.setText("Pausar");
            tvRestTimer.setTextColor(ContextCompat.getColor(this, R.color.pastel_blue));
        } else if (state.paused) {
            btnRestToggle.setText("Seguir");
            tvRestTimer.setTextColor(ContextCompat.getColor(this, R.color.pastel_gray));
        } else {
            btnRestToggle.setText("Iniciar");
            tvRestTimer.setTextColor(ContextCompat.getColor(this,
                    restRemainingMillis == 0L ? R.color.positive_gain : R.color.pastel_gray));
        }
        if (wasRunning && restRemainingMillis == 0L) {
            Toast.makeText(this, "¡Descanso terminado! Siguiente serie", Toast.LENGTH_SHORT).show();
        }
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

    private void showAddExerciseDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Nuevo ejercicio");

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(20), dp(10), dp(20), dp(6));

        final EditText etExercise = new EditText(this);
        etExercise.setHint("Ejemplo. Press inclinado con mancuerna");
        etExercise.setTextColor(Color.WHITE);
        etExercise.setHintTextColor(ContextCompat.getColor(this, R.color.text_muted));
        etExercise.setOnClickListener(v -> UiHelper.vibrateClick(this));

        final EditText etRest = new EditText(this);
        etRest.setHint("Descanso del ejercicio (Ejemplo: 90s, 2m, 1:30)");
        etRest.setText("90s");
        etRest.setTextColor(Color.WHITE);
        etRest.setHintTextColor(ContextCompat.getColor(this, R.color.text_muted));
        etRest.setOnClickListener(v -> UiHelper.vibrateClick(this));

        container.addView(etExercise);
        container.addView(etRest);
        builder.setView(container);

        builder.setPositiveButton("Agregar", (dialog, which) -> {
            UiHelper.vibrateSuccess(this);
            String name = etExercise.getText().toString().trim();
            String restVal = etRest.getText().toString().trim();
            if (restVal.isEmpty()) restVal = "90s";
            if (!name.isEmpty()) {
                loadExerciseBlock(name, restVal);
            }
        });
        builder.setNegativeButton("Cancelar", (d, w) -> UiHelper.vibrateClick(this));
        builder.show();
    }

    private void loadExerciseBlock(String exerciseName, String initialRest) {
        viewModel.observePreviousSessionSets(exerciseName, sessionId).observe(this,
                previousSets -> addExerciseBlock(exerciseName, initialRest, previousSets));
    }

    private void addExerciseBlock(String exerciseName, String initialRest, List<SetLog> previousSets) {
        final String[] activeExerciseName = {exerciseName};
        final LinearLayout card = new LinearLayout(this);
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
        tvDragHandle.setTextColor(ContextCompat.getColor(this, R.color.text_muted));
        tvDragHandle.setPadding(dp(4), 0, dp(6), 0);

        TextView tvExName = new TextView(this);
        tvExName.setText(activeExerciseName[0]);
        tvExName.setTextColor(ContextCompat.getColor(this, R.color.pastel_blue));
        tvExName.setTextSize(16f);
        tvExName.setTypeface(tvExName.getTypeface(), Typeface.BOLD);
        tvExName.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tvExName.setCompoundDrawablesWithIntrinsicBounds(0, 0, R.drawable.ic_edit, 0);
        tvExName.setCompoundDrawablePadding(dp(6));
        tvExName.setContentDescription("Editar nombre del ejercicio " + exerciseName);
        tvExName.setOnClickListener(v -> showEditExerciseNameDialog(activeExerciseName, tvExName));

        MaterialButton btnDeleteExercise = new MaterialButton(this);
        btnDeleteExercise.setText("- Quitar");
        btnDeleteExercise.setTextSize(10.5f);
        btnDeleteExercise.setPadding(dp(6), 0, dp(6), 0);
        btnDeleteExercise.setBackgroundTintList(ContextCompat.getColorStateList(this, R.color.surface_elevated));
        btnDeleteExercise.setTextColor(ContextCompat.getColor(this, R.color.negative_drop));
        btnDeleteExercise.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)));
        btnDeleteExercise.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            new AlertDialog.Builder(this)
                    .setTitle("Quitar ejercicio")
                    .setMessage("¿Quitar \"" + activeExerciseName[0] + "\" de esta sesión?")
                    .setPositiveButton("Quitar", (d, w) -> {
                        UiHelper.vibrateSuccess(this);
                        layoutExercisesContainer.removeView(card);
                    })
                    .setNegativeButton("Cancelar", (d, w) -> UiHelper.vibrateClick(this))
                    .show();
        });

        enableExerciseDrag(tvDragHandle, card);

        titleRow.addView(tvDragHandle);
        titleRow.addView(tvExName);
        titleRow.addView(btnDeleteExercise);
        card.addView(titleRow);

        LinearLayout restRow = new LinearLayout(this);
        restRow.setOrientation(LinearLayout.HORIZONTAL);
        restRow.setGravity(Gravity.CENTER_VERTICAL);
        restRow.setPadding(0, 0, 0, dp(8));

        TextView tvRestLabel = new TextView(this);
        tvRestLabel.setText("Descanso general del ejercicio:");
        tvRestLabel.setTextColor(ContextCompat.getColor(this, R.color.pastel_gray));
        tvRestLabel.setTextSize(11.5f);
        tvRestLabel.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final EditText etExerciseRest = new EditText(this);
        etExerciseRest.setText(initialRest);
        etExerciseRest.setHint("90s / 2m");
        etExerciseRest.setSingleLine(true);
        etExerciseRest.setGravity(Gravity.CENTER);
        etExerciseRest.setTextColor(Color.WHITE);
        etExerciseRest.setHintTextColor(ContextCompat.getColor(this, R.color.text_muted));
        etExerciseRest.setTextSize(11.5f);
        etExerciseRest.setBackground(ContextCompat.getDrawable(this, R.drawable.bg_input_rounded));
        etExerciseRest.setLayoutParams(new LinearLayout.LayoutParams(dp(84), dp(40)));
        etExerciseRest.setOnClickListener(v -> UiHelper.vibrateClick(this));

        restRow.addView(tvRestLabel);
        restRow.addView(etExerciseRest);
        card.addView(restRow);

        previousSetsByExercise.put(activeExerciseName[0], previousSets);

        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setPadding(dp(2), 0, dp(2), dp(4));

        final TextView tvUnitHeader = makeHeaderText(currentUnit, 1.05f);
        headerRow.addView(makeHeaderText("SERIE", 0.65f));
        headerRow.addView(makeHeaderText("ANT.", 1.0f));
        headerRow.addView(tvUnitHeader);
        headerRow.addView(makeHeaderText("REPS", 0.9f));
        headerRow.addView(makeHeaderText("✓", 0.7f));
        card.addView(headerRow);

        unitRefreshListeners.add((oldUnit, newUnit) -> tvUnitHeader.setText(newUnit));

        LinearLayout setsContainer = new LinearLayout(this);
        setsContainer.setOrientation(LinearLayout.VERTICAL);
        card.addView(setsContainer);

        int initialRows = Math.max(3, previousSets.size());
        for (int i = 0; i < initialRows; i++) {
            addSetInputRow(activeExerciseName, setsContainer, etExerciseRest);
        }

        LinearLayout actionsRow = new LinearLayout(this);
        actionsRow.setOrientation(LinearLayout.HORIZONTAL);
        actionsRow.setPadding(0, dp(6), 0, 0);

        MaterialButton btnAddSet = new MaterialButton(this);
        btnAddSet.setText("+ Agregar");
        btnAddSet.setTextSize(12f);
        btnAddSet.setBackgroundTintList(ContextCompat.getColorStateList(this, R.color.navy_primary));
        btnAddSet.setTextColor(ContextCompat.getColor(this, R.color.text_white));
        LinearLayout.LayoutParams addParams = new LinearLayout.LayoutParams(0, dp(38), 1f);
        addParams.setMargins(0, 0, dp(6), 0);
        btnAddSet.setLayoutParams(addParams);
        btnAddSet.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            addSetInputRow(activeExerciseName, setsContainer, etExerciseRest);
        });

        MaterialButton btnRemoveSet = new MaterialButton(this);
        btnRemoveSet.setText("- Quitar");
        btnRemoveSet.setTextSize(12f);
        btnRemoveSet.setBackgroundTintList(ContextCompat.getColorStateList(this, R.color.surface_elevated));
        btnRemoveSet.setTextColor(ContextCompat.getColor(this, R.color.pastel_gray));
        btnRemoveSet.setLayoutParams(new LinearLayout.LayoutParams(dp(106), dp(38)));
        btnRemoveSet.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            int count = setsContainer.getChildCount();
            if (count > 1) {
                LinearLayout lastRow = (LinearLayout) setsContainer.getChildAt(count - 1);
                Object tag = lastRow.getTag();
                if (tag instanceof Long && (Long) tag > 0) {
                    removeLoggedSetById((Long) tag);
                }
                setsContainer.removeViewAt(count - 1);
                renumberSets(setsContainer);
            }
        });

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
                                final EditText etExerciseRest) {
        int initialSetNumber = setsContainer.getChildCount() + 1;

        List<SetLog> prevList = previousSetsByExercise.get(exerciseName[0]);
        final SetLog prevSet = (prevList != null && initialSetNumber - 1 < prevList.size())
                ? prevList.get(initialSetNumber - 1)
                : null;

        final LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(2), dp(4), dp(2), dp(4));
        row.setTag(-1L);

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
        etWeight.setContentDescription("Peso de la serie; mantén pulsado para calcular los discos");
        etWeight.setOnLongClickListener(v -> {
            double targetWeight = 0.0;
            try {
                targetWeight = Double.parseDouble(etWeight.getText().toString().trim());
            } catch (NumberFormatException ignored) {
            }
            showPlateCalculatorDialog(targetWeight);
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

        final MaterialButton btnCheck = new MaterialButton(this);
        btnCheck.setText("✓");
        btnCheck.setTextSize(14f);
        btnCheck.setPadding(0, 0, 0, 0);
        btnCheck.setBackgroundTintList(ContextCompat.getColorStateList(this, R.color.surface_elevated));
        btnCheck.setTextColor(ContextCompat.getColor(this, R.color.pastel_gray));
        LinearLayout.LayoutParams checkParams = new LinearLayout.LayoutParams(0, dp(36), 0.7f);
        checkParams.setMargins(dp(3), 0, 0, 0);
        btnCheck.setLayoutParams(checkParams);

        final boolean[] isCompleted = {false};
        final SetType[] selectedSetType = {SetType.NORMAL};
        final PrCalculator.PersonalRecords[] rowPersonalRecords = {
                PrCalculator.PersonalRecords.NONE
        };

        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        statusRow.setPadding(dp(4), dp(2), dp(4), 0);

        TextView tvSetType = new TextView(this);
        tvSetType.setText(selectedSetType[0].displayName());
        tvSetType.setTextColor(ContextCompat.getColor(this, R.color.pastel_blue));
        tvSetType.setTextSize(10f);
        tvSetType.setGravity(Gravity.CENTER_VERTICAL);
        tvSetType.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        ));

        TextView tvPrBadge = new TextView(this);
        tvPrBadge.setText("🏆 PR");
        tvPrBadge.setTextColor(ContextCompat.getColor(this, R.color.positive_gain));
        tvPrBadge.setTextSize(10f);
        tvPrBadge.setTypeface(tvPrBadge.getTypeface(), Typeface.BOLD);
        tvPrBadge.setVisibility(View.GONE);

        tvSetType.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            selectedSetType[0] = selectedSetType[0].next();
            tvSetType.setText(selectedSetType[0].displayName());
            tvPrBadge.setVisibility(rowPersonalRecords[0].hasAny()
                    && selectedSetType[0] != SetType.WARMUP ? View.VISIBLE : View.GONE);
            Object tag = row.getTag();
            if (isCompleted[0] && tag instanceof Long && (Long) tag > 0) {
                viewModel.updateSetType((Long) tag, selectedSetType[0].name());
            }
        });

        btnCheck.setOnClickListener(v -> {
            if (!isCompleted[0]) {
                String wStr = etWeight.getText().toString().trim();
                String rStr = etReps.getText().toString().trim();
                if (wStr.isEmpty() || rStr.isEmpty()) {
                    UiHelper.vibrateClick(this);
                    Toast.makeText(this, "Ingresa peso y reps", Toast.LENGTH_SHORT).show();
                    return;
                }
                double inputWeight;
                int reps;
                try {
                    inputWeight = Double.parseDouble(wStr);
                    reps = Integer.parseInt(rStr);
                } catch (NumberFormatException e) {
                    UiHelper.vibrateClick(this);
                    Toast.makeText(this, "Número inválido", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (inputWeight <= 0 || reps <= 0) {
                    UiHelper.vibrateClick(this);
                    Toast.makeText(this, "Deben ser mayores a 0", Toast.LENGTH_SHORT).show();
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
                            } else {
                                if (result.id > 0) {
                                    viewModel.deleteSet(result.id);
                                }
                            }
                        });

                isCompleted[0] = true;
                etWeight.setEnabled(false);
                etReps.setEnabled(false);
                GradientDrawable completedBackground = new GradientDrawable();
                completedBackground.setColor(Color.parseColor("#142E28"));
                completedBackground.setCornerRadius(dp(12));
                completedBackground.setStroke(dp(1), Color.parseColor("#285444"));
                row.setBackground(completedBackground);
                btnCheck.setBackgroundTintList(ContextCompat.getColorStateList(this, R.color.positive_gain));
                btnCheck.setTextColor(ContextCompat.getColor(this, R.color.bg_dark));

                long restMillis = parseRestToMillis(etExerciseRest.getText().toString());
                defaultRestMillis = restMillis;
                startRestTimer(restMillis, exerciseName[0]);
            } else {
                UiHelper.vibrateClick(this);
                Object tag = row.getTag();
                if (tag instanceof Long && (Long) tag > 0) {
                    removeLoggedSetById((Long) tag);
                }
                row.setTag(-1L);
                isCompleted[0] = false;
                etWeight.setEnabled(true);
                etReps.setEnabled(true);
                row.setBackground(ContextCompat.getDrawable(this, R.drawable.bg_card_rounded));
                btnCheck.setBackgroundTintList(ContextCompat.getColorStateList(this, R.color.surface_elevated));
                btnCheck.setTextColor(ContextCompat.getColor(this, R.color.pastel_gray));
            }
        });

        row.setOnClickListener(v -> {
            Object tag = row.getTag();
            if (isCompleted[0] && tag instanceof Long && (Long) tag > 0) {
                UiHelper.vibrateClick(this);
                showEditOrDeleteCompletedSetDialog((Long) tag, exerciseName[0],
                        Integer.parseInt(tvSetNum.getText().toString()), etWeight, etReps);
            }
        });

        LinearLayout inputRow = new LinearLayout(this);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        inputRow.addView(tvSetNum);
        inputRow.addView(tvPrev);
        inputRow.addView(etWeight);
        inputRow.addView(etReps);
        inputRow.addView(btnCheck);
        statusRow.addView(tvSetType);
        statusRow.addView(tvPrBadge);
        row.addView(inputRow);
        row.addView(statusRow);
        setsContainer.addView(row);
    }

    private void showPrBanner(PrCalculator.PersonalRecords records) {
        HapticFeedbackHelper.personalRecord(this);
        List<String> recordNames = new ArrayList<>();
        if (records.maxWeight) {
            recordNames.add("peso máximo");
        }
        if (records.estimatedOneRepMax) {
            recordNames.add("1RM estimado");
        }
        if (records.singleSetVolume) {
            recordNames.add("volumen por serie");
        }
        tvPrBanner.setText("🏆 Nuevo PR: " + String.join(", ", recordNames));
        tvPrBanner.setVisibility(View.VISIBLE);
        timerHandler.removeCallbacks(hidePrBannerRunnable);
        timerHandler.postDelayed(hidePrBannerRunnable, 3500L);
    }

    private void showPlateCalculatorDialog(double initialTargetWeight) {
        PlateCalculator.Unit unit = UnitConverter.UNIT_LB.equals(currentUnit)
                ? PlateCalculator.Unit.LB : PlateCalculator.Unit.KG;
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(8), dp(20), dp(4));
        android.widget.ScrollView dialogScroll = new android.widget.ScrollView(this);
        dialogScroll.addView(content);

        TextView targetLabel = createPlateLabel("Peso objetivo (" + unit.getLabel() + ")");
        content.addView(targetLabel);
        EditText targetInput = createPlateInput(initialTargetWeight);
        content.addView(targetInput);

        LinearLayout quickAdjustments = new LinearLayout(this);
        quickAdjustments.setOrientation(LinearLayout.HORIZONTAL);
        quickAdjustments.setPadding(0, dp(6), 0, dp(10));
        for (double adjustment : new double[]{-10.0, -5.0, -2.5, 2.5, 5.0, 10.0}) {
            MaterialButton button = new MaterialButton(this);
            button.setText((adjustment > 0 ? "+" : "") + formatPlateWeight(adjustment));
            button.setTextSize(10f);
            button.setMinWidth(0);
            button.setMinHeight(0);
            button.setPadding(dp(2), 0, dp(2), 0);
            button.setBackgroundTintList(ContextCompat.getColorStateList(this, R.color.surface_elevated));
            button.setTextColor(ContextCompat.getColor(this, R.color.pastel_gray));
            LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(
                    0, dp(38), 1f
            );
            buttonParams.setMargins(dp(2), 0, dp(2), 0);
            button.setLayoutParams(buttonParams);
            button.setOnClickListener(v -> {
                double target = parsePlateInput(targetInput, 0.0);
                targetInput.setText(formatPlateWeight(Math.max(0.0, target + adjustment)));
                targetInput.setSelection(targetInput.length());
            });
            quickAdjustments.addView(button);
        }
        content.addView(quickAdjustments);

        TextView barLabel = createPlateLabel("Peso de la barra (" + unit.getLabel() + ")");
        content.addView(barLabel);
        EditText barInput = createPlateInput(unit.getDefaultBarWeight());
        content.addView(barInput);

        TextView combinationLabel = createPlateLabel("Discos por lado");
        combinationLabel.setPadding(0, dp(14), 0, dp(4));
        content.addView(combinationLabel);
        LinearLayout plateDisplay = new LinearLayout(this);
        plateDisplay.setOrientation(LinearLayout.VERTICAL);
        content.addView(plateDisplay);

        TextView achievedText = createPlateLabel("");
        achievedText.setTextSize(14f);
        achievedText.setTypeface(achievedText.getTypeface(), Typeface.BOLD);
        achievedText.setTextColor(ContextCompat.getColor(this, R.color.pastel_blue));
        achievedText.setPadding(0, dp(12), 0, dp(2));
        content.addView(achievedText);

        TextView residualText = createPlateLabel("");
        residualText.setTextSize(12f);
        content.addView(residualText);

        Runnable updateResult = () -> {
            try {
                double target = Double.parseDouble(targetInput.getText().toString().trim());
                double bar = Double.parseDouble(barInput.getText().toString().trim());
                PlateCalculator.Result result = PlateCalculator.calculate(target, bar, unit);
                plateDisplay.removeAllViews();
                if (result.getPlatesPerSide().isEmpty()) {
                    TextView noPlates = createPlateLabel("Solo la barra");
                    noPlates.setTextColor(ContextCompat.getColor(this, R.color.pastel_gray));
                    plateDisplay.addView(noPlates);
                } else {
                    for (PlateCalculator.PlateCount plate : result.getPlatesPerSide()) {
                        TextView plateView = createPlateLabel(
                                "●  " + formatPlateWeight(plate.getWeight()) + " "
                                        + unit.getLabel() + "  ×  " + plate.getCount()
                        );
                        plateView.setTextColor(ContextCompat.getColor(this, R.color.text_white));
                        plateView.setPadding(dp(10), dp(7), dp(10), dp(7));
                        android.graphics.drawable.GradientDrawable chip =
                                new android.graphics.drawable.GradientDrawable();
                        chip.setColor(ContextCompat.getColor(this, R.color.surface_elevated));
                        chip.setCornerRadius(dp(8));
                        plateView.setBackground(chip);
                        LinearLayout.LayoutParams plateParams = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                        );
                        plateParams.setMargins(0, dp(3), 0, dp(3));
                        plateView.setLayoutParams(plateParams);
                        plateDisplay.addView(plateView);
                    }
                }

                achievedText.setText("Peso alcanzado: "
                        + formatPlateWeight(result.getAchievedWeight()) + " " + unit.getLabel());
                if (!result.hasResidual()) {
                    residualText.setText("Sin residuo");
                    residualText.setTextColor(ContextCompat.getColor(this, R.color.positive_gain));
                } else if (result.getResidualWeight() < 0) {
                    residualText.setText("La barra supera el objetivo por "
                            + formatPlateWeight(Math.abs(result.getResidualWeight())) + " "
                            + unit.getLabel());
                    residualText.setTextColor(ContextCompat.getColor(this, R.color.negative_drop));
                } else {
                    residualText.setText("Residuo sin cubrir: "
                            + formatPlateWeight(result.getResidualWeight()) + " " + unit.getLabel());
                    residualText.setTextColor(ContextCompat.getColor(this, R.color.pastel_gray));
                }
            } catch (IllegalArgumentException exception) {
                plateDisplay.removeAllViews();
                achievedText.setText("Ingresa pesos válidos");
                residualText.setText("");
            }
        };
        TextWatcher resultWatcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                updateResult.run();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        };
        targetInput.addTextChangedListener(resultWatcher);
        barInput.addTextChangedListener(resultWatcher);
        updateResult.run();

        new AlertDialog.Builder(this)
                .setTitle("Calculadora de discos")
                .setView(dialogScroll)
                .setNegativeButton("Cerrar", (dialog, which) -> UiHelper.vibrateClick(this))
                .setPositiveButton("Listo", null)
                .show();
    }

    private TextView createPlateLabel(String text) {
        TextView label = new TextView(this);
        label.setText(text);
        label.setTextColor(ContextCompat.getColor(this, R.color.pastel_gray));
        label.setTextSize(12f);
        return label;
    }

    private EditText createPlateInput(double value) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.setText(formatPlateWeight(value));
        input.setTextColor(ContextCompat.getColor(this, R.color.text_white));
        input.setHintTextColor(ContextCompat.getColor(this, R.color.text_muted));
        input.setBackground(ContextCompat.getDrawable(this, R.drawable.bg_input_rounded));
        input.setPadding(dp(12), 0, dp(12), 0);
        input.setSelectAllOnFocus(true);
        input.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46)
        ));
        return input;
    }

    private double parsePlateInput(EditText input, double fallback) {
        try {
            return Double.parseDouble(input.getText().toString().trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private String formatPlateWeight(double weight) {
        return String.format(Locale.US, "%.2f", weight);
    }

    private final Runnable hidePrBannerRunnable = () -> {
        if (tvPrBanner != null) {
            tvPrBanner.setVisibility(View.GONE);
        }
    };

    private void showEditOrDeleteCompletedSetDialog(long setId, String exerciseName, int setNum,
                                                    EditText etWeight, EditText etReps) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Serie #" + setNum + " — " + exerciseName);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(10), dp(20), dp(6));

        final EditText editW = new EditText(this);
        editW.setText(etWeight.getText().toString());
        editW.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        editW.setHint("Peso (" + currentUnit + ")");
        editW.setTextColor(Color.WHITE);

        final EditText editR = new EditText(this);
        editR.setText(etReps.getText().toString());
        editR.setInputType(InputType.TYPE_CLASS_NUMBER);
        editR.setHint("Repeticiones");
        editR.setTextColor(Color.WHITE);

        box.addView(editW);
        box.addView(editR);
        builder.setView(box);

        builder.setPositiveButton("Guardar", (d, w) -> {
            try {
                double newW = Double.parseDouble(editW.getText().toString().trim());
                int newR = Integer.parseInt(editR.getText().toString().trim());
                if (newW > 0 && newR > 0) {
                    UiHelper.vibrateSuccess(this);
                    double kg = UnitConverter.toStorageKg(newW, currentUnit);
                    viewModel.updateSet(setId, kg, newR, setNum);
                    etWeight.setText(String.format(Locale.US, "%.1f", newW));
                    etReps.setText(String.valueOf(newR));
                    Toast.makeText(this, "Serie actualizada", Toast.LENGTH_SHORT).show();
                }
            } catch (NumberFormatException ignored) {
            }
        });

        builder.setNeutralButton("Eliminar serie", (d, w) -> {
            UiHelper.vibrateSuccess(this);
            removeLoggedSetById(setId);
            etWeight.setText("0");
            etReps.setText("0");
            Toast.makeText(this, "Serie eliminada", Toast.LENGTH_SHORT).show();
        });

        builder.setNegativeButton("Cerrar", (d, w) -> UiHelper.vibrateClick(this));
        builder.show();
    }

    private EditText createDarkInput(String hint, int inputType, float weight) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setInputType(inputType);
        et.setSingleLine(true);
        et.setGravity(Gravity.CENTER);
        et.setTextColor(Color.WHITE);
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

    private void removeLoggedSetById(long setId) {
        viewModel.deleteSet(setId);
    }

    private void finishAndSaveSession() {
        timerHandler.removeCallbacks(timerRunnable);
        sendRestTimerCommand(RestTimerService.ACTION_STOP, 0L, null);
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
        viewModel.finishWorkoutSession(sessionId, elapsedSeconds);
        Toast.makeText(this, "Sesión guardada (" + UnitConverter.formatDuration(elapsedSeconds) + ")", Toast.LENGTH_SHORT).show();
        finish();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        timerHandler.removeCallbacks(timerRunnable);
    }

    @Override
    protected void onStart() {
        super.onStart();
        isRestTimerBound = bindService(
                new Intent(this, RestTimerService.class), restTimerConnection, BIND_AUTO_CREATE);
    }

    @Override
    protected void onStop() {
        if (isRestTimerBound) {
            if (restTimerService != null) {
                restTimerService.setListener(null);
            }
            unbindService(restTimerConnection);
            isRestTimerBound = false;
            restTimerService = null;
        }
        super.onStop();
    }
}