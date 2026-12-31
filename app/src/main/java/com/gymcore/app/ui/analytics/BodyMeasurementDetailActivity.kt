package com.gymcore.app.ui.analytics

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.gymcore.app.R
import com.gymcore.app.data.local.BodyMeasurementEntity
import com.gymcore.app.data.repository.GymRepository
import com.gymcore.app.util.AnthropometricProfileStore
import com.gymcore.app.util.BodyMeasurementAnalytics
import com.gymcore.app.util.DateTimeFormatHelper
import com.gymcore.app.utils.DialogInsetsHelper
import com.gymcore.app.utils.UiHelper
import com.gymcore.app.utils.UnitConverter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Dedicated full-screen detail view for a single [BodyMeasurementEntity].
 */
class BodyMeasurementDetailActivity : AppCompatActivity() {

    private lateinit var repository: GymRepository
    private var measurementId = -1L
    private var weightUnit = UnitConverter.UNIT_KG
    private var lengthUnit = UnitConverter.UNIT_CM
    private var currentEntity: BodyMeasurementEntity? = null

    private lateinit var tvDateTime: TextView
    private lateinit var btnWeightUnitToggle: MaterialButton
    private lateinit var btnUnitToggle: MaterialButton
    private lateinit var layoutCompositionRows: LinearLayout
    private lateinit var layoutTorsoRows: LinearLayout
    private lateinit var layoutLimbsRows: LinearLayout
    private lateinit var cardNotes: View
    private lateinit var tvNotes: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_body_measurement_detail)
        UiHelper.applyNotchSafePadding(this, findViewById(R.id.rootBodyDetail))

        measurementId = intent.getLongExtra(EXTRA_MEASUREMENT_ID, -1L)
        if (measurementId <= 0L) {
            finish()
            return
        }

        repository = GymRepository(application)
        weightUnit = UnitConverter.getPreferredUnit(this)
        lengthUnit = UnitConverter.getPreferredLengthUnit(this)

        val btnBack = findViewById<MaterialButton>(R.id.btnDetailBack)
        tvDateTime = findViewById(R.id.tvDetailDateTime)
        btnWeightUnitToggle = findViewById(R.id.btnDetailWeightUnitToggle)
        btnUnitToggle = findViewById(R.id.btnDetailUnitToggle)
        layoutCompositionRows = findViewById(R.id.layoutDetailCompositionRows)
        layoutTorsoRows = findViewById(R.id.layoutDetailTorsoRows)
        layoutLimbsRows = findViewById(R.id.layoutDetailLimbsRows)
        cardNotes = findViewById(R.id.cardDetailNotes)
        tvNotes = findViewById(R.id.tvDetailNotes)
        val btnDelete = findViewById<MaterialButton>(R.id.btnDetailDelete)
        val btnEdit = findViewById<MaterialButton>(R.id.btnDetailEdit)

        UiHelper.attachPressAnimation(btnBack, btnWeightUnitToggle, btnUnitToggle, btnDelete, btnEdit)
        updateUnitButton()

        btnBack.setOnClickListener {
            finish()
        }

        btnWeightUnitToggle.setOnClickListener {
            weightUnit = if (UnitConverter.UNIT_KG == weightUnit) UnitConverter.UNIT_LB else UnitConverter.UNIT_KG
            UnitConverter.setPreferredUnit(this, weightUnit)
            updateUnitButton()
            currentEntity?.let(::renderEntity)
        }

        btnUnitToggle.setOnClickListener {
            lengthUnit = if (UnitConverter.UNIT_CM == lengthUnit) UnitConverter.UNIT_IN else UnitConverter.UNIT_CM
            UnitConverter.setPreferredLengthUnit(this, lengthUnit)
            updateUnitButton()
            currentEntity?.let(::renderEntity)
        }

        btnEdit.setOnClickListener {
            UiHelper.vibrateClick(this)
            startActivity(Intent(this, BodyMeasurementEditorActivity::class.java).apply {
                putExtra(BodyMeasurementEditorActivity.EXTRA_MEASUREMENT_ID, measurementId)
            })
        }

        btnDelete.setOnClickListener {
            UiHelper.vibrateClick(this)
            val confirm = AlertDialog.Builder(this)
                .setTitle(R.string.body_measurements_delete_title)
                .setMessage(R.string.body_measurements_delete_msg)
                .setPositiveButton(R.string.common_delete) { _, _ ->
                    UiHelper.vibrateSuccess(this)
                    repository.deleteBodyMeasurement(measurementId)
                    UiHelper.showToast(this, getString(R.string.body_measurements_deleted_toast))
                    finish()
                }
                .setNegativeButton(R.string.common_cancel) { _, _ -> UiHelper.vibrateClick(this) }
                .create()
            confirm.show()
            DialogInsetsHelper.configureCenteredAlertDialog(confirm)
        }

        repository.observeBodyMeasurementById(measurementId).observe(this) { entity ->
            if (entity == null) {
                if (currentEntity != null) finish()
                return@observe
            }
            currentEntity = entity
            renderEntity(entity)
        }
    }

    override fun onResume() {
        super.onResume()
        weightUnit = UnitConverter.getPreferredUnit(this)
        lengthUnit = UnitConverter.getPreferredLengthUnit(this)
        updateUnitButton()
        currentEntity?.let(::renderEntity)
    }

    private fun updateUnitButton() {
        btnWeightUnitToggle.text = weightUnit.lowercase(Locale.US)
        btnUnitToggle.text = lengthUnit.lowercase(Locale.US)
    }

    private fun renderEntity(entity: BodyMeasurementEntity) {
        tvDateTime.text = DateTimeFormatHelper.formatDateTime(entity.dateEpochMillis)

        layoutCompositionRows.removeAllViews()
        addKeyValueRow(
            layoutCompositionRows,
            getString(R.string.body_measurements_metric_weight),
            entity.weightKg?.let { UnitConverter.formatWeight(it, weightUnit) } ?: "—"
        )

        val profile = AnthropometricProfileStore.load(this)
        val w = entity.weightKg
        if (w != null && w > 0 && profile.heightCm >= 100.0) {
            val heightM = profile.heightCm / 100.0
            val bmi = w / (heightM * heightM)
            addKeyValueRow(layoutCompositionRows, getString(R.string.body_detail_bmi), String.format(Locale.US, "%.1f", bmi))
        }

        addKeyValueRow(
            layoutCompositionRows,
            getString(R.string.body_fat_legend_navy),
            entity.navyBodyFatPercent?.let { String.format(Locale.US, "%.1f %%", it) } ?: "—"
        )
        addKeyValueRow(
            layoutCompositionRows,
            getString(R.string.body_fat_legend_classic),
            entity.classicBodyFatPercent?.let { String.format(Locale.US, "%.1f %%", it) } ?: "—"
        )
        addKeyValueRow(
            layoutCompositionRows,
            getString(R.string.body_fat_legend_manual),
            entity.bodyFatPercent?.let { String.format(Locale.US, "%.1f %%", it) } ?: "—"
        )

        layoutTorsoRows.removeAllViews()
        addKeyValueRow(layoutTorsoRows, getString(R.string.body_measurements_metric_neck), formatLen(entity.neckCm))
        addKeyValueRow(layoutTorsoRows, getString(R.string.body_measurements_metric_chest), formatLen(entity.chestCm))
        addKeyValueRow(layoutTorsoRows, getString(R.string.body_measurements_metric_waist), formatLen(entity.waistCm))
        addKeyValueRow(layoutTorsoRows, getString(R.string.body_measurements_metric_hip), formatLen(entity.hipCm))

        layoutLimbsRows.removeAllViews()
        addLimbHeaderRow(layoutLimbsRows)
        addLimbSymmetryRow(
            layoutLimbsRows, R.string.body_measurements_metric_arm,
            entity.leftArmCm ?: entity.armCm,
            entity.rightArmCm ?: entity.armCm
        )
        addLimbSymmetryRow(
            layoutLimbsRows, R.string.body_measurements_metric_forearm,
            entity.leftForearmCm, entity.rightForearmCm
        )
        addLimbSymmetryRow(
            layoutLimbsRows, R.string.body_measurements_metric_thigh,
            entity.leftThighCm ?: entity.thighCm,
            entity.rightThighCm ?: entity.thighCm
        )
        addLimbSymmetryRow(
            layoutLimbsRows, R.string.body_measurements_metric_calf,
            entity.leftCalfCm, entity.rightCalfCm
        )

        val cleanNotes = entity.notes?.trim() ?: ""
        if (cleanNotes.isNotEmpty()) {
            cardNotes.visibility = View.VISIBLE
            tvNotes.text = cleanNotes
        } else {
            cardNotes.visibility = View.GONE
        }
    }

    private fun formatLen(cm: Double?): String =
        if (cm != null && cm > 0) UnitConverter.formatLength(cm, lengthUnit) else "—"

    private fun addKeyValueRow(container: LinearLayout, label: String, value: String) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, dp(6))
        }
        row.addView(TextView(this).apply {
            text = label
            setTextColor(ContextCompat.getColor(this@BodyMeasurementDetailActivity, R.color.text_secondary))
            textSize = 13.5f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        row.addView(TextView(this).apply {
            text = value
            setTextColor(ContextCompat.getColor(this@BodyMeasurementDetailActivity, R.color.text_primary))
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
        })
        container.addView(row)
    }

    private fun addLimbHeaderRow(container: LinearLayout) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(6))
        }
        row.addView(makeLimbCell(getString(R.string.body_detail_col_zone), 1.2f, Gravity.START, true, R.color.text_muted))
        row.addView(makeLimbCell(getString(R.string.body_measurements_abbr_left), 0.9f, Gravity.END, true, R.color.text_muted))
        row.addView(makeLimbCell(getString(R.string.body_measurements_abbr_right), 0.9f, Gravity.END, true, R.color.text_muted))
        row.addView(makeLimbCell("Δ", 1.0f, Gravity.END, true, R.color.text_muted))
        container.addView(row)
    }

    private fun addLimbSymmetryRow(
        container: LinearLayout,
        labelRes: Int,
        leftCm: Double?,
        rightCm: Double?
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, dp(6))
        }
        val deltaCm = BodyMeasurementAnalytics.computeSymmetryDelta(leftCm, rightCm)
        var deltaText = "—"
        var deltaColor = R.color.text_muted
        if (deltaCm != null) {
            val displayDelta = UnitConverter.fromStorageCm(deltaCm, lengthUnit)
            val unitSuffix = if (UnitConverter.UNIT_IN == lengthUnit) "in" else "cm"
            if (abs(displayDelta) < 0.05) {
                deltaText = "0.0 $unitSuffix"
                deltaColor = R.color.positive_gain
            } else {
                deltaText = String.format(Locale.US, "%+.1f %s", displayDelta, unitSuffix)
                deltaColor = R.color.accent_analytics
            }
        }
        row.addView(makeLimbCell(getString(labelRes), 1.2f, Gravity.START, false, R.color.text_secondary))
        row.addView(makeLimbCell(formatLen(leftCm), 0.9f, Gravity.END, true, R.color.text_primary))
        row.addView(makeLimbCell(formatLen(rightCm), 0.9f, Gravity.END, true, R.color.text_primary))
        row.addView(makeLimbCell(deltaText, 1.0f, Gravity.END, true, deltaColor))
        container.addView(row)
    }

    private fun makeLimbCell(
        text: String,
        weight: Float,
        gravity: Int,
        bold: Boolean,
        colorRes: Int
    ): TextView = TextView(this).apply {
        this.text = text
        this.gravity = gravity
        textSize = 13f
        setTextColor(ContextCompat.getColor(this@BodyMeasurementDetailActivity, colorRes))
        if (bold) setTypeface(typeface, Typeface.BOLD)
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    companion object {
        const val EXTRA_MEASUREMENT_ID = "extra_measurement_id"
    }
}
