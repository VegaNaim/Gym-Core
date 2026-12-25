package com.gymcore.app.ui.analytics;

import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.lifecycle.MutableLiveData;

import com.github.mikephil.charting.animation.Easing;
import com.github.mikephil.charting.charts.LineChart;
import com.github.mikephil.charting.components.Legend;
import com.github.mikephil.charting.components.XAxis;
import com.github.mikephil.charting.components.YAxis;
import com.github.mikephil.charting.data.Entry;
import com.github.mikephil.charting.data.LineData;
import com.github.mikephil.charting.data.LineDataSet;
import com.github.mikephil.charting.formatter.ValueFormatter;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.gymcore.app.R;
import com.gymcore.app.models.MuscleGroup;
import com.gymcore.app.util.MuscleVolumeCalculator;
import com.gymcore.app.utils.DialogInsetsHelper;
import com.gymcore.app.utils.GymBottomSheetHelper;
import com.gymcore.app.utils.UiHelper;
import com.gymcore.app.utils.UnitConverter;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Interactive drill-down sheet shown when tapping any muscle on BodyMuscleMapView
 * or tapping a muscle bar in the effective-sets list. Hosted in Jetpack Compose
 * with MPAndroidChart LineChart embedded via AndroidView.
 */
public class MuscleDetailBottomSheet extends BottomSheetDialogFragment {

    private static final String ARG_MUSCLE_KEY = "arg_muscle_key";
    private static final String ARG_RANGE_LABEL = "arg_range_label";
    private static final String ARG_WEIGHT_UNIT = "arg_weight_unit";
    private static final String ARG_BREAKDOWN_JSON = "arg_breakdown_json";

    private final MutableLiveData<MuscleDetailUiState> uiStateLiveData = new MutableLiveData<>();

    public static MuscleDetailBottomSheet newInstance(@NonNull MuscleGroup muscleGroup,
                                                      @NonNull String rangeLabel,
                                                      @NonNull String weightUnit,
                                                      @Nullable MuscleVolumeCalculator.MuscleBreakdown breakdown) {
        MuscleDetailBottomSheet sheet = new MuscleDetailBottomSheet();
        Bundle args = new Bundle();
        args.putString(ARG_MUSCLE_KEY, muscleGroup.key);
        args.putString(ARG_RANGE_LABEL, rangeLabel);
        args.putString(ARG_WEIGHT_UNIT, weightUnit);
        args.putString(ARG_BREAKDOWN_JSON, serializeBreakdown(breakdown));
        sheet.setArguments(args);
        return sheet;
    }

    @Override
    public int getTheme() {
        return R.style.ThemeOverlay_GymCore_BottomSheetDialog;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        Context context = requireContext();
        Bundle args = getArguments();
        MuscleGroup group = MuscleGroup.fromKey(args != null ? args.getString(ARG_MUSCLE_KEY) : null);
        if (group == null) {
            group = MuscleGroup.CHEST;
        }
        String rangeLabel = args != null ? args.getString(ARG_RANGE_LABEL, "") : "";
        String weightUnit = args != null
                ? args.getString(ARG_WEIGHT_UNIT, UnitConverter.UNIT_KG) : UnitConverter.UNIT_KG;
        MuscleVolumeCalculator.MuscleBreakdown breakdown = deserializeBreakdown(
                group, args != null ? args.getString(ARG_BREAKDOWN_JSON) : null);

        String unitSuffix = UnitConverter.UNIT_LB.equals(weightUnit) ? "lb" : "kg";
        List<MuscleExerciseItemUi> exerciseItems = new ArrayList<>(breakdown.exercises.size());
        for (MuscleVolumeCalculator.ExerciseContribution ex : breakdown.exercises) {
            String meta = getString(R.string.muscle_detail_exercise_meta,
                    formatEffectiveSets(ex.effectiveSets),
                    ex.workingSets);
            if (ex.bestEst1RmKg > 0.0) {
                double maxW = UnitConverter.fromStorageKg(ex.bestWeightKg, weightUnit);
                double bestRm = UnitConverter.fromStorageKg(ex.bestEst1RmKg, weightUnit);
                meta += "  ·  " + getString(R.string.muscle_detail_exercise_strength,
                        String.format(Locale.US, "%.1f %s", maxW, unitSuffix),
                        String.format(Locale.US, "%.1f %s", bestRm, unitSuffix));
            }
            exerciseItems.add(new MuscleExerciseItemUi(ex.exerciseName, ex.isPrimary, meta));
        }

        uiStateLiveData.setValue(new MuscleDetailUiState(
                getString(group.labelRes),
                getString(R.string.muscle_detail_period_subtitle, rangeLabel),
                formatEffectiveSets(breakdown.totalEffectiveSets),
                formatEffectiveSets(breakdown.primaryEffectiveSets),
                formatEffectiveSets(breakdown.secondaryEffectiveSets),
                breakdown.totalEffectiveSets > 0.0,
                breakdown.history.size() >= 2,
                exerciseItems
        ));

        View composeView = MuscleDetailComposeHost.createComposeView(
                context,
                uiStateLiveData,
                ctx -> createConfiguredEvolutionChart(ctx, breakdown.history, weightUnit),
                () -> {
                    UiHelper.vibrateClick(requireContext());
                    dismiss();
                }
        );
        return GymBottomSheetHelper.wrapComposeWithDragHandle(context, composeView);
    }

    @Override
    public void onStart() {
        super.onStart();
        GymBottomSheetHelper.configure(getDialog(), null);
    }

    private LineChart createConfiguredEvolutionChart(
            @NonNull Context context,
            @NonNull List<MuscleVolumeCalculator.MuscleSessionPoint> history,
            @NonNull String weightUnit) {
        LineChart chart = new LineChart(context);
        int labelColor = ContextCompat.getColor(context, R.color.text_secondary);
        chart.setDescription(null);
        chart.setDrawGridBackground(false);
        chart.setDrawBorders(false);
        chart.setTouchEnabled(true);
        chart.setDragEnabled(false);
        chart.setScaleEnabled(false);
        chart.setPinchZoom(false);
        chart.getAxisRight().setEnabled(false);
        chart.getAxisLeft().setTextColor(labelColor);
        chart.getAxisLeft().setTextSize(10f);
        chart.getAxisLeft().setDrawGridLines(true);
        chart.getAxisLeft().setGridColor(ColorUtils.setAlphaComponent(labelColor, 38));
        chart.getAxisLeft().setAxisMinimum(0f);

        SimpleDateFormat fmt = new SimpleDateFormat("dd/MM", Locale.getDefault());
        List<String> labels = new ArrayList<>(history.size());
        List<Entry> setEntries = new ArrayList<>(history.size());
        List<Entry> strengthEntries = new ArrayList<>(history.size());
        boolean hasStrength = false;

        for (int i = 0; i < history.size(); i++) {
            MuscleVolumeCalculator.MuscleSessionPoint pt = history.get(i);
            labels.add(fmt.format(new Date(pt.dateEpochMillis)));
            setEntries.add(new Entry(i, (float) pt.effectiveSets));
            if (pt.bestEst1RmKg > 0.0) {
                hasStrength = true;
                strengthEntries.add(new Entry(i,
                        (float) UnitConverter.fromStorageKg(pt.bestEst1RmKg, weightUnit)));
            }
        }

        XAxis xAxis = chart.getXAxis();
        xAxis.setPosition(XAxis.XAxisPosition.BOTTOM);
        xAxis.setTextColor(labelColor);
        xAxis.setTextSize(9.5f);
        xAxis.setDrawGridLines(false);
        xAxis.setGranularity(1f);
        xAxis.setAvoidFirstLastClipping(true);
        xAxis.setLabelCount(Math.max(2, Math.min(labels.size(), 5)), false);
        xAxis.setValueFormatter(new ValueFormatter() {
            @Override
            public String getFormattedValue(float value) {
                int idx = Math.round(value);
                return idx >= 0 && idx < labels.size() ? labels.get(idx) : "";
            }
        });

        Legend legend = chart.getLegend();
        legend.setEnabled(true);
        legend.setWordWrapEnabled(true);
        legend.setTextColor(labelColor);
        legend.setTextSize(10f);
        legend.setForm(Legend.LegendForm.CIRCLE);
        chart.setExtraOffsets(8f, 6f, 10f, 10f);

        int primaryColor = ContextCompat.getColor(context, R.color.accent_analytics);
        LineDataSet setsDs = new LineDataSet(setEntries,
                getString(R.string.muscle_detail_legend_sets));
        setsDs.setColor(primaryColor);
        setsDs.setLineWidth(2.4f);
        setsDs.setMode(LineDataSet.Mode.CUBIC_BEZIER);
        setsDs.setCubicIntensity(0.18f);
        setsDs.setDrawCircles(true);
        setsDs.setCircleRadius(3.5f);
        setsDs.setCircleColor(primaryColor);
        setsDs.setDrawCircleHole(false);
        setsDs.setDrawValues(false);

        if (hasStrength && strengthEntries.size() >= 2) {
            chart.getAxisRight().setEnabled(true);
            chart.getAxisRight().setTextColor(ContextCompat.getColor(context, R.color.positive_gain));
            chart.getAxisRight().setTextSize(10f);
            chart.getAxisRight().setDrawGridLines(false);
            String unitSuffix = UnitConverter.UNIT_LB.equals(weightUnit) ? "lb" : "kg";
            int strengthColor = ContextCompat.getColor(context, R.color.positive_gain);
            LineDataSet rmDs = new LineDataSet(strengthEntries,
                    getString(R.string.muscle_detail_legend_1rm, unitSuffix));
            rmDs.setAxisDependency(YAxis.AxisDependency.RIGHT);
            rmDs.setColor(strengthColor);
            rmDs.setLineWidth(2.0f);
            rmDs.enableDashedLine(8f, 5f, 0f);
            rmDs.setDrawCircles(true);
            rmDs.setCircleRadius(3f);
            rmDs.setCircleColor(strengthColor);
            rmDs.setDrawCircleHole(false);
            rmDs.setDrawValues(false);
            chart.setData(new LineData(setsDs, rmDs));
        } else {
            chart.setData(new LineData(setsDs));
        }

        chart.animateX(450, Easing.EaseInOutCubic);
        chart.invalidate();
        return chart;
    }

    @NonNull
    public static String formatEffectiveSets(double sets) {
        if (Math.abs(sets - Math.rint(sets)) < 0.001) {
            return String.format(Locale.US, "%.0f", sets);
        }
        return String.format(Locale.US, "%.1f", sets);
    }

    @NonNull
    private static String serializeBreakdown(@Nullable MuscleVolumeCalculator.MuscleBreakdown b) {
        JSONObject root = new JSONObject();
        if (b == null) {
            return root.toString();
        }
        try {
            root.put("total", b.totalEffectiveSets);
            root.put("primary", b.primaryEffectiveSets);
            root.put("secondary", b.secondaryEffectiveSets);
            JSONArray exArr = new JSONArray();
            for (MuscleVolumeCalculator.ExerciseContribution ex : b.exercises) {
                JSONObject o = new JSONObject();
                o.put("name", ex.exerciseName);
                o.put("primary", ex.isPrimary);
                o.put("working", ex.workingSets);
                o.put("eff", ex.effectiveSets);
                o.put("bestW", ex.bestWeightKg);
                o.put("best1Rm", ex.bestEst1RmKg);
                exArr.put(o);
            }
            root.put("exercises", exArr);

            JSONArray histArr = new JSONArray();
            for (MuscleVolumeCalculator.MuscleSessionPoint pt : b.history) {
                JSONObject o = new JSONObject();
                o.put("ts", pt.dateEpochMillis);
                o.put("eff", pt.effectiveSets);
                o.put("vol", pt.volumeKg);
                o.put("rm", pt.bestEst1RmKg);
                histArr.put(o);
            }
            root.put("history", histArr);
        } catch (JSONException ignored) {
        }
        return root.toString();
    }

    @NonNull
    private static MuscleVolumeCalculator.MuscleBreakdown deserializeBreakdown(
            @NonNull MuscleGroup group, @Nullable String json) {
        List<MuscleVolumeCalculator.ExerciseContribution> exercises = new ArrayList<>();
        List<MuscleVolumeCalculator.MuscleSessionPoint> history = new ArrayList<>();
        double total = 0.0;
        double primary = 0.0;
        double secondary = 0.0;
        if (json != null && !json.trim().isEmpty()) {
            try {
                JSONObject root = new JSONObject(json);
                total = root.optDouble("total", 0.0);
                primary = root.optDouble("primary", 0.0);
                secondary = root.optDouble("secondary", 0.0);
                JSONArray exArr = root.optJSONArray("exercises");
                if (exArr != null) {
                    for (int i = 0; i < exArr.length(); i++) {
                        JSONObject o = exArr.optJSONObject(i);
                        if (o == null) continue;
                        exercises.add(new MuscleVolumeCalculator.ExerciseContribution(
                                o.optString("name", ""),
                                o.optBoolean("primary", true),
                                o.optInt("working", 0),
                                o.optDouble("eff", 0.0),
                                o.optDouble("bestW", 0.0),
                                o.optDouble("best1Rm", 0.0)
                        ));
                    }
                }
                JSONArray histArr = root.optJSONArray("history");
                if (histArr != null) {
                    for (int i = 0; i < histArr.length(); i++) {
                        JSONObject o = histArr.optJSONObject(i);
                        if (o == null) continue;
                        history.add(new MuscleVolumeCalculator.MuscleSessionPoint(
                                o.optLong("ts", 0L),
                                o.optDouble("eff", 0.0),
                                o.optDouble("vol", 0.0),
                                o.optDouble("rm", 0.0)
                        ));
                    }
                }
            } catch (JSONException ignored) {
            }
        }
        return new MuscleVolumeCalculator.MuscleBreakdown(
                group, total, primary, secondary, exercises, history);
    }
}
