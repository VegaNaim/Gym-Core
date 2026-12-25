package com.gymcore.app.ui.analytics

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import com.github.mikephil.charting.animation.Easing
import com.github.mikephil.charting.charts.LineChart
import com.github.mikephil.charting.components.Legend
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.Entry
import com.github.mikephil.charting.data.LineData
import com.github.mikephil.charting.data.LineDataSet
import com.github.mikephil.charting.formatter.ValueFormatter
import com.github.mikephil.charting.interfaces.datasets.ILineDataSet
import com.google.android.material.button.MaterialButton
import com.gymcore.app.AnalyticsViewModel
import com.gymcore.app.R
import com.gymcore.app.data.local.BodyMeasurementEntity
import com.gymcore.app.data.repository.GymRepository
import com.gymcore.app.util.BodyMeasurementAnalytics
import com.gymcore.app.util.DateTimeFormatHelper
import com.gymcore.app.utils.UiHelper
import com.gymcore.app.utils.UnitConverter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Self-contained UI controller managing the Body Measurements card inside AnalyticsFragment.
 */
class BodyMeasurementsSectionController(
    private val context: Context,
    private val viewModel: AnalyticsViewModel,
    sectionRoot: View
) {
    private val btnLengthUnitToggle: MaterialButton = sectionRoot.findViewById(R.id.btnBodyLengthUnit)
    private val btnAddMeasurement: MaterialButton = sectionRoot.findViewById(R.id.btnAddBodyMeasurement)
    private val layoutKpiStrip: LinearLayout = sectionRoot.findViewById(R.id.layoutBodyKpiStrip)
    private val layoutRangeChips: LinearLayout = sectionRoot.findViewById(R.id.layoutBodyRangeChips)
    private val layoutMetricChips: LinearLayout = sectionRoot.findViewById(R.id.layoutBodyMetricChips)
    private val tvChartMetaBanner: TextView? = sectionRoot.findViewById(R.id.tvBodyChartMetaBanner)
    private val chartBodyMeasurement: LineChart = sectionRoot.findViewById(R.id.chartBodyMeasurement)
    private val tvChartEmptyHint: TextView = sectionRoot.findViewById(R.id.tvBodyChartEmptyHint)
    private val tvEmptyMeasurements: TextView = sectionRoot.findViewById(R.id.tvBodyMeasurementsEmpty)
    private val tvHistoryHeader: TextView = sectionRoot.findViewById(R.id.tvBodyHistoryHeader)
    private val layoutHistoryContainer: LinearLayout = sectionRoot.findViewById(R.id.layoutBodyHistoryContainer)
    private val btnToggleFullHistory: MaterialButton = sectionRoot.findViewById(R.id.btnBodyToggleHistory)

    private var allRecords: List<BodyMeasurementEntity> = emptyList()
    private var selectedMetric = BodyMeasurementAnalytics.Metric.WEIGHT
    private var selectedRange = BodyMeasurementAnalytics.TimeRange.DAYS_30
    private var weightUnit: String = UnitConverter.getPreferredUnit(context)
    private var lengthUnit: String = UnitConverter.getPreferredLengthUnit(context)
    private var showFullHistory = false

    init {
        UiHelper.attachPressAnimation(btnLengthUnitToggle, btnAddMeasurement, btnToggleFullHistory)
        UiHelper.enableSmoothLayoutTransitions(layoutHistoryContainer)

        updateLengthUnitButton()
        btnLengthUnitToggle.setOnClickListener {
            UiHelper.vibrateClick(context)
            lengthUnit = if (UnitConverter.UNIT_CM == lengthUnit) UnitConverter.UNIT_IN else UnitConverter.UNIT_CM
            UnitConverter.setPreferredLengthUnit(context, lengthUnit)
            updateLengthUnitButton()
            renderAll()
            UiHelper.showToast(
                context,
                context.getString(R.string.body_measurements_length_unit_toast, lengthUnit.lowercase(Locale.US))
            )
        }

        btnAddMeasurement.setOnClickListener {
            UiHelper.vibrateClick(context)
            openCreateDialog()
        }

        btnToggleFullHistory.setOnClickListener {
            UiHelper.vibrateClick(context)
            showFullHistory = !showFullHistory
            renderHistory()
        }

        renderRangeChips()
        renderMetricChips()
        renderAll()
    }

    fun openCreateDialog() {
        openEditorDialog(null)
    }

    fun onUnitsRefreshed() {
        val newWeight = UnitConverter.getPreferredUnit(context)
        val newLength = UnitConverter.getPreferredLengthUnit(context)
        if (newWeight != weightUnit || newLength != lengthUnit) {
            weightUnit = newWeight
            lengthUnit = newLength
            updateLengthUnitButton()
            renderAll()
        }
    }

    fun setRecords(records: List<BodyMeasurementEntity>?) {
        allRecords = records ?: emptyList()
        renderAll()
    }

    private fun updateLengthUnitButton() {
        btnLengthUnitToggle.text = lengthUnit.lowercase(Locale.US)
    }

    private fun renderAll() {
        val hasAny = allRecords.isNotEmpty()
        tvEmptyMeasurements.visibility = if (hasAny) View.GONE else View.VISIBLE
        layoutKpiStrip.visibility = if (hasAny) View.VISIBLE else View.GONE
        renderKpiStrip()
        renderChart()
        renderHistory()
    }

    private fun renderKpiStrip() {
        layoutKpiStrip.removeAllViews()
        if (allRecords.isEmpty()) return
        layoutKpiStrip.orientation = LinearLayout.VERTICAL
        val summary = BodyMeasurementAnalytics.computeSummary(allRecords, System.currentTimeMillis())

        val weightText = summary.latestWeightKg?.let { UnitConverter.formatWeight(it, weightUnit) } ?: "—"
        val ma7Text = summary.movingAvg7dKg?.let { UnitConverter.formatWeight(it, weightUnit) } ?: "—"
        val waistText = summary.latestWaistCm?.let { UnitConverter.formatLength(it, lengthUnit) } ?: "—"
        val bodyFatText = summary.latestBodyFatPercent?.let { String.format(Locale.US, "%.1f %%", it) } ?: "—"

        val row1 = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(8))
            }
            addView(createKpiCard(context.getString(R.string.body_measurements_kpi_weight), weightText, R.color.text_primary, true))
            addView(createKpiCard(context.getString(R.string.body_measurements_kpi_ma7), ma7Text, R.color.accent_analytics, false))
        }

        val row2 = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            addView(createKpiCard(context.getString(R.string.body_measurements_kpi_waist), waistText, R.color.accent_nutrition, true))
            addView(createKpiCard(context.getString(R.string.body_measurements_kpi_body_fat), bodyFatText, R.color.accent_pro, false))
        }

        layoutKpiStrip.addView(row1)
        layoutKpiStrip.addView(row2)
    }

    private fun createKpiCard(
        label: String,
        value: String,
        valueColorRes: Int,
        addEndMargin: Boolean
    ): LinearLayout {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = ContextCompat.getDrawable(context, R.drawable.bg_input_rounded)
            setPadding(dp(8), dp(10), dp(8), dp(10))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (addEndMargin) setMargins(0, 0, dp(6), 0)
            }
        }

        val tvLbl = TextView(context).apply {
            text = label
            gravity = Gravity.CENTER
            maxLines = 1
            textSize = 11f
            setTextColor(ContextCompat.getColor(context, R.color.text_muted))
        }

        val tvVal = TextView(context).apply {
            text = value
            gravity = Gravity.CENTER
            maxLines = 1
            textSize = 13.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(context, valueColorRes))
            setPadding(0, dp(3), 0, 0)
        }

        box.addView(tvLbl)
        box.addView(tvVal)
        return box
    }

    private fun renderRangeChips() {
        layoutRangeChips.removeAllViews()
        for (range in BodyMeasurementAnalytics.TimeRange.values()) {
            val chip = createChip(context.getString(rangeLabelRes(range)), range == selectedRange)
            chip.setOnClickListener {
                UiHelper.vibrateClick(context)
                selectedRange = range
                renderRangeChips()
                renderChart()
            }
            layoutRangeChips.addView(chip)
        }
    }

    private fun renderMetricChips() {
        layoutMetricChips.removeAllViews()
        for (metric in BodyMeasurementAnalytics.Metric.values()) {
            val chip = createChip(context.getString(metricLabelRes(metric)), metric == selectedMetric)
            chip.setOnClickListener {
                UiHelper.vibrateClick(context)
                selectedMetric = metric
                renderMetricChips()
                renderChart()
            }
            layoutMetricChips.addView(chip)
        }
    }

    private fun renderChart() {
        configureBaseChartAppearance()
        val now = System.currentTimeMillis()

        if (selectedMetric.isBilateral()) {
            renderBilateralChart(now)
            return
        }
        if (selectedMetric == BodyMeasurementAnalytics.Metric.BODY_FAT) {
            renderBodyFatChart(now)
            return
        }

        hideMetaBanner()
        val series = BodyMeasurementAnalytics.computeSeries(allRecords, selectedMetric, selectedRange, now)
        if (series.size < 2) {
            showEmptyChartState()
            return
        }
        showChartVisible()

        val dateFmt = SimpleDateFormat("dd/MM", Locale.getDefault())
        val xLabels = ArrayList<String>(series.size)
        val dailyEntries = ArrayList<Entry>(series.size)
        val ma7Entries = ArrayList<Entry>(series.size)

        for (i in series.indices) {
            val pt = series[i]
            xLabels.add(dateFmt.format(Date(pt.dateEpochMillis)))
            dailyEntries.add(Entry(i.toFloat(), toDisplayValue(pt.value, selectedMetric).toFloat()))
            if (selectedMetric == BodyMeasurementAnalytics.Metric.WEIGHT && pt.movingAverage7d != null) {
                ma7Entries.add(Entry(i.toFloat(), toDisplayValue(pt.movingAverage7d!!, selectedMetric).toFloat()))
            }
        }
        bindXAxisLabels(xLabels)

        val unitSuffix = displayUnitSuffix(selectedMetric)
        if (selectedMetric == BodyMeasurementAnalytics.Metric.WEIGHT && ma7Entries.size >= 2) {
            val rawColor = ColorUtils.setAlphaComponent(
                ContextCompat.getColor(context, R.color.accent_workout), 170
            )
            val ma7Color = ContextCompat.getColor(context, R.color.accent_analytics)

            val rawSet = LineDataSet(
                dailyEntries,
                context.getString(R.string.body_measurements_legend_daily, unitSuffix)
            ).apply {
                color = rawColor
                lineWidth = 1.5f
                enableDashedLine(10f, 6f, 0f)
                setDrawCircles(true)
                circleRadius = 3.5f
                setCircleColor(ContextCompat.getColor(context, R.color.accent_workout))
                setDrawCircleHole(false)
                setDrawValues(false)
            }

            val ma7Set = LineDataSet(
                ma7Entries,
                context.getString(R.string.body_measurements_legend_ma7, unitSuffix)
            ).apply {
                color = ma7Color
                lineWidth = 2.8f
                mode = LineDataSet.Mode.CUBIC_BEZIER
                cubicIntensity = 0.18f
                setDrawCircles(false)
                setDrawValues(false)
            }

            chartBodyMeasurement.data = LineData(rawSet, ma7Set)
        } else {
            val lineColor = ContextCompat.getColor(context, R.color.accent_nutrition)
            val metricSet = createStyledLine(
                dailyEntries,
                "${context.getString(metricLabelRes(selectedMetric))} ($unitSuffix)",
                lineColor,
                false
            )
            chartBodyMeasurement.data = LineData(metricSet)
        }

        chartBodyMeasurement.animateX(500, Easing.EaseInOutCubic)
        chartBodyMeasurement.invalidate()
    }

    private fun renderBilateralChart(now: Long) {
        val points = BodyMeasurementAnalytics.computeBilateralSeries(
            allRecords, selectedMetric, selectedRange, now
        )

        if (points.isNotEmpty()) {
            val latest = points.last()
            if (latest.leftCm != null && latest.rightCm != null) {
                val diffCm = abs(latest.leftCm!! - latest.rightCm!!)
                showMetaBanner(
                    context.getString(
                        R.string.body_measurements_bilateral_delta_banner,
                        UnitConverter.formatLength(latest.leftCm!!, lengthUnit),
                        UnitConverter.formatLength(latest.rightCm!!, lengthUnit),
                        UnitConverter.formatLength(diffCm, lengthUnit)
                    )
                )
            } else {
                hideMetaBanner()
            }
        } else {
            hideMetaBanner()
        }

        if (points.size < 2) {
            showEmptyChartState()
            return
        }
        showChartVisible()

        val dateFmt = SimpleDateFormat("dd/MM", Locale.getDefault())
        val xLabels = ArrayList<String>(points.size)
        val leftEntries = mutableListOf<Entry>()
        val rightEntries = mutableListOf<Entry>()

        for (i in points.indices) {
            val pt = points[i]
            xLabels.add(dateFmt.format(Date(pt.dateEpochMillis)))
            pt.leftCm?.let { leftEntries.add(Entry(i.toFloat(), UnitConverter.fromStorageCm(it, lengthUnit).toFloat())) }
            pt.rightCm?.let { rightEntries.add(Entry(i.toFloat(), UnitConverter.fromStorageCm(it, lengthUnit).toFloat())) }
        }
        bindXAxisLabels(xLabels)

        val unitSuffix = displayUnitSuffix(selectedMetric)
        val dataSets = mutableListOf<ILineDataSet>()
        if (leftEntries.isNotEmpty()) {
            dataSets.add(
                createStyledLine(
                    leftEntries,
                    context.getString(R.string.body_measurements_legend_left, unitSuffix),
                    ContextCompat.getColor(context, R.color.accent_analytics),
                    false
                )
            )
        }
        if (rightEntries.isNotEmpty()) {
            dataSets.add(
                createStyledLine(
                    rightEntries,
                    context.getString(R.string.body_measurements_legend_right, unitSuffix),
                    ContextCompat.getColor(context, R.color.accent_nutrition),
                    true
                )
            )
        }
        if (dataSets.isEmpty()) {
            showEmptyChartState()
            return
        }
        chartBodyMeasurement.data = LineData(dataSets)
        chartBodyMeasurement.animateX(500, Easing.EaseInOutCubic)
        chartBodyMeasurement.invalidate()
    }

    private fun renderBodyFatChart(now: Long) {
        val points = BodyMeasurementAnalytics.computeBodyFatSeries(allRecords, selectedRange, now)

        if (points.isNotEmpty()) {
            val latest = points.last()
            val badges = mutableListOf<String>()
            latest.navyPercent?.let { badges.add(context.getString(R.string.body_fat_short_navy, it)) }
            latest.classicPercent?.let { badges.add(context.getString(R.string.body_fat_short_classic, it)) }
            latest.manualPercent?.let { badges.add(context.getString(R.string.body_fat_short_manual, it)) }
            if (badges.isNotEmpty()) showMetaBanner(badges.joinToString("  ·  ")) else hideMetaBanner()
        } else {
            hideMetaBanner()
        }

        if (points.size < 2) {
            showEmptyChartState()
            return
        }
        showChartVisible()

        val dateFmt = SimpleDateFormat("dd/MM", Locale.getDefault())
        val xLabels = ArrayList<String>(points.size)
        val manualEntries = mutableListOf<Entry>()
        val navyEntries = mutableListOf<Entry>()
        val classicEntries = mutableListOf<Entry>()

        for (i in points.indices) {
            val pt = points[i]
            xLabels.add(dateFmt.format(Date(pt.dateEpochMillis)))
            pt.manualPercent?.let { manualEntries.add(Entry(i.toFloat(), it.toFloat())) }
            pt.navyPercent?.let { navyEntries.add(Entry(i.toFloat(), it.toFloat())) }
            pt.classicPercent?.let { classicEntries.add(Entry(i.toFloat(), it.toFloat())) }
        }
        bindXAxisLabels(xLabels)

        val dataSets = mutableListOf<ILineDataSet>()
        if (navyEntries.size >= 2) {
            dataSets.add(
                createStyledLine(
                    navyEntries,
                    context.getString(R.string.body_fat_legend_navy),
                    ContextCompat.getColor(context, R.color.accent_analytics),
                    false
                )
            )
        }
        if (classicEntries.size >= 2) {
            dataSets.add(
                createStyledLine(
                    classicEntries,
                    context.getString(R.string.body_fat_legend_classic),
                    ContextCompat.getColor(context, R.color.accent_nutrition),
                    true
                )
            )
        }
        if (manualEntries.size >= 2) {
            dataSets.add(
                createStyledLine(
                    manualEntries,
                    context.getString(R.string.body_fat_legend_manual),
                    ContextCompat.getColor(context, R.color.accent_pro),
                    false
                )
            )
        }
        if (dataSets.isEmpty()) {
            showEmptyChartState()
            return
        }
        chartBodyMeasurement.data = LineData(dataSets)
        chartBodyMeasurement.animateX(500, Easing.EaseInOutCubic)
        chartBodyMeasurement.invalidate()
    }

    private fun configureBaseChartAppearance() {
        val labelColor = ContextCompat.getColor(context, R.color.text_secondary)
        chartBodyMeasurement.description = null
        chartBodyMeasurement.setDrawGridBackground(false)
        chartBodyMeasurement.setDrawBorders(false)
        chartBodyMeasurement.setTouchEnabled(true)
        chartBodyMeasurement.isDragEnabled = false
        chartBodyMeasurement.setScaleEnabled(false)
        chartBodyMeasurement.setPinchZoom(false)
        chartBodyMeasurement.axisRight.isEnabled = false
        chartBodyMeasurement.axisLeft.apply {
            textColor = labelColor
            textSize = 10f
            setDrawGridLines(true)
            gridColor = ColorUtils.setAlphaComponent(labelColor, 40)
            valueFormatter = object : ValueFormatter() {
                override fun getFormattedValue(value: Float): String =
                    String.format(Locale.US, "%.1f", value)
            }
        }

        chartBodyMeasurement.xAxis.apply {
            position = XAxis.XAxisPosition.BOTTOM
            textColor = labelColor
            textSize = 9.5f
            setDrawGridLines(false)
            granularity = 1f
            setAvoidFirstLastClipping(true)
        }

        chartBodyMeasurement.legend.apply {
            isEnabled = true
            isWordWrapEnabled = true
            textColor = labelColor
            textSize = 10.5f
            form = Legend.LegendForm.CIRCLE
        }
        chartBodyMeasurement.setExtraOffsets(8f, 6f, 10f, 10f)
    }

    private fun bindXAxisLabels(xLabels: List<String>) {
        chartBodyMeasurement.xAxis.apply {
            setLabelCount(max(2, min(xLabels.size, 5)), false)
            valueFormatter = object : ValueFormatter() {
                override fun getFormattedValue(value: Float): String {
                    val idx = value.roundToInt()
                    return if (idx in xLabels.indices) xLabels[idx] else ""
                }
            }
        }
    }

    private fun createStyledLine(
        entries: List<Entry>,
        label: String,
        color: Int,
        dashed: Boolean
    ): LineDataSet = LineDataSet(entries, label).apply {
        this.color = color
        lineWidth = 2.3f
        if (dashed) {
            enableDashedLine(10f, 5f, 0f)
        } else {
            mode = LineDataSet.Mode.CUBIC_BEZIER
            cubicIntensity = 0.18f
        }
        setDrawCircles(true)
        circleRadius = 3.6f
        setCircleColor(color)
        setDrawCircleHole(false)
        setDrawValues(false)
    }

    private fun showEmptyChartState() {
        chartBodyMeasurement.clear()
        chartBodyMeasurement.visibility = View.GONE
        tvChartEmptyHint.visibility = if (allRecords.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun showChartVisible() {
        chartBodyMeasurement.visibility = View.VISIBLE
        tvChartEmptyHint.visibility = View.GONE
    }

    private fun showMetaBanner(text: String) {
        tvChartMetaBanner?.apply {
            this.text = text
            visibility = View.VISIBLE
        }
    }

    private fun hideMetaBanner() {
        tvChartMetaBanner?.visibility = View.GONE
    }

    private fun renderHistory() {
        layoutHistoryContainer.removeAllViews()
        if (allRecords.isEmpty()) {
            tvHistoryHeader.visibility = View.GONE
            btnToggleFullHistory.visibility = View.GONE
            return
        }
        tvHistoryHeader.visibility = View.VISIBLE

        val limit = if (showFullHistory) allRecords.size else min(allRecords.size, COLLAPSED_HISTORY_LIMIT)
        for (i in 0 until limit) {
            layoutHistoryContainer.addView(createHistoryRowCard(allRecords[i]))
        }

        if (allRecords.size > COLLAPSED_HISTORY_LIMIT) {
            btnToggleFullHistory.visibility = View.VISIBLE
            btnToggleFullHistory.text = if (showFullHistory) {
                context.getString(R.string.body_measurements_show_less)
            } else {
                context.getString(R.string.body_measurements_show_all, allRecords.size)
            }
        } else {
            btnToggleFullHistory.visibility = View.GONE
        }
    }

    private fun createHistoryRowCard(entry: BodyMeasurementEntity): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = ContextCompat.getDrawable(context, R.drawable.bg_input_rounded)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(8))
            }
        }
        UiHelper.attachPressAnimation(row)
        row.setOnClickListener {
            UiHelper.vibrateClick(context)
            val intent = Intent(context, BodyMeasurementDetailActivity::class.java).apply {
                putExtra(BodyMeasurementDetailActivity.EXTRA_MEASUREMENT_ID, entry.id)
            }
            context.startActivity(intent)
        }

        val topRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val tvDate = TextView(context).apply {
            text = DateTimeFormatHelper.formatDateTime(entry.dateEpochMillis)
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val tvDetailHint = TextView(context).apply {
            setText(R.string.body_measurements_view_detail)
            setTextColor(ContextCompat.getColor(context, R.color.accent_analytics))
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
        }

        topRow.addView(tvDate)
        topRow.addView(tvDetailHint)
        row.addView(topRow)

        val summaryRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }

        val wStr = entry.weightKg?.let { UnitConverter.formatWeight(it, weightUnit) } ?: "—"
        val waistStr = entry.waistCm?.let { UnitConverter.formatLength(it, lengthUnit) } ?: "—"
        val bf = entry.effectiveBodyFatPercent()
        val bfStr = bf?.let { String.format(Locale.US, "%.1f %%", it) } ?: "—"

        summaryRow.addView(createCompactHistoryCell(context.getString(R.string.body_measurements_metric_weight), wStr, Gravity.START))
        summaryRow.addView(createCompactHistoryCell(context.getString(R.string.body_measurements_metric_waist), waistStr, Gravity.CENTER))
        summaryRow.addView(createCompactHistoryCell(context.getString(R.string.body_measurements_kpi_body_fat), bfStr, Gravity.END))

        row.addView(summaryRow)
        return row
    }

    private fun createCompactHistoryCell(label: String, value: String, gravity: Int): LinearLayout {
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            this.gravity = gravity
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val tvLbl = TextView(context).apply {
            text = label
            setTextColor(ContextCompat.getColor(context, R.color.text_muted))
            textSize = 10.5f
            maxLines = 1
        }

        val tvVal = TextView(context).apply {
            text = value
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            setPadding(0, dp(2), 0, 0)
        }

        col.addView(tvLbl)
        col.addView(tvVal)
        return col
    }

    private fun openEditorDialog(existing: BodyMeasurementEntity?) {
        if (context is Activity) {
            val intent = Intent(context, BodyMeasurementEditorActivity::class.java).apply {
                if (existing != null) {
                    putExtra(BodyMeasurementEditorActivity.EXTRA_MEASUREMENT_ID, existing.id)
                }
            }
            context.startActivity(intent)
            return
        }
        val previousRecord = allRecords.firstOrNull { !it.isDeleted && (existing == null || it.id != existing.id) }
        BodyMeasurementEditorDialog.show(
            context,
            existing,
            weightUnit,
            lengthUnit,
            {
                lengthUnit = UnitConverter.getPreferredLengthUnit(context)
                updateLengthUnitButton()
                renderAll()
            },
            object : BodyMeasurementEditorDialog.Callback {
                override fun onSave(input: GymRepository.BodyMeasurementInput) {
                    if (existing == null) {
                        viewModel.addBodyMeasurement(input)
                        UiHelper.showToast(context, context.getString(R.string.body_measurements_saved_toast))
                    } else {
                        viewModel.updateBodyMeasurement(existing.id, input)
                        UiHelper.showToast(context, context.getString(R.string.body_measurements_updated_toast))
                    }
                }

                override fun onDelete(id: Long) {
                    viewModel.deleteBodyMeasurement(id)
                    UiHelper.showToast(context, context.getString(R.string.body_measurements_deleted_toast))
                }
            },
            previousRecord
        )
    }

    private fun toDisplayValue(canonicalValue: Double, metric: BodyMeasurementAnalytics.Metric): Double =
        when (metric) {
            BodyMeasurementAnalytics.Metric.WEIGHT -> UnitConverter.fromStorageKg(canonicalValue, weightUnit)
            BodyMeasurementAnalytics.Metric.BODY_FAT -> canonicalValue
            else -> UnitConverter.fromStorageCm(canonicalValue, lengthUnit)
        }

    private fun displayUnitSuffix(metric: BodyMeasurementAnalytics.Metric): String = when (metric) {
        BodyMeasurementAnalytics.Metric.WEIGHT -> if (UnitConverter.UNIT_LB == weightUnit) "lb" else "kg"
        BodyMeasurementAnalytics.Metric.BODY_FAT -> "%"
        else -> if (UnitConverter.UNIT_IN == lengthUnit) "in" else "cm"
    }

    private fun createChip(label: String, active: Boolean): MaterialButton =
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
        private const val COLLAPSED_HISTORY_LIMIT = 5

        private fun rangeLabelRes(range: BodyMeasurementAnalytics.TimeRange): Int = when (range) {
            BodyMeasurementAnalytics.TimeRange.DAYS_7 -> R.string.body_measurements_range_7d
            BodyMeasurementAnalytics.TimeRange.DAYS_30 -> R.string.body_measurements_range_30d
            BodyMeasurementAnalytics.TimeRange.MONTHS_3 -> R.string.body_measurements_range_3m
            BodyMeasurementAnalytics.TimeRange.YEAR_1 -> R.string.body_measurements_range_1y
            BodyMeasurementAnalytics.TimeRange.ALL -> R.string.body_measurements_range_all
        }

        private fun metricLabelRes(metric: BodyMeasurementAnalytics.Metric): Int = when (metric) {
            BodyMeasurementAnalytics.Metric.WEIGHT -> R.string.body_measurements_metric_weight
            BodyMeasurementAnalytics.Metric.NECK -> R.string.body_measurements_metric_neck
            BodyMeasurementAnalytics.Metric.WAIST -> R.string.body_measurements_metric_waist
            BodyMeasurementAnalytics.Metric.CHEST -> R.string.body_measurements_metric_chest
            BodyMeasurementAnalytics.Metric.HIP -> R.string.body_measurements_metric_hip
            BodyMeasurementAnalytics.Metric.ARM -> R.string.body_measurements_metric_arm
            BodyMeasurementAnalytics.Metric.FOREARM -> R.string.body_measurements_metric_forearm
            BodyMeasurementAnalytics.Metric.THIGH -> R.string.body_measurements_metric_thigh
            BodyMeasurementAnalytics.Metric.CALF -> R.string.body_measurements_metric_calf
            BodyMeasurementAnalytics.Metric.BODY_FAT -> R.string.body_measurements_metric_body_fat
        }
    }
}
