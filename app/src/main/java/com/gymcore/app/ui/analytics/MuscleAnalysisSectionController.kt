package com.gymcore.app.ui.analytics

import android.app.AlertDialog
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.fragment.app.FragmentManager
import com.github.mikephil.charting.charts.RadarChart
import com.github.mikephil.charting.data.RadarData
import com.github.mikephil.charting.data.RadarDataSet
import com.github.mikephil.charting.data.RadarEntry
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter
import com.google.android.material.button.MaterialButton
import com.gymcore.app.R
import com.gymcore.app.data.local.SetLogEntity
import com.gymcore.app.data.local.WorkoutSessionEntity
import com.gymcore.app.models.MuscleGroup
import com.gymcore.app.ui.view.BodyMuscleMapView
import com.gymcore.app.ui.workout.CustomExerciseMusclePickerDialog
import com.gymcore.app.util.CustomExerciseMuscleStore
import com.gymcore.app.util.ExerciseCatalogMatcher
import com.gymcore.app.util.MuscleVolumeCalculator
import com.gymcore.app.utils.UiHelper
import com.gymcore.app.utils.UnitConverter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Self-contained UI controller for the "Músculos trabajados" section inside AnalyticsFragment.
 */
class MuscleAnalysisSectionController @JvmOverloads constructor(
    private val context: Context,
    private val fragmentManager: FragmentManager,
    sectionRoot: View,
    private val onGoToWorkout: Runnable? = null
) {
    private val layoutRangeChips: LinearLayout = sectionRoot.findViewById(R.id.layoutMuscleRangeChips)
    private val btnModeMap: MaterialButton? = sectionRoot.findViewById(R.id.btnMuscleModeMap)
    private val btnModeRadar: MaterialButton? = sectionRoot.findViewById(R.id.btnMuscleModeRadar)
    private val layoutContentSplit: LinearLayout? = sectionRoot.findViewById(R.id.layoutMuscleContentSplit)
    private val frameMapWrapper: View? = sectionRoot.findViewById(R.id.frameMuscleMapWrapper)
    private val bodyMuscleMapView: BodyMuscleMapView = sectionRoot.findViewById(R.id.viewBodyMuscleMap)
    private val btnExpandMap: MaterialButton? = sectionRoot.findViewById(R.id.btnExpandMuscleMap)
    private val layoutRadarContainer: View? = sectionRoot.findViewById(R.id.layoutMuscleRadarContainer)
    private val radarChart: RadarChart? = sectionRoot.findViewById(R.id.chartMuscleRadar)
    private val layoutMuscleRankedList: LinearLayout? = sectionRoot.findViewById(R.id.layoutMuscleRankedList)
    private val layoutMuscleEmpty: View? = sectionRoot.findViewById(R.id.layoutMuscleAnalysisEmpty)
    private val btnEmptyGoWorkout: MaterialButton? = sectionRoot.findViewById(R.id.btnMuscleEmptyGoWorkout)
    private val btnEmptyShowAll: MaterialButton? = sectionRoot.findViewById(R.id.btnMuscleEmptyShowAll)
    private val layoutUnmappedBanner: LinearLayout = sectionRoot.findViewById(R.id.layoutMuscleUnmappedBanner)
    private val layoutUnmappedChips: LinearLayout = sectionRoot.findViewById(R.id.layoutMuscleUnmappedChips)

    private var sessions: List<WorkoutSessionEntity> = emptyList()
    private var setLogs: List<SetLogEntity> = emptyList()
    private var selectedRange = MuscleVolumeCalculator.TimeRange.DAYS_30
    private var showRadarMode = false
    private var currentReport: MuscleVolumeCalculator.MuscleVolumeReport? = null
    private var currentRadarComparison: MuscleVolumeCalculator.RadarComparison? = null

    init {
        btnModeMap?.let { btn ->
            UiHelper.attachPressAnimation(btn)
            btn.setOnClickListener {
                UiHelper.vibrateClick(context)
                showRadarMode = false
                updateModeToggleUi()
            }
        }
        btnModeRadar?.let { btn ->
            UiHelper.attachPressAnimation(btn)
            btn.setOnClickListener {
                UiHelper.vibrateClick(context)
                showRadarMode = true
                updateModeToggleUi()
                renderRadarChart()
            }
        }
        btnExpandMap?.let { btn ->
            UiHelper.attachPressAnimation(btn)
            btn.setOnClickListener {
                UiHelper.vibrateClick(context)
                showExpandedMuscleMapDialog()
            }
        }
        btnEmptyGoWorkout?.let { btn ->
            UiHelper.attachPressAnimation(btn)
            btn.setOnClickListener {
                UiHelper.vibrateClick(context)
                onGoToWorkout?.run()
            }
        }
        btnEmptyShowAll?.let { btn ->
            UiHelper.attachPressAnimation(btn)
            btn.setOnClickListener {
                UiHelper.vibrateClick(context)
                selectedRange = MuscleVolumeCalculator.TimeRange.ALL
                renderRangeChips()
                recomputeAndRender()
            }
        }

        bodyMuscleMapView.setOnMuscleSelectedListener { group -> openMuscleDetail(group) }

        configureRadarChartStyle()
        updateModeToggleUi()
        renderRangeChips()
        recomputeAndRender()
    }

    private fun updateModeToggleUi() {
        styleModePill(btnModeMap, !showRadarMode)
        styleModePill(btnModeRadar, showRadarMode)
        frameMapWrapper?.visibility = if (showRadarMode) View.GONE else View.VISIBLE
        layoutRadarContainer?.visibility = if (showRadarMode) View.VISIBLE else View.GONE
    }

    private fun styleModePill(btn: MaterialButton?, active: Boolean) {
        if (btn == null) return
        if (active) {
            btn.backgroundTintList = ContextCompat.getColorStateList(context, R.color.accent_analytics)
            btn.setTextColor(ContextCompat.getColor(context, R.color.bg_dark))
            btn.strokeWidth = 0
        } else {
            btn.backgroundTintList = ContextCompat.getColorStateList(context, R.color.btn_secondary_bg)
            btn.setTextColor(ContextCompat.getColor(context, R.color.btn_secondary_text))
            btn.setStrokeColorResource(R.color.btn_secondary_stroke)
            btn.strokeWidth = dp(1)
        }
    }

    private fun applyResponsiveSplitLayout() {
        val split = layoutContentSplit ?: return
        val mapWrap = frameMapWrapper ?: return
        val rankedList = layoutMuscleRankedList ?: return
        split.orientation = LinearLayout.VERTICAL
        mapWrap.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        rankedList.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            setMargins(0, dp(10), 0, 0)
        }
    }

    private fun configureRadarChartStyle() {
        val chart = radarChart ?: return
        val border = ColorUtils.setAlphaComponent(
            ContextCompat.getColor(context, R.color.border_subtle), 190
        )
        val textSecondary = ContextCompat.getColor(context, R.color.text_secondary)

        chart.description.isEnabled = false
        chart.legend.isEnabled = false
        chart.isRotationEnabled = false
        chart.isHighlightPerTapEnabled = false
        chart.webLineWidth = 1f
        chart.webColor = border
        chart.webLineWidthInner = 0.8f
        chart.webColorInner = border
        chart.webAlpha = 210
        chart.setExtraOffsets(24f, 16f, 24f, 16f)

        chart.xAxis.apply {
            textSize = 10f
            textColor = textSecondary
            yOffset = 0f
            xOffset = 0f
            valueFormatter = IndexAxisValueFormatter(
                arrayOf(
                    context.getString(R.string.muscle_radar_back),
                    context.getString(R.string.muscle_radar_chest),
                    context.getString(R.string.muscle_radar_core),
                    context.getString(R.string.muscle_radar_shoulders),
                    context.getString(R.string.muscle_radar_neck),
                    context.getString(R.string.muscle_radar_arms),
                    context.getString(R.string.muscle_radar_forearms),
                    context.getString(R.string.muscle_radar_glutes),
                    context.getString(R.string.muscle_radar_legs),
                    context.getString(R.string.muscle_radar_calves)
                )
            )
        }

        chart.yAxis.apply {
            setLabelCount(4, true)
            axisMinimum = 0f
            setDrawLabels(false)
        }
    }

    private fun renderRadarChart() {
        val chart = radarChart ?: return
        val comparison = currentRadarComparison ?: return
        val cats = MuscleVolumeCalculator.RadarCategory.values()
        val prevEntries = ArrayList<RadarEntry>(cats.size)
        val curEntries = ArrayList<RadarEntry>(cats.size)
        for (cat in cats) {
            val pv = comparison.previousValues[cat]
            val cv = comparison.currentValues[cat]
            prevEntries.add(RadarEntry(pv?.toFloat() ?: 0f))
            curEntries.add(RadarEntry(cv?.toFloat() ?: 0f))
        }

        val accentColor = ContextCompat.getColor(context, R.color.accent_analytics)
        val mutedColor = ContextCompat.getColor(context, R.color.text_muted)

        val prevSet = RadarDataSet(prevEntries, context.getString(R.string.muscle_radar_prev_period)).apply {
            color = ColorUtils.setAlphaComponent(mutedColor, 180)
            fillColor = mutedColor
            setDrawFilled(true)
            fillAlpha = 55
            lineWidth = 1.6f
            setDrawValues(false)
        }

        val curSet = RadarDataSet(curEntries, context.getString(R.string.muscle_radar_curr_period)).apply {
            color = accentColor
            fillColor = accentColor
            setDrawFilled(true)
            fillAlpha = 95
            lineWidth = 2.4f
            setDrawValues(false)
        }

        val axisMax = max(4.0, ceil(comparison.maxValue * 1.15)).toFloat()
        chart.yAxis.axisMaximum = axisMax
        val data = RadarData(prevSet, curSet).apply {
            setDrawValues(false)
        }
        chart.data = data
        chart.invalidate()
    }

    private fun showExpandedMuscleMapDialog() {
        val largeMap = BodyMuscleMapView(context).apply {
            currentReport?.let { setMuscleVolumes(it.effectiveSetsByMuscle, it.maxEffectiveSets) }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(420))
        }

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(8))
            addView(largeMap)
        }

        val dialog = AlertDialog.Builder(context)
            .setTitle(R.string.muscle_analysis_title)
            .setView(container)
            .setNegativeButton(R.string.common_close, null)
            .create()

        largeMap.setOnMuscleSelectedListener { group ->
            dialog.dismiss()
            openMuscleDetail(group)
        }
        dialog.show()
    }

    fun setData(sessions: List<WorkoutSessionEntity>?, setLogs: List<SetLogEntity>?) {
        this.sessions = sessions ?: emptyList()
        this.setLogs = setLogs ?: emptyList()
        recomputeAndRender()
    }

    fun refreshCustomMappings() {
        recomputeAndRender()
    }

    private fun renderRangeChips() {
        layoutRangeChips.removeAllViews()
        val ranges = MuscleVolumeCalculator.TimeRange.values()
        for (i in ranges.indices) {
            val range = ranges[i]
            val chip = createRangeButton(
                context.getString(rangeLabelRes(range)),
                range == selectedRange,
                i < ranges.size - 1
            )
            chip.setOnClickListener {
                UiHelper.vibrateClick(context)
                selectedRange = range
                renderRangeChips()
                recomputeAndRender()
            }
            layoutRangeChips.addView(chip)
        }
    }

    private fun recomputeAndRender() {
        val catalog = ExerciseCatalogMatcher.getCatalog(context)
        val customMap = CustomExerciseMuscleStore.loadAll(context)
        val now = System.currentTimeMillis()
        val report = MuscleVolumeCalculator.compute(
            sessions, setLogs, catalog, customMap, selectedRange, now
        )
        currentReport = report
        currentRadarComparison = MuscleVolumeCalculator.computeRadarComparison(
            sessions, setLogs, catalog, customMap, selectedRange, now
        )

        bodyMuscleMapView.setMuscleVolumes(report.effectiveSetsByMuscle, report.maxEffectiveSets)
        renderRadarChart()

        val sortedDesc = report.getSortedNonZeroBreakdowns()
        val hasData = sortedDesc.isNotEmpty()
        applyResponsiveSplitLayout()

        if (!hasData) {
            layoutMuscleEmpty?.visibility = View.VISIBLE
            btnEmptyShowAll?.visibility =
                if (selectedRange != MuscleVolumeCalculator.TimeRange.ALL) View.VISIBLE else View.GONE
            layoutMuscleRankedList?.apply {
                removeAllViews()
                visibility = View.GONE
            }
        } else {
            layoutMuscleEmpty?.visibility = View.GONE
            renderRankedMuscleList(sortedDesc, report.maxEffectiveSets)
        }

        renderUnmappedExercisesBanner(report.unmappedExercises)
    }

    private fun renderRankedMuscleList(
        sortedDesc: List<MuscleVolumeCalculator.MuscleBreakdown>,
        maxEffectiveSets: Double
    ) {
        val listView = layoutMuscleRankedList ?: return
        listView.removeAllViews()
        listView.visibility = View.VISIBLE

        val totalAllMuscles = sortedDesc.sumOf { max(0.0, it.totalEffectiveSets) }
        val safeMax = max(0.5, maxEffectiveSets)

        val textPrimary = ContextCompat.getColor(context, R.color.text_primary)
        val textSecondary = ContextCompat.getColor(context, R.color.text_secondary)
        val textMuted = ContextCompat.getColor(context, R.color.text_muted)
        val trackBg = ContextCompat.getColor(context, R.color.border_subtle)

        for (i in sortedDesc.indices) {
            val b = sortedDesc[i]
            val sets = max(0.0, b.totalEffectiveSets)
            val ratio = min(1.0, sets / safeMax).toFloat()
            val pct = if (totalAllMuscles > 0.0) {
                max(1, ((sets / totalAllMuscles) * 100.0).roundToInt())
            } else {
                0
            }

            val tierColor: Int
            val tierLabelRes: Int
            when {
                ratio >= 0.65f -> {
                    tierColor = COLOR_PRIMARY_EMERALD
                    tierLabelRes = R.string.muscle_tier_primary
                }
                ratio >= 0.30f -> {
                    tierColor = COLOR_SECONDARY_AMBER
                    tierLabelRes = R.string.muscle_tier_secondary
                }
                else -> {
                    tierColor = textMuted
                    tierLabelRes = R.string.muscle_tier_low
                }
            }
            val barAccentColor = when {
                ratio >= 0.65f -> COLOR_PRIMARY_EMERALD
                ratio >= 0.30f -> COLOR_SECONDARY_AMBER
                else -> COLOR_LOW_INDIGO
            }

            val rowCard = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(4), dp(8), dp(4), dp(8))
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }

            val topRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val muscleName = context.getString(b.muscleGroup.labelRes)
            val initial = if (muscleName.isEmpty()) "•" else muscleName.substring(0, 1).uppercase(Locale.getDefault())
            val tvBadgeIcon = TextView(context).apply {
                text = initial
                gravity = Gravity.CENTER
                textSize = 11.5f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(barAccentColor)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(ColorUtils.setAlphaComponent(barAccentColor, 36))
                }
                layoutParams = LinearLayout.LayoutParams(dp(26), dp(26)).apply {
                    setMargins(0, 0, dp(8), 0)
                }
            }

            val textCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(0, 0, dp(6), 0)
                }
            }

            val tvName = TextView(context).apply {
                text = muscleName
                setTextColor(textPrimary)
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }

            val tvSub = TextView(context).apply {
                text = context.getString(
                    R.string.muscle_row_sets_percent,
                    MuscleDetailBottomSheet.formatEffectiveSets(sets),
                    pct
                )
                fontFeatureSettings = "tnum"
                setTextColor(textSecondary)
                textSize = 11.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, dp(1), 0, 0)
            }

            textCol.addView(tvName)
            textCol.addView(tvSub)

            val tvTierPill = TextView(context).apply {
                setText(tierLabelRes)
                textSize = 10f
                typeface = Typeface.DEFAULT_BOLD
                maxLines = 1
                setTextColor(tierColor)
                setPadding(dp(7), dp(2), dp(7), dp(2))
                background = GradientDrawable().apply {
                    cornerRadius = dp(99).toFloat()
                    setColor(ColorUtils.setAlphaComponent(tierColor, 30))
                }
            }

            topRow.addView(tvBadgeIcon)
            topRow.addView(textCol)
            topRow.addView(tvTierPill)
            rowCard.addView(topRow)

            val barTrack = FrameLayout(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(6)
                ).apply {
                    setMargins(0, dp(7), 0, 0)
                }
                background = GradientDrawable().apply {
                    cornerRadius = dp(99).toFloat()
                    setColor(ColorUtils.setAlphaComponent(trackBg, 130))
                }
            }

            val barFillRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                weightSum = 1f
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }

            val fillWeight = max(0.06f, ratio)
            val barFill = View(context).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, fillWeight)
                background = GradientDrawable().apply {
                    cornerRadius = dp(99).toFloat()
                    setColor(barAccentColor)
                }
            }
            barFillRow.addView(barFill)

            if (fillWeight < 1f) {
                val spacer = View(context).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.MATCH_PARENT, 1f - fillWeight
                    )
                }
                barFillRow.addView(spacer)
            }
            barTrack.addView(barFillRow)
            rowCard.addView(barTrack)

            UiHelper.attachPressAnimation(rowCard)
            rowCard.setOnClickListener {
                UiHelper.vibrateClick(context)
                bodyMuscleMapView.setSelectedMuscle(b.muscleGroup)
                openMuscleDetail(b.muscleGroup)
            }

            listView.addView(rowCard)

            if (i < sortedDesc.size - 1) {
                val divider = View(context).apply {
                    setBackgroundColor(ColorUtils.setAlphaComponent(trackBg, 110))
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
                }
                listView.addView(divider)
            }
        }
    }

    private fun renderUnmappedExercisesBanner(unmapped: List<String>) {
        if (unmapped.isEmpty()) {
            layoutUnmappedBanner.visibility = View.GONE
            return
        }
        layoutUnmappedBanner.visibility = View.VISIBLE
        layoutUnmappedChips.removeAllViews()
        for (exerciseName in unmapped) {
            val chip = createUnmappedChip(exerciseName)
            chip.setOnClickListener {
                UiHelper.vibrateClick(context)
                CustomExerciseMusclePickerDialog.show(context, exerciseName) { primary, _ ->
                    UiHelper.showToast(
                        context,
                        context.getString(
                            R.string.custom_muscle_picker_saved_toast,
                            exerciseName,
                            context.getString(primary.labelRes)
                        )
                    )
                    recomputeAndRender()
                }
            }
            layoutUnmappedChips.addView(chip)
        }
    }

    private fun openMuscleDetail(group: MuscleGroup) {
        val breakdown = currentReport?.breakdowns?.get(group)
        val rangeLabel = context.getString(rangeLabelRes(selectedRange))
        val weightUnit = UnitConverter.getPreferredUnit(context)
        MuscleDetailBottomSheet.newInstance(group, rangeLabel, weightUnit, breakdown)
            .show(fragmentManager, "muscle_detail_sheet")
    }

    private fun createRangeButton(label: String, active: Boolean, addEndMargin: Boolean): MaterialButton =
        MaterialButton(context).apply {
            isAllCaps = false
            text = label
            textSize = 12f
            isSingleLine = true
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            insetTop = 0
            insetBottom = 0
            minWidth = 0
            minHeight = 0
            setPadding(dp(4), 0, dp(4), 0)
            cornerRadius = dp(10)
            if (active) {
                setTypeface(typeface, Typeface.BOLD)
                backgroundTintList = ContextCompat.getColorStateList(context, R.color.accent_analytics)
                setTextColor(ContextCompat.getColor(context, R.color.bg_dark))
                strokeWidth = 0
            } else {
                setTypeface(Typeface.DEFAULT, Typeface.NORMAL)
                backgroundTintList = ContextCompat.getColorStateList(context, R.color.btn_secondary_bg)
                setTextColor(ContextCompat.getColor(context, R.color.btn_secondary_text))
                setStrokeColorResource(R.color.btn_secondary_stroke)
                strokeWidth = dp(1)
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f).apply {
                if (addEndMargin) setMargins(0, 0, dp(6), 0)
            }
            UiHelper.attachPressAnimation(this)
        }

    private fun createUnmappedChip(label: String): MaterialButton =
        MaterialButton(context).apply {
            isAllCaps = false
            text = label
            textSize = 12f
            isSingleLine = true
            maxLines = 1
            insetTop = 0
            insetBottom = 0
            minWidth = 0
            minHeight = 0
            setPadding(dp(14), 0, dp(14), 0)
            cornerRadius = dp(10)
            backgroundTintList = ContextCompat.getColorStateList(context, R.color.btn_secondary_bg)
            setTextColor(ContextCompat.getColor(context, R.color.btn_secondary_text))
            setStrokeColorResource(R.color.btn_secondary_stroke)
            strokeWidth = dp(1)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(34)
            ).apply {
                setMargins(0, 0, dp(6), 0)
            }
            UiHelper.attachPressAnimation(this)
        }

    private fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).roundToInt()

    companion object {
        private const val COLOR_PRIMARY_EMERALD = 0xFF10B981.toInt()
        private const val COLOR_SECONDARY_AMBER = 0xFFF59E0B.toInt()
        private const val COLOR_LOW_INDIGO = 0xFF6366F1.toInt()

        private fun rangeLabelRes(range: MuscleVolumeCalculator.TimeRange): Int = when (range) {
            MuscleVolumeCalculator.TimeRange.DAYS_7 -> R.string.body_measurements_range_7d
            MuscleVolumeCalculator.TimeRange.DAYS_30 -> R.string.body_measurements_range_30d
            MuscleVolumeCalculator.TimeRange.MONTHS_3 -> R.string.body_measurements_range_3m
            MuscleVolumeCalculator.TimeRange.YEAR_1 -> R.string.body_measurements_range_1y
            MuscleVolumeCalculator.TimeRange.ALL -> R.string.body_measurements_range_all
        }
    }
}
