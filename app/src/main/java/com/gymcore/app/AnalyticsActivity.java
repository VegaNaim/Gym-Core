package com.gymcore.app;

import android.app.AlertDialog;
import android.content.Intent;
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
import androidx.lifecycle.ViewModelProvider;

import com.gymcore.app.billing.BillingManager;
import com.gymcore.app.billing.EntitlementsManager;
import com.github.mikephil.charting.charts.BarChart;
import com.github.mikephil.charting.charts.LineChart;
import com.github.mikephil.charting.components.Legend;
import com.github.mikephil.charting.components.XAxis;
import com.github.mikephil.charting.data.BarData;
import com.github.mikephil.charting.data.BarDataSet;
import com.github.mikephil.charting.data.BarEntry;
import com.github.mikephil.charting.data.Entry;
import com.github.mikephil.charting.data.LineData;
import com.github.mikephil.charting.data.LineDataSet;
import com.github.mikephil.charting.formatter.ValueFormatter;
import com.gymcore.app.models.AnalyticsData;
import com.gymcore.app.models.ExerciseProgress;
import com.gymcore.app.models.SetLog;
import com.gymcore.app.utils.UiHelper;
import com.gymcore.app.utils.UnitConverter;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class AnalyticsActivity extends AppCompatActivity {

    private AnalyticsViewModel viewModel;
    private LinearLayout layoutStatsContainer;
    private TextView tvAnalyticsUnit;
    private TextView tvSessionVolumeUnit;
    private Button btnPeriodToggle;
    private BarChart chartSessionVolume;
    private View layoutProAnalyticsLock;
    private View scrollAnalytics;
    private String currentUnit;
    private boolean isProUser;

    private final String[] periods = {"DAY", "WEEK", "MONTH", "YEAR"};
    private final String[] periodLabels = {"Día", "Semana", "Mes", "Año"};
    private int currentPeriodIndex = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_analytics);
        UiHelper.applyNotchSafePadding(this, findViewById(R.id.rootAnalytics));

        viewModel = new ViewModelProvider(this).get(AnalyticsViewModel.class);
        currentUnit = UnitConverter.getPreferredUnit(this);

        tvAnalyticsUnit = findViewById(R.id.tvAnalyticsUnit);
        tvSessionVolumeUnit = findViewById(R.id.tvSessionVolumeUnit);
        layoutStatsContainer = findViewById(R.id.layoutStatsContainer);
        chartSessionVolume = findViewById(R.id.chartSessionVolume);
        Button btnBack = findViewById(R.id.btnBack);
        Button btnForward = findViewById(R.id.btnForward);
        btnPeriodToggle = findViewById(R.id.btnPeriodToggle);
        layoutProAnalyticsLock = findViewById(R.id.layoutProAnalyticsLock);
        scrollAnalytics = findViewById(R.id.scrollAnalytics);
        viewModel.getAnalyticsData().observe(this, this::renderAnalyticsData);
        BillingManager billingManager = BillingManager.getInstance(getApplicationContext());
        billingManager.getIsProUser().observe(this, isPro -> {
            isProUser = Boolean.TRUE.equals(isPro);
            updatePeriodView();
        });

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
        findViewById(R.id.btnUnlockAnalytics)
                .setOnClickListener(v -> openProUpgrade());

        updatePeriodView();
    }

    private void updatePeriodView() {
        String period = periods[currentPeriodIndex];
        boolean periodAvailable = EntitlementsManager.hasAccess(
                featureForPeriod(period), isProUser, false);
        btnPeriodToggle.setText("Periodo: " + periodLabels[currentPeriodIndex]
                + (periodAvailable ? "  ↻" : "  🔒"));
        layoutProAnalyticsLock.setVisibility(periodAvailable ? View.GONE : View.VISIBLE);
        scrollAnalytics.setVisibility(periodAvailable ? View.VISIBLE : View.GONE);
        if (periodAvailable) {
            viewModel.setPeriod(period);
        }
    }

    private static EntitlementsManager.Feature featureForPeriod(String period) {
        switch (period) {
            case "DAY":
                return EntitlementsManager.Feature.DAY_ANALYTICS;
            case "WEEK":
                return EntitlementsManager.Feature.WEEK_ANALYTICS;
            case "MONTH":
                return EntitlementsManager.Feature.MONTH_ANALYTICS;
            case "YEAR":
                return EntitlementsManager.Feature.YEAR_ANALYTICS;
            default:
                throw new IllegalArgumentException("Unknown analytics period: " + period);
        }
    }

    private void openProUpgrade() {
        startActivity(new Intent(this, ProUpgradeActivity.class));
    }

    private void renderAnalyticsData(AnalyticsData data) {
        if (data == null) {
            return;
        }
        String unitSuffix = UnitConverter.UNIT_KG.equals(currentUnit) ? "kg" : "lb";
        tvSessionVolumeUnit.setText("VOLUMEN TOTAL POR SESIÓN • " + unitSuffix.toUpperCase(Locale.US) + " × reps");
        renderSessionVolumeChart(data.sessionVolumes, unitSuffix);
        renderExerciseProgress(data.exerciseProgress);
    }

    private void renderSessionVolumeChart(List<AnalyticsData.SessionVolume> volumes, String unitSuffix) {
        int labelColor = ContextCompat.getColor(this, R.color.pastel_gray);
        chartSessionVolume.setNoDataText("Se necesitan al menos dos sesiones para mostrar esta gráfica.");
        chartSessionVolume.setNoDataTextColor(labelColor);
        chartSessionVolume.setDescription(null);
        chartSessionVolume.setDrawGridBackground(false);
        chartSessionVolume.setDrawBorders(false);
        chartSessionVolume.setTouchEnabled(true);
        chartSessionVolume.setScaleEnabled(false);
        chartSessionVolume.setPinchZoom(false);
        chartSessionVolume.getAxisRight().setEnabled(false);
        chartSessionVolume.getAxisLeft().setTextColor(labelColor);
        chartSessionVolume.getAxisLeft().setTextSize(10f);
        chartSessionVolume.getAxisLeft().setDrawGridLines(false);
        chartSessionVolume.getAxisLeft().setValueFormatter(new ValueFormatter() {
            @Override
            public String getFormattedValue(float value) {
                return String.format(Locale.US, "%.0f", value);
            }
        });
        chartSessionVolume.getXAxis().setPosition(XAxis.XAxisPosition.BOTTOM);
        chartSessionVolume.getXAxis().setTextColor(labelColor);
        chartSessionVolume.getXAxis().setTextSize(9f);
        chartSessionVolume.getXAxis().setDrawGridLines(false);
        chartSessionVolume.getXAxis().setGranularity(1f);
        chartSessionVolume.getXAxis().setLabelCount(Math.max(1, Math.min(volumes.size(), 4)), false);
        chartSessionVolume.getXAxis().setValueFormatter(new ValueFormatter() {
            @Override
            public String getFormattedValue(float value) {
                int index = Math.round(value);
                return index >= 0 && index < volumes.size() ? volumes.get(index).date : "";
            }
        });
        chartSessionVolume.getLegend().setEnabled(false);
        chartSessionVolume.setExtraOffsets(8f, 4f, 8f, 8f);

        if (volumes.size() < 2) {
            chartSessionVolume.clear();
            chartSessionVolume.invalidate();
            return;
        }

        List<BarEntry> entries = new ArrayList<>();
        for (int i = 0; i < volumes.size(); i++) {
            double displayVolume = UnitConverter.fromStorageKg(volumes.get(i).volumeKg, currentUnit);
            entries.add(new BarEntry(i, (float) displayVolume));
        }
        BarDataSet dataSet = new BarDataSet(entries, "Volumen (" + unitSuffix + " × reps)");
        dataSet.setColor(ContextCompat.getColor(this, R.color.pastel_blue));
        dataSet.setValueTextColor(ContextCompat.getColor(this, R.color.text_white));
        dataSet.setValueTextSize(9f);
        dataSet.setValueFormatter(new ValueFormatter() {
            @Override
            public String getFormattedValue(float value) {
                return String.format(Locale.US, "%.0f", value);
            }
        });
        chartSessionVolume.setData(new BarData(dataSet));
        chartSessionVolume.setFitBars(true);
        chartSessionVolume.animateY(600);
        chartSessionVolume.invalidate();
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
                            viewModel.deleteExerciseRecords(item.exerciseName);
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

            TextView chartTitle = new TextView(this);
            chartTitle.setText("Peso máximo / 1RM estimado (" + unitSuffix + ")");
            chartTitle.setTextColor(ContextCompat.getColor(this, R.color.pastel_gray));
            chartTitle.setTextSize(12f);
            chartTitle.setPadding(0, dp(4), 0, dp(2));
            card.addView(chartTitle);
            card.addView(createExerciseProgressChart(item));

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

    private LineChart createExerciseProgressChart(ExerciseProgress progress) {
        LineChart chart = new LineChart(this);
        chart.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(190)));
        chart.setNoDataText("Se necesitan al menos dos sesiones para mostrar esta gráfica.");
        chart.setNoDataTextColor(ContextCompat.getColor(this, R.color.pastel_gray));
        chart.setDescription(null);
        chart.setDrawGridBackground(false);
        chart.setDrawBorders(false);
        chart.setTouchEnabled(true);
        chart.setScaleEnabled(false);
        chart.setPinchZoom(false);
        chart.getAxisRight().setEnabled(false);
        chart.getAxisLeft().setTextColor(ContextCompat.getColor(this, R.color.pastel_gray));
        chart.getAxisLeft().setTextSize(10f);
        chart.getAxisLeft().setDrawGridLines(false);
        chart.getAxisLeft().setValueFormatter(new ValueFormatter() {
            @Override
            public String getFormattedValue(float value) {
                return String.format(Locale.US, "%.0f", value);
            }
        });

        XAxis xAxis = chart.getXAxis();
        xAxis.setPosition(XAxis.XAxisPosition.BOTTOM);
        xAxis.setTextColor(ContextCompat.getColor(this, R.color.pastel_gray));
        xAxis.setTextSize(9f);
        xAxis.setDrawGridLines(false);
        xAxis.setGranularity(1f);
        xAxis.setLabelCount(Math.max(1, Math.min(progress.history.size(), 4)), false);
        xAxis.setAvoidFirstLastClipping(true);
        xAxis.setValueFormatter(new ValueFormatter() {
            @Override
            public String getFormattedValue(float value) {
                int index = Math.round(value);
                return index >= 0 && index < progress.history.size()
                        ? progress.history.get(index).date : "";
            }
        });

        Legend legend = chart.getLegend();
        legend.setEnabled(true);
        legend.setTextColor(ContextCompat.getColor(this, R.color.pastel_gray));
        legend.setTextSize(10f);
        legend.setForm(Legend.LegendForm.CIRCLE);
        chart.setExtraOffsets(8f, 4f, 8f, 8f);

        if (progress.history.size() < 2) {
            chart.clear();
            return chart;
        }

        List<Entry> maxWeightEntries = new ArrayList<>();
        List<Entry> estimated1RMEntries = new ArrayList<>();
        for (int i = 0; i < progress.history.size(); i++) {
            AnalyticsData.ProgressPoint point = progress.history.get(i);
            maxWeightEntries.add(new Entry(i, (float) UnitConverter.fromStorageKg(
                    point.maxWeightKg, currentUnit)));
            estimated1RMEntries.add(new Entry(i, (float) UnitConverter.fromStorageKg(
                    point.estimated1RMKg, currentUnit)));
        }

        LineDataSet maxWeightDataSet = new LineDataSet(maxWeightEntries, "Peso máximo");
        styleProgressLine(maxWeightDataSet, ContextCompat.getColor(this, R.color.pastel_blue));
        LineDataSet estimated1RMDataSet = new LineDataSet(estimated1RMEntries, "1RM estimado");
        styleProgressLine(estimated1RMDataSet, ContextCompat.getColor(this, R.color.positive_gain));
        chart.setData(new LineData(maxWeightDataSet, estimated1RMDataSet));
        chart.animateX(600);
        return chart;
    }

    private void styleProgressLine(LineDataSet dataSet, int color) {
        dataSet.setColor(color);
        dataSet.setLineWidth(2f);
        dataSet.setMode(LineDataSet.Mode.CUBIC_BEZIER);
        dataSet.setCubicIntensity(0.15f);
        dataSet.setDrawCircles(true);
        dataSet.setCircleRadius(3.5f);
        dataSet.setCircleColor(color);
        dataSet.setDrawCircleHole(false);
        dataSet.setDrawValues(false);
        dataSet.setHighlightEnabled(false);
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
                    viewModel.updateSet(setLog.id, kg, newR, setLog.setNumber);
                    Toast.makeText(this, "Serie actualizada", Toast.LENGTH_SHORT).show();
                }
            } catch (NumberFormatException ignored) {
            }
        });

        builder.setNeutralButton("Eliminar serie", (d, w) -> {
            UiHelper.vibrateSuccess(this);
            viewModel.deleteSet(setLog.id);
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