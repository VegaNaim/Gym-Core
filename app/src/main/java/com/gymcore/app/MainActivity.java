package com.gymcore.app;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.gymcore.app.data.local.RoutineEntity;
import com.gymcore.app.data.repository.FirebaseSyncManager;
import com.gymcore.app.models.Routine;
import com.gymcore.app.util.BackupManager;
import com.gymcore.app.utils.UiHelper;
import com.gymcore.app.utils.UnitConverter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class MainActivity extends AppCompatActivity {

    private BackupManager backupManager;
    private MainViewModel viewModel;
    private LinearLayout layoutRoutinesContainer;
    private TextView tvUnitIndicator;
    private String currentUnit;
    private FirebaseSyncManager syncManager;
    private ActivityResultLauncher<String> createJsonDocument;
    private ActivityResultLauncher<String> createCsvDocument;
    private ActivityResultLauncher<String[]> openJsonDocument;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        createJsonDocument = registerForActivityResult(
                new ActivityResultContracts.CreateDocument("application/json"),
                uri -> {
                    if (uri != null) {
                        backupManager.exportJson(uri, this::showBackupResult);
                    }
                });
        createCsvDocument = registerForActivityResult(
                new ActivityResultContracts.CreateDocument("text/csv"),
                uri -> {
                    if (uri != null) {
                        backupManager.exportCsv(uri, this::showBackupResult);
                    }
                });
        openJsonDocument = registerForActivityResult(
                new ActivityResultContracts.OpenDocument(),
                uri -> {
                    if (uri != null) {
                        backupManager.importJson(uri, this::showBackupResult);
                    }
                });
        setContentView(R.layout.activity_main);
        UiHelper.applyNotchSafePadding(this, findViewById(R.id.rootMain));

        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            Intent intent = new Intent(this, AuthActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
            return;
        }
        backupManager = new BackupManager(getApplication());
        syncManager = FirebaseSyncManager.getInstance(this, user.getUid());

        viewModel = new ViewModelProvider(this).get(MainViewModel.class);
        viewModel.getRoutines().observe(this, this::renderRoutines);
        currentUnit = UnitConverter.getPreferredUnit(this);

        tvUnitIndicator = findViewById(R.id.tvUnitIndicator);
        layoutRoutinesContainer = findViewById(R.id.layoutRoutinesContainer);
        ImageView ivMainLogo = findViewById(R.id.ivMainLogo);
        Button btnBack = findViewById(R.id.btnBack);
        Button btnForward = findViewById(R.id.btnForward);
        Button btnToggleUnit = findViewById(R.id.btnToggleUnit);
        Button btnBackups = findViewById(R.id.btnBackups);
        Button btnNutrition = findViewById(R.id.btnNutrition);
        Button btnNewRoutine = findViewById(R.id.btnNewRoutine);
        Button btnFreeSession = findViewById(R.id.btnFreeSession);
        Button btnSignOut = findViewById(R.id.btnSignOut);

        updateUnitLabel();

        ivMainLogo.setOnClickListener(v -> UiHelper.vibrateClick(this));

        // Flecha izquierda (<): animación hacia la izquierda
        btnBack.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            startActivity(new Intent(MainActivity.this, AnalyticsActivity.class));
            overridePendingTransition(R.anim.slide_in_left, R.anim.slide_out_right);
        });

        // Flecha derecha (>): animación hacia la derecha
        btnForward.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            startActivity(new Intent(MainActivity.this, AnalyticsActivity.class));
            overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left);
        });

        btnToggleUnit.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            currentUnit = UnitConverter.UNIT_KG.equals(currentUnit)
                    ? UnitConverter.UNIT_LB
                    : UnitConverter.UNIT_KG;
            UnitConverter.setPreferredUnit(this, currentUnit);
            updateUnitLabel();
            Toast.makeText(this, "Sistema cambiado a " + currentUnit, Toast.LENGTH_SHORT).show();
        });
        btnBackups.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            showBackupOptions();
        });
        btnNutrition.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            startActivity(new Intent(this, NutritionActivity.class));
        });

        btnNewRoutine.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            showCreateRoutineDialog();
        });

        btnFreeSession.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            launchWorkout(null, "Sesión Libre", new ArrayList<>());
        });
        btnSignOut.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            syncManager.pauseSync();
            FirebaseAuth.getInstance().signOut();
            Intent intent = new Intent(this, AuthActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        currentUnit = UnitConverter.getPreferredUnit(this);
        updateUnitLabel();
        if (syncManager != null) {
            syncManager.resumeSync();
            syncManager.syncAll(error -> {
                if (error != null && !isFinishing()) {
                    Toast.makeText(this, "No se pudo sincronizar. Se reintentará al volver a conectarse.",
                            Toast.LENGTH_LONG).show();
                }
            });
        }
    }

    private void updateUnitLabel() {
        tvUnitIndicator.setText("Unidad activa: " + currentUnit);
    }

    private void showBackupOptions() {
        new AlertDialog.Builder(this)
                .setTitle("Respaldos / Ajustes")
                .setItems(new String[]{"Exportar JSON", "Exportar CSV", "Importar JSON"},
                        (dialog, selected) -> {
                            if (selected == 0) {
                                createJsonDocument.launch("gym-core-backup.json");
                            } else if (selected == 1) {
                                createCsvDocument.launch("gym-core-entrenamientos.csv");
                            } else {
                                openJsonDocument.launch(new String[]{"application/json"});
                            }
                        })
                .setNegativeButton("Cerrar", null)
                .show();
    }

    private void showBackupResult(BackupManager.Summary summary, Exception error) {
        if (isFinishing()) {
            return;
        }
        if (error != null) {
            new AlertDialog.Builder(this)
                    .setTitle("No se pudo completar el respaldo")
                    .setMessage(error.getMessage() == null
                            ? "Ocurrió un error al procesar el archivo." : error.getMessage())
                    .setPositiveButton("Aceptar", null)
                    .show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Respaldo completado")
                .setMessage("Rutinas: " + summary.routines + "\nSesiones: " + summary.sessions)
                .setPositiveButton("Aceptar", null)
                .show();
    }

    private void showCreateRoutineDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Nueva Rutina");

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(48, 24, 48, 12);

        final EditText etName = new EditText(this);
        etName.setHint("Nombre de sesión/rutina (Ejemplo: Torso)");
        etName.setTextColor(Color.WHITE);
        etName.setHintTextColor(ContextCompat.getColor(this, R.color.text_muted));
        etName.setOnClickListener(v -> UiHelper.vibrateClick(this));

        final EditText etExercises = new EditText(this);
        etExercises.setHint("Ejercicios separados por coma (Ejemplo: Press Banca, Remo)");
        etExercises.setTextColor(Color.WHITE);
        etExercises.setHintTextColor(ContextCompat.getColor(this, R.color.text_muted));
        etExercises.setMinLines(2);
        etExercises.setOnClickListener(v -> UiHelper.vibrateClick(this));

        container.addView(etName);
        container.addView(etExercises);
        builder.setView(container);

        builder.setPositiveButton("Guardar", (dialog, which) -> {
            UiHelper.vibrateSuccess(this);
            String routineName = etName.getText().toString().trim();
            String rawExercises = etExercises.getText().toString().trim();

            if (routineName.isEmpty()) {
                Toast.makeText(this, "Escribe un nombre para la rutina", Toast.LENGTH_SHORT).show();
                return;
            }

            List<String> exerciseList = new ArrayList<>();
            if (!rawExercises.isEmpty()) {
                for (String item : Arrays.asList(rawExercises.split(","))) {
                    String clean = item.trim();
                    if (!clean.isEmpty()) {
                        exerciseList.add(clean);
                    }
                }
            }

            viewModel.createRoutine(routineName, "", exerciseList, id -> {
                if (id != -1) {
                    Toast.makeText(this, "Rutina guardada", Toast.LENGTH_SHORT).show();
                }
            });
        });

        builder.setNegativeButton("Cancelar", (dialog, which) -> UiHelper.vibrateClick(this));
        builder.show();
    }

    private void renderRoutines(List<RoutineEntity> entities) {
        layoutRoutinesContainer.removeAllViews();
        List<Routine> routines = new ArrayList<>();
        for (RoutineEntity entity : entities) {
            Routine routine = new Routine(entity.id, entity.name, entity.notes != null ? entity.notes : "");
            if (entity.exerciseNames != null && !entity.exerciseNames.trim().isEmpty()) {
                for (String exercise : entity.exerciseNames.split(",")) {
                    String clean = exercise.trim();
                    if (!clean.isEmpty()) {
                        routine.exerciseNames.add(clean);
                    }
                }
            }
            routines.add(routine);
        }

        if (routines.isEmpty()) {
            TextView emptyView = new TextView(this);
            emptyView.setText("Aún no tienes rutinas.\nToca '+ Rutina' para crear la primera.");
            emptyView.setGravity(Gravity.CENTER);
            emptyView.setTextColor(ContextCompat.getColor(this, R.color.pastel_gray));
            emptyView.setTextSize(14f);
            emptyView.setPadding(12, 32, 12, 32);
            layoutRoutinesContainer.addView(emptyView);
            return;
        }

        for (Routine routine : routines) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(ContextCompat.getDrawable(this, R.drawable.bg_card_dark));
            card.setPadding(36, 28, 36, 28);

            LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
            cardParams.setMargins(0, 0, 0, 22);
            card.setLayoutParams(cardParams);

            TextView tvTitle = new TextView(this);
            tvTitle.setText(routine.name);
            tvTitle.setGravity(Gravity.CENTER);
            tvTitle.setTextColor(ContextCompat.getColor(this, R.color.text_white));
            tvTitle.setTextSize(17f);
            tvTitle.setTypeface(tvTitle.getTypeface(), Typeface.BOLD);
            tvTitle.setPadding(0, 0, 0, 18);

            LinearLayout cardActions = new LinearLayout(this);
            cardActions.setOrientation(LinearLayout.HORIZONTAL);

            Button btnStart = new Button(this);
            btnStart.setText("Iniciar sesión");
            btnStart.setBackgroundTintList(ContextCompat.getColorStateList(this, R.color.navy_primary));
            btnStart.setTextColor(ContextCompat.getColor(this, R.color.text_white));
            LinearLayout.LayoutParams startParams = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            startParams.setMargins(0, 0, 12, 0);
            btnStart.setLayoutParams(startParams);
            btnStart.setOnClickListener(v -> {
                UiHelper.vibrateClick(this);
                launchWorkout(
                        routine.id,
                        routine.name,
                        new ArrayList<>(routine.exerciseNames)
                );
            });

            Button btnDelete = new Button(this);
            btnDelete.setText("Eliminar");
            btnDelete.setBackgroundTintList(ContextCompat.getColorStateList(this, R.color.surface_elevated));
            btnDelete.setTextColor(ContextCompat.getColor(this, R.color.negative_drop));
            btnDelete.setOnClickListener(v -> {
                UiHelper.vibrateClick(this);
                new AlertDialog.Builder(this)
                        .setTitle("Eliminar rutina")
                        .setMessage("¿Seguro que quieres eliminar \"" + routine.name + "\"? Tu historial de entrenamientos pasados se conservará.")
                        .setPositiveButton("Eliminar", (dialog, which) -> {
                            UiHelper.vibrateSuccess(this);
                            viewModel.deleteRoutine(routine.id);
                            Toast.makeText(this, "Rutina eliminada", Toast.LENGTH_SHORT).show();
                        })
                        .setNegativeButton("Cancelar", (dialog, which) -> UiHelper.vibrateClick(this))
                        .show();
            });

            cardActions.addView(btnStart);
            cardActions.addView(btnDelete);

            card.addView(tvTitle);
            card.addView(cardActions);
            layoutRoutinesContainer.addView(card);
        }
    }

    private void launchWorkout(Long routineId, String sessionName, ArrayList<String> exercises) {
        Intent intent = new Intent(MainActivity.this, WorkoutActivity.class);
        if (routineId != null) {
            intent.putExtra("routine_id", routineId);
        }
        intent.putExtra("session_name", sessionName);
        intent.putStringArrayListExtra("exercises", exercises);
        startActivity(intent);
    }
}