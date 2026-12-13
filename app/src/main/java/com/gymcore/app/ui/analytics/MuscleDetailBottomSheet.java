package com.gymcore.app.ui.analytics;

import android.content.Context;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.github.mikephil.charting.animation.Easing;
import com.github.mikephil.charting.charts.LineChart;
import com.github.mikephil.charting.components.Legend;
import com.github.mikephil.charting.components.XAxis;
import com.github.mikephil.charting.data.Entry;
import com.github.mikephil.charting.data.LineData;
import com.github.mikephil.charting.data.LineDataSet;
import com.github.mikephil.charting.formatter.ValueFormatter;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.button.MaterialButton;
import com.gymcore.app.R;
import com.gymcore.app.models.MuscleGroup;
import com.gymcore.app.util.MuscleVolumeCalculator;
import com.gymcore.app.utils.HapticFeedbackHelper;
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
 * Interactive drill-down sheet shown when tapping any muscle on {@link com.gymcore.app.ui.view.BodyMuscleMapView}
 * or tapping a muscle bar in the effective-sets chart. Displays effective sets breakdown,
 * session-by-session progression chart, and exercises contributing to that muscle group.
 */
public class MuscleDetailBottomSheet extends BottomSheetDialogFragment {

    private static final String ARG_MUSCLE_KEY = "arg_muscle_key";
    private static final String ARG_RANGE_LABEL = "arg_range_label";
    private static final String ARG_WEIGHT_UNIT = "arg_weight_unit";
    private static final String ARG_BREAKDOWN_JSON = "arg_breakdown_json";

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
        return inflater.inflate(R.layout.bottom_sheet_muscle_detail, container, false);
    }

    @Override
    public void onStart() {
        super.onStart();
        if (getDialog() instanceof BottomSheetDialog) {
            BottomSheetDialog dialog = (BottomSheetDialog) getDialog();
            View sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (sheet != null) {
                BottomSheetBehavior<View> behavior = BottomSheetBehavior.from(sheet);
                behavior.setSkipCollapsed(true);
                behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
            }
        }
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        Context context = requireContext();

        View inner = view.findViewById(R.id.layoutMuscleDetailInner);
        if (inner != null) {
            final int baseBottom = inner.getPaddingBottom();
            ViewCompat.setOnApplyWindowInsetsListener(inner, (v, windowInsets) -> {
                Insets navInsets = windowInsets.getInsets(WindowInsetsCompat.Type.navigationBars());
                v.setPadding(v.getPaddingLeft(), v.getPaddingTop(),
                        v.getPaddingRight(), baseBottom + navInsets.bottom);
                return windowInsets;
            });
        }

        Bundle args = getArguments();
        MuscleGroup group = MuscleGroup.fromKey(args != null ? args.getString(ARG_MUSCLE_KEY) : null);
        if (group == null) {
            group = MuscleGroup.CHEST;
        }
        String rangeLabel = args != null ? args.getString(ARG_RANGE_LABEL, "") : "";
        String weightUnit = args != null ? args.getString(ARG_WEIGHT_UNIT, UnitConverter.UNIT_KG) : UnitConverter.UNIT_KG;
        MuscleVolumeCalculator.MuscleBreakdown breakdown = deserializeBreakdown(
                group, args != null ? args.getString(ARG_BREAKDOWN_JSON) : null);

        TextView tvTitle = view.findViewById(R.id.tvMuscleDetailTitle);
        TextView tvPeriod = view.findViewById(R.id.tvMuscleDetailPeriod);
        LinearLayout layoutSummary = view.findViewById(R.id.layoutMuscleDetailSummary);
        TextView tvEmpty = view.findViewById(R.id.tvMuscleDetailEmpty);
        TextView tvChartTitle = view.findViewById(R.id.tvMuscleDetailChartTitle);
        LineChart chartEvolution = view.findViewById(R.id.chartMuscleEvolution);
        TextView tvChartHint = view.findViewById(R.id.tvMuscleDetailChartHint);
        TextView tvExercisesHeader = view.findViewById(R.id.tvMuscleDetailExercisesHeader);
        LinearLayout layoutExercises = view.findViewById(R.id.layoutMuscleDetailExercises);
        MaterialButton btnClose = view.findViewById(R.id.btnCloseMuscleDetail);

        tvTitle.setText(group.labelRes);
        tvPeriod.setText(getString(R.string.muscle_detail_period_subtitle, rangeLabel));

        // Summary KPI strip: Total effective, Primary, Secondary
        layoutSummary.removeAllViews();
        layoutSummary.addView(createKpiBox(context,
                getString(R.string.muscle_detail_kpi_total),
                formatEffectiveSets(breakdown.totalEffectiveSets),
                R.color.accent_analytics, true));
        layoutSummary.addView(createKpiBox(context,
                getString(R.string.muscle_detail_kpi_primary),
                formatEffectiveSets(breakdown.primaryEffectiveSets),
                R.color.text_primary, true));
        layoutSummary.addView(createKpiBox(context,
                getString(R.string.muscle_detail_kpi_secondary),
                formatEffectiveSets(breakdown.secondaryEffectiveSets),
                R.color.text_secondary, false));

        if (breakdown.totalEffectiveSets <= 0.0) {
            tvEmpty.setVisibility(View.VISIBLE);
            tvChartTitle.setVisibility(View.GONE);
            chartEvolution.setVisibility(View.GONE);
            tvChartHint.setVisibility(View.GONE);
            tvExercisesHeader.setVisibility(View.GONE);
        } else {
            tvEmpty.setVisibility(View.GONE);
            renderEvolutionChart(context, chartEvolution, tvChartTitle, tvChartHint,
                    breakdown.history, weightUnit);
            renderExerciseList(context, layoutExercises, tvExercisesHeader,
                    breakdown.exercises, weightUnit);
        }

        UiHelper.attachPressAnimation(btnClose);
        btnClose.setOnClickListener(v -> {
            UiHelper.vibrateClick(context);
            dismiss();
        });
        HapticFeedbackHelper.enableGlobalTouchHaptics(view);
    }

    private void renderEvolutionChart(@NonNull Context context,
                                      @NonNull LineChart chart,
                                      @NonNull TextView tvChartTitle,
                                      @NonNull TextView tvChartHint,
                                      @NonNull List<MuscleVolumeCalculator.MuscleSessionPoint> history,
                                      @NonNull String weightUnit) {
        tvChartTitle.setVisibility(View.VISIBLE);
        if (history.size() < 2) {
            chart.setVisibility(View.GONE);
            tvChartHint.setVisibility(View.VISIBLE);
            return;
        }
        chart.setVisibility(View.VISIBLE);
        tvChartHint.setVisibility(View.GONE);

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
            // Show best 1RM on right axis so scale stays readable alongside effective sets
            chart.getAxisRight().setEnabled(true);
            chart.getAxisRight().setTextColor(ContextCompat.getColor(context, R.color.positive_gain));
            chart.getAxisRight().setTextSize(10f);
            chart.getAxisRight().setDrawGridLines(false);
            String unitSuffix = UnitConverter.UNIT_LB.equals(weightUnit) ? "lb" : "kg";
            int strengthColor = ContextCompat.getColor(context, R.color.positive_gain);
            LineDataSet rmDs = new LineDataSet(strengthEntries,
                    getString(R.string.muscle_detail_legend_1rm, unitSuffix));
            rmDs.setAxisDependency(com.github.mikephil.charting.components.YAxis.AxisDependency.RIGHT);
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
    }

    private void renderExerciseList(@NonNull Context context,
                                    @NonNull LinearLayout container,
                                    @NonNull TextView header,
                                    @NonNull List<MuscleVolumeCalculator.ExerciseContribution> exercises,
                                    @NonNull String weightUnit) {
        container.removeAllViews();
        if (exercises.isEmpty()) {
            header.setVisibility(View.GONE);
            return;
        }
        header.setVisibility(View.VISIBLE);
        String unitSuffix = UnitConverter.UNIT_LB.equals(weightUnit) ? "lb" : "kg";

        for (MuscleVolumeCalculator.ExerciseContribution ex : exercises) {
            LinearLayout card = new LinearLayout(context);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
            card.setPadding(dp(14), dp(12), dp(14), dp(12));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, 0, dp(8));
            card.setLayoutParams(lp);

            LinearLayout top = new LinearLayout(context);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);

            TextView tvName = new TextView(context);
            tvName.setText(ex.exerciseName);
            tvName.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
            tvName.setTextSize(14f);
            tvName.setTypeface(tvName.getTypeface(), Typeface.BOLD);
            tvName.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView tvRole = new TextView(context);
            tvRole.setText(ex.isPrimary
                    ? R.string.muscle_detail_role_primary
                    : R.string.muscle_detail_role_secondary);
            tvRole.setTextColor(ContextCompat.getColor(context,
                    ex.isPrimary ? R.color.accent_analytics : R.color.text_muted));
            tvRole.setTextSize(11.5f);
            tvRole.setTypeface(tvRole.getTypeface(), Typeface.BOLD);

            top.addView(tvName);
            top.addView(tvRole);
            card.addView(top);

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
            TextView tvMeta = new TextView(context);
            tvMeta.setText(meta);
            tvMeta.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
            tvMeta.setTextSize(12.5f);
            tvMeta.setLineSpacing(0f, 1.15f);
            tvMeta.setPadding(0, dp(4), 0, 0);
            card.addView(tvMeta);

            container.addView(card);
        }
    }

    private LinearLayout createKpiBox(@NonNull Context context, @NonNull String label,
                                      @NonNull String value, int valueColorRes, boolean addEndMargin) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
        box.setPadding(dp(8), dp(10), dp(8), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (addEndMargin) {
            lp.setMargins(0, 0, dp(6), 0);
        }
        box.setLayoutParams(lp);

        TextView tvLbl = new TextView(context);
        tvLbl.setText(label);
        tvLbl.setGravity(Gravity.CENTER);
        tvLbl.setMaxLines(1);
        tvLbl.setTextSize(11f);
        tvLbl.setTextColor(ContextCompat.getColor(context, R.color.text_muted));

        TextView tvVal = new TextView(context);
        tvVal.setText(value);
        tvVal.setGravity(Gravity.CENTER);
        tvVal.setMaxLines(1);
        tvVal.setTextSize(15f);
        tvVal.setTypeface(tvVal.getTypeface(), Typeface.BOLD);
        tvVal.setTextColor(ContextCompat.getColor(context, valueColorRes));
        tvVal.setPadding(0, dp(2), 0, 0);

        box.addView(tvLbl);
        box.addView(tvVal);
        return box;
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

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
