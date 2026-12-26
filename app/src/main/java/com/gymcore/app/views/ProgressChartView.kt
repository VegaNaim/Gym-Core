package com.gymcore.app.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.gymcore.app.R
import java.util.Locale
import kotlin.math.max

class ProgressChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var prevValue = 0.0
    private var currValue = 0.0
    private var hasPrevious = false
    private var prevLabel = "Anterior"
    private var currLabel = "Actual"
    private var unitSuffix = "kg"

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dotPrevPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dotCurrPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textValuePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        val density = resources.displayMetrics.density
        gridPaint.color = ContextCompat.getColor(context, R.color.surface_elevated)
        gridPaint.strokeWidth = 1.2f * density
        gridPaint.style = Paint.Style.STROKE
        gridPaint.pathEffect = DashPathEffect(floatArrayOf(6f * density, 6f * density), 0f)

        linePaint.strokeWidth = 3f * density
        linePaint.style = Paint.Style.STROKE
        linePaint.strokeCap = Paint.Cap.ROUND

        fillPaint.style = Paint.Style.FILL

        dotPrevPaint.color = ContextCompat.getColor(context, R.color.pastel_gray)
        dotPrevPaint.style = Paint.Style.FILL

        dotCurrPaint.style = Paint.Style.FILL

        textLabelPaint.color = ContextCompat.getColor(context, R.color.text_muted)
        textLabelPaint.textSize = 11f * density
        textLabelPaint.textAlign = Paint.Align.CENTER

        textValuePaint.color = ContextCompat.getColor(context, R.color.text_white)
        textValuePaint.textSize = 12f * density
        textValuePaint.isFakeBoldText = true
        textValuePaint.textAlign = Paint.Align.CENTER
    }

    fun setData(
        prevValue: Double,
        currValue: Double,
        hasPrevious: Boolean,
        prevLabel: String?,
        currLabel: String?,
        unitSuffix: String?
    ) {
        this.prevValue = max(0.0, prevValue)
        this.currValue = max(0.0, currValue)
        this.hasPrevious = hasPrevious
        this.prevLabel = if (!prevLabel.isNullOrEmpty()) prevLabel else "Anterior"
        this.currLabel = if (!currLabel.isNullOrEmpty()) currLabel else "Actual"
        this.unitSuffix = unitSuffix ?: ""
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val width = width
        val height = height
        if (width <= 0 || height <= 0) return

        val density = resources.displayMetrics.density
        val padTop = 26f * density
        val padBottom = 28f * density
        val padHorizontal = 42f * density

        val chartTop = padTop
        val chartBottom = height - padBottom
        val chartHeight = max(1f, chartBottom - chartTop)

        canvas.drawLine(padHorizontal / 2f, chartTop, width - padHorizontal / 2f, chartTop, gridPaint)
        canvas.drawLine(padHorizontal / 2f, (chartTop + chartBottom) / 2f, width - padHorizontal / 2f, (chartTop + chartBottom) / 2f, gridPaint)
        canvas.drawLine(padHorizontal / 2f, chartBottom, width - padHorizontal / 2f, chartBottom, gridPaint)

        var maxVal = max(currValue, if (hasPrevious) prevValue else 0.0)
        if (maxVal <= 0.0) maxVal = 1.0

        val accentColor = when {
            !hasPrevious -> ContextCompat.getColor(context, R.color.pastel_blue)
            currValue >= prevValue -> ContextCompat.getColor(context, R.color.positive_gain)
            else -> ContextCompat.getColor(context, R.color.negative_drop)
        }

        linePaint.color = accentColor
        dotCurrPaint.color = accentColor
        fillPaint.color = (accentColor and 0x00FFFFFF) or 0x26000000

        val dotRadius = 5.5f * density
        if (!hasPrevious) {
            val cx = width / 2f
            val cy = chartBottom - ((currValue / maxVal) * chartHeight * 0.85).toFloat()
            canvas.drawCircle(cx, cy, dotRadius, dotCurrPaint)
            canvas.drawText(String.format(Locale.US, "%.1f %s", currValue, unitSuffix), cx, cy - 10f * density, textValuePaint)
            canvas.drawText(currLabel, cx, height - 8f * density, textLabelPaint)
            return
        }

        val x1 = padHorizontal
        val x2 = width - padHorizontal
        val y1 = chartBottom - ((prevValue / maxVal) * chartHeight * 0.85).toFloat()
        val y2 = chartBottom - ((currValue / maxVal) * chartHeight * 0.85).toFloat()

        val areaPath = Path().apply {
            moveTo(x1, chartBottom)
            lineTo(x1, y1)
            lineTo(x2, y2)
            lineTo(x2, chartBottom)
            close()
        }
        canvas.drawPath(areaPath, fillPaint)
        canvas.drawLine(x1, y1, x2, y2, linePaint)
        canvas.drawCircle(x1, y1, dotRadius, dotPrevPaint)
        canvas.drawCircle(x2, y2, dotRadius, dotCurrPaint)
        canvas.drawText(String.format(Locale.US, "%.1f %s", prevValue, unitSuffix), x1, y1 - 10f * density, textValuePaint)
        canvas.drawText(String.format(Locale.US, "%.1f %s", currValue, unitSuffix), x2, y2 - 10f * density, textValuePaint)
        canvas.drawText(prevLabel, x1, height - 8f * density, textLabelPaint)
        canvas.drawText(currLabel, x2, height - 8f * density, textLabelPaint)
    }
}
