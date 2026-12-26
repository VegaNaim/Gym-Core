package com.gymcore.app.ui.analytics

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.MutableLiveData
import com.github.mikephil.charting.animation.Easing
import com.github.mikephil.charting.charts.LineChart
import com.github.mikephil.charting.components.Legend
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.components.YAxis
import com.github.mikephil.charting.data.Entry
import com.github.mikephil.charting.data.LineData
import com.github.mikephil.charting.data.LineDataSet
import com.github.mikephil.charting.formatter.ValueFormatter
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.gymcore.app.R
import com.gymcore.app.models.MuscleGroup
import com.gymcore.app.util.MuscleVolumeCalculator
import com.gymcore.app.utils.GymBottomSheetHelper
import com.gymcore.app.utils.UiHelper
import com.gymcore.app.utils.UnitConverter
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Interactive drill-down sheet shown when tapping any muscle on BodyMuscleMapView
 * or tapping a muscle bar in the effective-sets list. Hosted in Jetpack Compose
 * with MPAndroidChart LineChart embedded via AndroidView.
 */
class MuscleDetailBottomSheet : BottomSheetDialogFragment() {

    private val uiStateLiveData = MutableLiveData<MuscleDetailUiState>()

    override fun getTheme(): Int = R.style.ThemeOverlay_GymCore_BottomSheetDialog

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val context = requireContext()
        val args = arguments
        val group = MuscleGroup.fromKey(args?.getString(ARG_MUSCLE_KEY)) ?: MuscleGroup.CHEST
        val rawRangeLabel = args?.getString(ARG_RANGE_LABEL, "") ?: ""
        val rangeLabel = expandRangeLabel(rawRangeLabel)
        val weightUnit = args?.getString(ARG_WEIGHT_UNIT, UnitConverter.UNIT_KG) ?: UnitConverter.UNIT_KG
        val breakdown = deserializeBreakdown(group, args?.getString(ARG_BREAKDOWN_JSON))

        val unitSuffix = if (UnitConverter.UNIT_LB == weightUnit) "lb" else "kg"
        val exerciseItems = breakdown.exercises.map { ex ->
            var meta = getString(
                R.string.muscle_detail_exercise_meta,
                formatEffectiveSets(ex.effectiveSets),
                ex.workingSets
            )
            if (ex.bestEst1RmKg > 0.0) {
                val maxW = UnitConverter.fromStorageKg(ex.bestWeightKg, weightUnit)
                val bestRm = UnitConverter.fromStorageKg(ex.bestEst1RmKg, weightUnit)
                meta += "  ·  " + getString(
                    R.string.muscle_detail_exercise_strength,
                    String.format(Locale.US, "%.1f %s", maxW, unitSuffix),
                    String.format(Locale.US, "%.1f %s", bestRm, unitSuffix)
                )
            }
            MuscleExerciseItemUi(ex.exerciseName, ex.isPrimary, meta)
        }

        uiStateLiveData.value = MuscleDetailUiState(
            getString(group.labelRes),
            getString(R.string.muscle_detail_period_subtitle, rangeLabel),
            formatEffectiveSets(breakdown.totalEffectiveSets),
            formatEffectiveSets(breakdown.primaryEffectiveSets),
            formatEffectiveSets(breakdown.secondaryEffectiveSets),
            breakdown.totalEffectiveSets > 0.0,
            breakdown.history.size >= 2,
            exerciseItems
        )

        val composeView = MuscleDetailComposeHost.createComposeView(
            context,
            uiStateLiveData,
            { ctx -> createConfiguredEvolutionChart(ctx, breakdown.history, weightUnit) },
            object : MuscleDetailActions {
                override fun onClose() {
                    UiHelper.vibrateClick(requireContext())
                    dismiss()
                }
            }
        )
        return GymBottomSheetHelper.wrapComposeWithDragHandle(context, composeView)
    }

    override fun onStart() {
        super.onStart()
        GymBottomSheetHelper.configure(dialog, null)
    }

    private fun expandRangeLabel(raw: String): String {
        return when (raw.trim().uppercase(Locale.US)) {
            "7D" -> getString(R.string.analytics_period_full_7d)
            "30D" -> getString(R.string.analytics_period_full_30d)
            "3M" -> getString(R.string.analytics_period_full_3m)
            "1A", "1Y" -> getString(R.string.analytics_period_full_1y)
            "TODO", "ALL" -> getString(R.string.analytics_period_full_all)
            else -> raw
        }
    }

    private fun createConfiguredEvolutionChart(
        context: Context,
        history: List<MuscleVolumeCalculator.MuscleSessionPoint>,
        weightUnit: String
    ): LineChart {
        val chart = LineChart(context)
        val labelColor = ContextCompat.getColor(context, R.color.text_secondary)
        chart.description = null
        chart.setDrawGridBackground(false)
        chart.setDrawBorders(false)
        chart.setTouchEnabled(true)
        chart.isDragEnabled = false
        chart.setScaleEnabled(false)
        chart.setPinchZoom(false)
        chart.axisRight.isEnabled = false
        chart.axisLeft.apply {
            textColor = labelColor
            textSize = 10f
            setDrawGridLines(true)
            gridColor = ColorUtils.setAlphaComponent(labelColor, 38)
            axisMinimum = 0f
        }

        val fmt = SimpleDateFormat("dd/MM", Locale.getDefault())
        val labels = ArrayList<String>(history.size)
        val setEntries = ArrayList<Entry>(history.size)
        val strengthEntries = ArrayList<Entry>(history.size)
        var hasStrength = false

        for (i in history.indices) {
            val pt = history[i]
            labels.add(fmt.format(Date(pt.dateEpochMillis)))
            setEntries.add(Entry(i.toFloat(), pt.effectiveSets.toFloat()))
            if (pt.bestEst1RmKg > 0.0) {
                hasStrength = true
                strengthEntries.add(
                    Entry(i.toFloat(), UnitConverter.fromStorageKg(pt.bestEst1RmKg, weightUnit).toFloat())
                )
            }
        }

        chart.xAxis.apply {
            position = XAxis.XAxisPosition.BOTTOM
            textColor = labelColor
            textSize = 9.5f
            setDrawGridLines(false)
            granularity = 1f
            setAvoidFirstLastClipping(true)
            setLabelCount(max(2, min(labels.size, 5)), false)
            valueFormatter = object : ValueFormatter() {
                override fun getFormattedValue(value: Float): String {
                    val idx = value.roundToInt()
                    return if (idx in labels.indices) labels[idx] else ""
                }
            }
        }

        chart.legend.apply {
            isEnabled = true
            isWordWrapEnabled = true
            textColor = labelColor
            textSize = 10f
            form = Legend.LegendForm.CIRCLE
        }
        chart.setExtraOffsets(8f, 6f, 10f, 10f)

        val primaryColor = ContextCompat.getColor(context, R.color.accent_analytics)
        val setsDs = LineDataSet(setEntries, getString(R.string.muscle_detail_legend_sets)).apply {
            color = primaryColor
            lineWidth = 2.4f
            mode = LineDataSet.Mode.CUBIC_BEZIER
            cubicIntensity = 0.18f
            setDrawCircles(true)
            circleRadius = 3.5f
            setCircleColor(primaryColor)
            setDrawCircleHole(false)
            setDrawValues(false)
        }

        if (hasStrength && strengthEntries.size >= 2) {
            val strengthColor = ContextCompat.getColor(context, R.color.positive_gain)
            chart.axisRight.apply {
                isEnabled = true
                textColor = strengthColor
                textSize = 10f
                setDrawGridLines(false)
            }
            val unitSuffix = if (UnitConverter.UNIT_LB == weightUnit) "lb" else "kg"
            val rmDs = LineDataSet(
                strengthEntries,
                getString(R.string.muscle_detail_legend_1rm, unitSuffix)
            ).apply {
                axisDependency = YAxis.AxisDependency.RIGHT
                color = strengthColor
                lineWidth = 2.0f
                enableDashedLine(8f, 5f, 0f)
                setDrawCircles(true)
                circleRadius = 3f
                setCircleColor(strengthColor)
                setDrawCircleHole(false)
                setDrawValues(false)
            }
            chart.data = LineData(setsDs, rmDs)
        } else {
            chart.data = LineData(setsDs)
        }

        chart.animateX(450, Easing.EaseInOutCubic)
        chart.invalidate()
        return chart
    }

    companion object {
        private const val ARG_MUSCLE_KEY = "arg_muscle_key"
        private const val ARG_RANGE_LABEL = "arg_range_label"
        private const val ARG_WEIGHT_UNIT = "arg_weight_unit"
        private const val ARG_BREAKDOWN_JSON = "arg_breakdown_json"

        @JvmStatic
        fun newInstance(
            muscleGroup: MuscleGroup,
            rangeLabel: String,
            weightUnit: String,
            breakdown: MuscleVolumeCalculator.MuscleBreakdown?
        ): MuscleDetailBottomSheet = MuscleDetailBottomSheet().apply {
            arguments = Bundle().apply {
                putString(ARG_MUSCLE_KEY, muscleGroup.key)
                putString(ARG_RANGE_LABEL, rangeLabel)
                putString(ARG_WEIGHT_UNIT, weightUnit)
                putString(ARG_BREAKDOWN_JSON, serializeBreakdown(breakdown))
            }
        }

        @JvmStatic
        fun formatEffectiveSets(sets: Double): String {
            return if (abs(sets - Math.rint(sets)) < 0.001) {
                String.format(Locale.US, "%.0f", sets)
            } else {
                String.format(Locale.US, "%.1f", sets)
            }
        }

        private fun serializeBreakdown(b: MuscleVolumeCalculator.MuscleBreakdown?): String {
            val root = JSONObject()
            if (b == null) return root.toString()
            try {
                root.put("total", b.totalEffectiveSets)
                root.put("primary", b.primaryEffectiveSets)
                root.put("secondary", b.secondaryEffectiveSets)
                val exArr = JSONArray()
                for (ex in b.exercises) {
                    exArr.put(
                        JSONObject().apply {
                            put("name", ex.exerciseName)
                            put("primary", ex.isPrimary)
                            put("working", ex.workingSets)
                            put("eff", ex.effectiveSets)
                            put("bestW", ex.bestWeightKg)
                            put("best1Rm", ex.bestEst1RmKg)
                        }
                    )
                }
                root.put("exercises", exArr)

                val histArr = JSONArray()
                for (pt in b.history) {
                    histArr.put(
                        JSONObject().apply {
                            put("ts", pt.dateEpochMillis)
                            put("eff", pt.effectiveSets)
                            put("vol", pt.volumeKg)
                            put("rm", pt.bestEst1RmKg)
                        }
                    )
                }
                root.put("history", histArr)
            } catch (_: JSONException) {
            }
            return root.toString()
        }

        private fun deserializeBreakdown(
            group: MuscleGroup,
            json: String?
        ): MuscleVolumeCalculator.MuscleBreakdown {
            val exercises = mutableListOf<MuscleVolumeCalculator.ExerciseContribution>()
            val history = mutableListOf<MuscleVolumeCalculator.MuscleSessionPoint>()
            var total = 0.0
            var primary = 0.0
            var secondary = 0.0
            if (!json.isNullOrBlank()) {
                try {
                    val root = JSONObject(json)
                    total = root.optDouble("total", 0.0)
                    primary = root.optDouble("primary", 0.0)
                    secondary = root.optDouble("secondary", 0.0)
                    val exArr = root.optJSONArray("exercises")
                    if (exArr != null) {
                        for (i in 0 until exArr.length()) {
                            val o = exArr.optJSONObject(i) ?: continue
                            exercises.add(
                                MuscleVolumeCalculator.ExerciseContribution(
                                    o.optString("name", ""),
                                    o.optBoolean("primary", true),
                                    o.optInt("working", 0),
                                    o.optDouble("eff", 0.0),
                                    o.optDouble("bestW", 0.0),
                                    o.optDouble("best1Rm", 0.0)
                                )
                            )
                        }
                    }
                    val histArr = root.optJSONArray("history")
                    if (histArr != null) {
                        for (i in 0 until histArr.length()) {
                            val o = histArr.optJSONObject(i) ?: continue
                            history.add(
                                MuscleVolumeCalculator.MuscleSessionPoint(
                                    o.optLong("ts", 0L),
                                    o.optDouble("eff", 0.0),
                                    o.optDouble("vol", 0.0),
                                    o.optDouble("rm", 0.0)
                                )
                            )
                        }
                    }
                } catch (_: JSONException) {
                }
            }
            return MuscleVolumeCalculator.MuscleBreakdown(
                group, total, primary, secondary, exercises, history
            )
        }
    }
}
