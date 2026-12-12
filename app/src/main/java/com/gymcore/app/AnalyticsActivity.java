package com.gymcore.app;

import android.app.AlertDialog;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.gymcore.app.database.GymCoreDbHelper;
import com.gymcore.app.models.ExerciseProgress;
import com.gymcore.app.models.SetLog;
import com.gymcore.app.utils.UiHelper;
import com.gymcore.app.utils.UnitConverter;
import com.gymcore.app.views.ProgressChartView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class AnalyticsActivity extends AppCompatActivity {

    private GymCoreDbHelper dbHelper;
    private LinearLayout layoutStatsContainer;
    private TextView tvAnalyticsUnit;
    private Button btnPeriodToggle;
    private String currentUnit;

    private final String[] periods = {"DAY", "WEEK", "MONTH", "YEAR"};
    private final String[] periodLabels = {"Día", "Semana", "Mes", "Año"};
    private int currentPeriodIndex = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_analytics);
        UiHelper.applyNotchSafePadding(this, findViewById(R.id.rootAnalytics));

        dbHelper = new GymCoreDbHelper(this);
        currentUnit = UnitConverter.getPreferredUnit(this);

        tvAnalyticsUnit = findViewById(R.id.tvAnalyticsUnit);
        layoutStatsContainer = findViewById(R.id.layoutStatsContainer);
        Button btnBack = findViewById(R.id.btnBack);
        Button btnForward = findViewById(R.id.btnForward);
        btnPeriodToggle = findViewById(R.id.btnPeriodToggle);

        tvAnalyticsUnit.setText("Unidad: " + currentUnit + " • Progreso por ejercicio");

        btnBack.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            finish();
            overridePendingTransition(R.anim.slide_in_left, R.anim.slide_out_right);
        });

        btnForward.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            finish();
            overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left);
        });

        btnPeriodToggle.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            currentPeriodIndex = (currentPeriodIndex + 1) % periods.length;
            updatePeriodView();
        });

        updatePeriodView();
    }

    private void updatePeriodView() {
        btnPeriodToggle.setText("Periodo: " + periodLabels[currentPeriodIndex] + "  ↻");
        renderExerciseProgress(dbHelper.getExerciseProgressByPeriod(periods[currentPeriodIndex]));
    }

    private void renderExerciseProgress(List<ExerciseProgress> list) {
        layoutStatsContainer.removeAllViews();

        if (list.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("Aún no hay ejercicios finalizados en este rango.");
            empty.setGravity(Gravity.CENTER);
            empty.setTextColor(ContextCompat.getColor(this, R.color.pastel_gray));
            empty.setTextSize(14f);
            empty.setPadding(dp(12), dp(32), dp(12), dp(32));
            layoutStatsContainer.addView(empty);
            return;
        }

        String unitSuffix = UnitConverter.UNIT_KG.equals(currentUnit) ? "kg" : "lb";

        for (ExerciseProgress item : list) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(ContextCompat.getDrawable(this, R.drawable.bg_card_dark));
            card.setPadding(dp(14), dp(14), dp(14), dp(14));

            LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
            cardParams.setMargins(0, 0, 0, dp(14));
            card.setLayoutParams(cardParams);

            // Encabezado con nombre del ejercicio y botón para borrar registros del ejercicio
            LinearLayout headerTitleRow = new LinearLayout(this);
            headerTitleRow.setOrientation(LinearLayout.HORIZONTAL);
            headerTitleRow.setGravity(Gravity.CENTER_VERTICAL);

            TextView tvName = new TextView(this);
            tvName.setText(item.exerciseName);
            tvName.setTextColor(ContextCompat.getColor(this, R.color.pastel_blue));
            tvName.setTextSize(16.5f);
            tvName.setTypeface(tvName.getTypeface(), Typeface.BOLD);
            tvName.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            Button btnDeleteExerciseLogs = new Button(this);
            btnDeleteExerciseLogs.setText("Borrar reg.");
            btnDeleteExerciseLogs.setTextSize(10f);
            btnDeleteExerciseLogs.setPadding(dp(6), 0, dp(6), 0);
            btnDeleteExerciseLogs.setBackgroundTintList(ContextCompat.getColorStateList(this, R.color.surface_elevated));
            btnDeleteExerciseLogs.setTextColor(ContextCompat.getColor(this, R.color.negative_drop));
            btnDeleteExerciseLogs.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30)));
            btnDeleteExerciseLogs.setOnClickListener(v -> {
                UiHelper.vibrateClick(this);
                new AlertDialog.Builder(this)
                        .setTitle("Borrar registros")
                        .setMessage("¿Eliminar todos los registros guardados de \"" + item.exerciseName + "\"?")
                        .setPositiveButton("Borrar", (d, w) -> {
                            UiHelper.vibrateSuccess(this);
                            dbHelper.deleteExerciseRecords(item.exerciseName);
                            updatePeriodView();
                            Toast.makeText(this, "Registros eliminados", Toast.LENGTH_SHORT).show();
                        })
                        .setNegativeButton("Cancelar", (d, w) -> UiHelper.vibrateClick(this))
                        .show();
            });

            headerTitleRow.addView(tvName);
            headerTitleRow.addView(btnDeleteExerciseLogs);
            card.addView(headerTitleRow);

            // Fechas comparadas
            TextView tvDates = new TextView(this);
            tvDates.setGravity(Gravity.CENTER);
            tvDates.setTextColor(ContextCompat.getColor(this, R.color.text_muted));
            tvDates.setTextSize(11.5f);
            tvDates.setPadding(0, dp(4), 0, dp(6));
            if (item.hasPreviousSession()) {
                tvDates.setText(item.previousDate + "  →  " + item.latestDate);
            } else {
                tvDates.setText("Primera sesión registrada (" + item.latestDate + ")");
            }
            card.addView(tvDates);

            // Trofeos por superar marca respecto a la sesión anterior
            List<String> badges = new ArrayList<>();
            if (item.beatWeight()) badges.add("🏆 +Peso");
            if (item.beatReps()) badges.add("🏆 +Reps");
            if (item.beatSets()) badges.add("🏆 +Series");
            if (item.beatVolume()) badges.add("🏆 +Volumen");

            if (!badges.isEmpty()) {
                TextView tvBadges = new TextView(this);
                tvBadges.setText(String.join("   ", badges));
                tvBadges.setGravity(Gravity.CENTER);
                tvBadges.setTextColor(ContextCompat.getColor(this, R.color.positive_gain));
                tvBadges.setTextSize(12f);
                tvBadges.setTypeface(tvBadges.getTypeface(), Typeface.BOLD);
                tvBadges.setPadding(0, 0, 0, dp(8));
                card.addView(tvBadges);
            }

            // Gráfica de volumen (sesión anterior vs. actual)
            ProgressChartView chart = new ProgressChartView(this);
            chart.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(125)));
            double prevVolDisplay = UnitConverter.fromStorageKg(item.previousVolumeKg, currentUnit);
            double currVolDisplay = UnitConverter.fromStorageKg(item.latestVolumeKg, currentUnit);
            chart.setData(
                    prevVolDisplay,
                    currVolDisplay,
                    item.hasPreviousSession(),
                    item.hasPreviousSession() ? item.previousDate : "Anterior",
                    item.latestDate,
                    unitSuffix
            );
            card.addView(chart);

            View divider = new View(this);
            divider.setBackgroundColor(ContextCompat.getColor(this, R.color.surface_elevated));
            LinearLayout.LayoutParams divParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
            divParams.setMargins(0, dp(8), 0, dp(8));
            divider.setLayoutParams(divParams);
            card.addView(divider);

            // Encabezado de tabla
            LinearLayout headerRow = new LinearLayout(this);
            headerRow.setOrientation(LinearLayout.HORIZONTAL);
            headerRow.setPadding(0, 0, 0, dp(4));
            headerRow.addView(makeCell("SERIE", 0.6f, R.color.text_muted, true));
            headerRow.addView(makeCell("ANTERIOR", 1.2f, R.color.text_muted, true));
            headerRow.addView(makeCell("ACTUAL", 1.4f, R.color.text_muted, true));
            card.addView(headerRow);

            int maxRows = Math.max(item.latestSets.size(), item.previousSets.size());
            for (int i = 0; i < maxRows; i++) {
                final SetLog prevSet = i < item.previousSets.size() ? item.previousSets.get(i) : null;
                final SetLog currSet = i < item.latestSets.size() ? item.latestSets.get(i) : null;
                final int rowIndex = i;

                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setPadding(0, dp(5), 0, dp(5));

                String prevText = prevSet != null
                        ? String.format(Locale.US, "%.1f %s × %d",
                        UnitConverter.fromStorageKg(prevSet.weightKg, currentUnit), unitSuffix, prevSet.reps)
                        : "-";

                String currText = "-";
                boolean setImproved = false;
                if (currSet != null) {
                    double currW = UnitConverter.fromStorageKg(currSet.weightKg, currentUnit);
                    currText = String.format(Locale.US, "%.1f %s × %d", currW, unitSuffix, currSet.reps);
                    if (prevSet != null) {
                        double prevVol = prevSet.weightKg * prevSet.reps;
                        double currVol = currSet.weightKg * currSet.reps;
                        if (currSet.weightKg > prevSet.weightKg
                                || currSet.reps > prevSet.reps
                                || currVol > prevVol) {
                            setImproved = true;
                            currText += " 🏆";
                        }
                    } else if (item.hasPreviousSession()) {
                        setImproved = true;
                        currText += " 🏆";
                    }
                }

                row.addView(makeCell(String.valueOf(i + 1), 0.6f, R.color.pastel_gray, true));
                row.addView(makeCell(prevText, 1.2f, R.color.pastel_gray, false));
                row.addView(makeCell(currText, 1.4f,
                        setImproved ? R.color.positive_gain : R.color.text_white, setImproved));

                if (currSet != null) {
                    row.setOnClickListener(v -> {
                        UiHelper.vibrateClick(this);
                        showEditOrDeleteSetDialog(currSet, item.exerciseName, rowIndex + 1);
                    });
                }

                card.addView(row);
            }

            layoutStatsContainer.addView(card);
        }
    }

    private void showEditOrDeleteSetDialog(final SetLog setLog, String exerciseName, int setNumber) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Editar / Borrar — " + exerciseName + " (Serie " + setNumber + ")");

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(10), dp(20), dp(6));

        double currentDisplayW = UnitConverter.fromStorageKg(setLog.weightKg, currentUnit);

        final EditText etWeight = new EditText(this);
        etWeight.setText(String.format(Locale.US, "%.1f", currentDisplayW));
        etWeight.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etWeight.setHint("Peso (" + currentUnit + ")");
        etWeight.setTextColor(android.graphics.Color.WHITE);

        final EditText etReps = new EditText(this);
        etReps.setText(String.valueOf(setLog.reps));
        etReps.setInputType(InputType.TYPE_CLASS_NUMBER);
        etReps.setHint("Repeticiones");
        etReps.setTextColor(android.graphics.Color.WHITE);

        box.addView(etWeight);
        box.addView(etReps);
        builder.setView(box);

        builder.setPositiveButton("Guardar", (d, w) -> {
            try {
                double newW = Double.parseDouble(etWeight.getText().toString().trim());
                int newR = Integer.parseInt(etReps.getText().toString().trim());
                if (newW > 0 && newR > 0) {
                    UiHelper.vibrateSuccess(this);
                    double kg = UnitConverter.toStorageKg(newW, currentUnit);
                    dbHelper.updateSet(setLog.id, kg, newR, setLog.setNumber);
                    updatePeriodView();
                    Toast.makeText(this, "Serie actualizada", Toast.LENGTH_SHORT).show();
                }
            } catch (NumberFormatException ignored) {
            }
        });

        builder.setNeutralButton("Eliminar serie", (d, w) -> {
            UiHelper.vibrateSuccess(this);
            dbHelper.deleteSet(setLog.id);
            updatePeriodView();
            Toast.makeText(this, "Serie eliminada", Toast.LENGTH_SHORT).show();
        });

        builder.setNegativeButton("Cerrar", (d, w) -> UiHelper.vibrateClick(this));
        builder.show();
    }

    private TextView makeCell(String text, float weight, int colorRes, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setGravity(Gravity.CENTER);
        tv.setTextColor(ContextCompat.getColor(this, colorRes));
        tv.setTextSize(12f);
        if (bold) {
            tv.setTypeface(tv.getTypeface(), Typeface.BOLD);
        }
        tv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight));
        return tv;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}