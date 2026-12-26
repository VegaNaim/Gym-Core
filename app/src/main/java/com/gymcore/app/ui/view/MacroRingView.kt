package com.gymcore.app.ui.view

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import com.gymcore.app.R
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

class MacroRingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    class MacroPercentages(
        @JvmField val proteinPercent: Int,
        @JvmField val carbsPercent: Int,
        @JvmField val fatPercent: Int
    )

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val proteinPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val carbsPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fatPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val centerValuePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val centerUnitPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val arcBounds = RectF()

    private var targetProteinFrac = 0f
    private var targetCarbsFrac = 0f
    private var targetFatFrac = 0f
    private var targetCalories = 0f

    private var currentProteinFrac = 0f
    private var currentCarbsFrac = 0f
    private var currentFatFrac = 0f
    private var currentCalories = 0f

    private var animator: ValueAnimator? = null

    init {
        setLayerType(LAYER_TYPE_HARDWARE, null)
        val strokePx = dp(10f)

        trackPaint.apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx
            color = ContextCompat.getColor(context, R.color.border_subtle)
            strokeCap = Paint.Cap.ROUND
        }
        proteinPaint.apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx
            color = ContextCompat.getColor(context, R.color.accent_workout)
            strokeCap = Paint.Cap.ROUND
        }
        carbsPaint.apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx
            color = ContextCompat.getColor(context, R.color.accent_nutrition)
            strokeCap = Paint.Cap.ROUND
        }
        fatPaint.apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx
            color = ContextCompat.getColor(context, R.color.accent_pro)
            strokeCap = Paint.Cap.ROUND
        }
        centerValuePaint.apply {
            textAlign = Paint.Align.CENTER
            color = ContextCompat.getColor(context, R.color.text_primary)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }
        centerUnitPaint.apply {
            textAlign = Paint.Align.CENTER
            color = ContextCompat.getColor(context, R.color.text_muted)
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        }
    }

    fun setMacros(
        proteinGrams: Double,
        carbsGrams: Double,
        fatGrams: Double,
        totalCalories: Double,
        animate: Boolean
    ) {
        val pCal = max(0.0, proteinGrams) * 4.0
        val cCal = max(0.0, carbsGrams) * 4.0
        val fCal = max(0.0, fatGrams) * 9.0
        val sumCal = pCal + cCal + fCal

        val nextP = if (sumCal > 0.0) (pCal / sumCal).toFloat() else 0f
        val nextC = if (sumCal > 0.0) (cCal / sumCal).toFloat() else 0f
        val nextF = if (sumCal > 0.0) (fCal / sumCal).toFloat() else 0f
        val nextKcal = max(0.0, totalCalories).toFloat()

        animator?.cancel()
        animator = null

        targetProteinFrac = nextP
        targetCarbsFrac = nextC
        targetFatFrac = nextF
        targetCalories = nextKcal

        if (!animate) {
            currentProteinFrac = nextP
            currentCarbsFrac = nextC
            currentFatFrac = nextF
            currentCalories = nextKcal
            invalidate()
            return
        }

        val startP = currentProteinFrac
        val startC = currentCarbsFrac
        val startF = currentFatFrac
        val startKcal = currentCalories

        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 480L
            interpolator = FastOutSlowInInterpolator()
            addUpdateListener { anim ->
                val t = anim.animatedValue as Float
                currentProteinFrac = startP + (targetProteinFrac - startP) * t
                currentCarbsFrac = startC + (targetCarbsFrac - startC) * t
                currentFatFrac = startF + (targetFatFrac - startF) * t
                currentCalories = startKcal + (targetCalories - startKcal) * t
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return

        val size = min(w, h).toFloat()
        val strokePx = max(dp(7f), size * 0.115f)
        trackPaint.strokeWidth = strokePx
        proteinPaint.strokeWidth = strokePx
        carbsPaint.strokeWidth = strokePx
        fatPaint.strokeWidth = strokePx

        val pad = strokePx * 0.65f + dp(2f)
        val left = (w - size) * 0.5f + pad
        val top = (h - size) * 0.5f + pad
        arcBounds.set(left, top, left + size - pad * 2f, top + size - pad * 2f)

        canvas.drawArc(arcBounds, 0f, 360f, false, trackPaint)

        val totalFrac = currentProteinFrac + currentCarbsFrac + currentFatFrac
        if (totalFrac > 0.001f) {
            val fracs = floatArrayOf(currentProteinFrac, currentCarbsFrac, currentFatFrac)
            val paints = arrayOf(proteinPaint, carbsPaint, fatPaint)
            val activeSegments = fracs.count { it > 0.01f }
            val gapDeg = if (activeSegments > 1) 10f else 0f
            var startAngle = -90f

            for (i in fracs.indices) {
                val frac = fracs[i]
                if (frac <= 0.01f) continue
                val rawSweep = 360f * (frac / totalFrac)
                val drawSweep = if (activeSegments > 1) max(4f, rawSweep - gapDeg) else rawSweep
                canvas.drawArc(arcBounds, startAngle + gapDeg * 0.5f, drawSweep, false, paints[i])
                startAngle += rawSweep
            }
        }

        val cx = w * 0.5f
        val cy = h * 0.5f
        val valueTextSize = max(dp(13f), size * 0.21f)
        val unitTextSize = max(dp(9.5f), size * 0.115f)
        centerValuePaint.textSize = valueTextSize
        centerUnitPaint.textSize = unitTextSize

        val kcalText = max(0L, currentCalories.roundToLong()).toString()
        canvas.drawText(kcalText, cx, cy + valueTextSize * 0.14f, centerValuePaint)
        canvas.drawText("kcal", cx, cy + valueTextSize * 0.14f + unitTextSize * 1.25f, centerUnitPaint)
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    companion object {
        @JvmStatic
        fun computePercentages(
            proteinGrams: Double,
            carbsGrams: Double,
            fatGrams: Double
        ): MacroPercentages {
            val pCal = max(0.0, proteinGrams) * 4.0
            val cCal = max(0.0, carbsGrams) * 4.0
            val fCal = max(0.0, fatGrams) * 9.0
            val total = pCal + cCal + fCal
            if (total <= 0.0) return MacroPercentages(0, 0, 0)
            val pPct = min(100, ((pCal / total) * 100.0).roundToInt())
            val cPct = min(100 - pPct, ((cCal / total) * 100.0).roundToInt())
            val fPct = max(0, 100 - pPct - cPct)
            return MacroPercentages(pPct, cPct, fPct)
        }
    }
}
