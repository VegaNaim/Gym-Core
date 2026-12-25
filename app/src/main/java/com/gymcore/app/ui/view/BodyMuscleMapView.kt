package com.gymcore.app.ui.view

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Region
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import com.gymcore.app.R
import com.gymcore.app.models.MuscleGroup
import com.gymcore.app.util.BodyMapSilhouetteStore.BodySilhouette
import com.gymcore.app.utils.UiHelper
import java.util.Collections
import java.util.EnumMap
import java.util.EnumSet
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Hardware-accelerated medical/fitness-grade anatomical vector map (Front & Back)
 * with dedicated Male and Female full-body silhouettes, individually separated muscle bellies,
 * crisp anatomical linework in both Dark and Light modes, translucent neon volume heat coloring,
 * and accurate per-muscle hit testing across all 16 canonical [MuscleGroup]s.
 */
class BodyMuscleMapView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    fun interface OnMuscleSelectedListener {
        fun onMuscleSelected(muscleGroup: MuscleGroup)
    }

    private class MuscleZone(
        val group: MuscleGroup,
        val isFront: Boolean,
        val basePath: Path,
        val baseCenterX: Float,
        val baseCenterY: Float
    ) {
        val transformedPath = Path()
        val hitRegion = Region()
    }

    private var silhouette = BodySilhouette.MALE

    private val zones = mutableListOf<MuscleZone>()
    private val frontSilhouetteBasePaths = mutableListOf<Path>()
    private val frontSilhouetteTransformedPaths = mutableListOf<Path>()
    private val backSilhouetteBasePaths = mutableListOf<Path>()
    private val backSilhouetteTransformedPaths = mutableListOf<Path>()
    private val detailBaseLines = mutableListOf<Path>()
    private val detailTransformedLines = mutableListOf<Path>()
    private val fiberBaseLines = mutableListOf<Path>()
    private val fiberTransformedLines = mutableListOf<Path>()

    private val effectiveSets = EnumMap<MuscleGroup, Double>(MuscleGroup::class.java)
    private var maxEffectiveSets = 0.0
    private var selectedMuscle: MuscleGroup? = null
    private var listener: OnMuscleSelectedListener? = null

    private val sceneMatrix = Matrix()
    private val sceneBounds = RectF()
    private val tempPoint = FloatArray(2)

    private val silhouetteFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val silhouetteStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val zoneFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val zoneHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val zoneStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val workedZoneStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val selectedStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val detailLinePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fiberLinePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val legendPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val swatchPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private var colorSurfaceCard = 0
    private var colorSurfaceElevated = 0
    private var colorBorderSubtle = 0
    private var colorTextPrimary = 0
    private var colorTextMuted = 0
    private var colorAccentLow = 0
    private var colorAccentMid = 0
    private var colorAccentHigh = 0
    private var colorBaseBodyFill = 0
    private var colorInactiveZoneFill = 0
    private var colorOuterContour = 0
    private var colorInnerContour = 0
    private var isDarkSurface = false

    private var animProgress = 1f
    private var heatAnimator: ValueAnimator? = null
    private var touchDownX = 0f
    private var touchDownY = 0f

    init {
        initView(context)
    }

    private fun initView(context: Context) {
        colorSurfaceCard = ContextCompat.getColor(context, R.color.surface_card)
        colorSurfaceElevated = ContextCompat.getColor(context, R.color.surface_elevated)
        colorBorderSubtle = ContextCompat.getColor(context, R.color.border_subtle)
        colorTextPrimary = ContextCompat.getColor(context, R.color.text_primary)
        colorTextMuted = ContextCompat.getColor(context, R.color.text_muted)
        colorAccentLow = ContextCompat.getColor(context, R.color.accent_analytics)
        colorAccentMid = ContextCompat.getColor(context, R.color.accent_secondary_orange)
        colorAccentHigh = ContextCompat.getColor(context, R.color.accent_nutrition)
        isDarkSurface = ColorUtils.calculateLuminance(colorSurfaceCard) < 0.35

        colorBaseBodyFill = if (isDarkSurface) 0xFF0E0E11.toInt() else 0xFFFFFFFF.toInt()
        colorInactiveZoneFill = if (isDarkSurface) 0xFF141419.toInt() else 0xFFF7F7FA.toInt()
        colorOuterContour = if (isDarkSurface) 0xFF71717A.toInt() else 0xFF18181B.toInt()
        colorInnerContour = 0xFF52525B.toInt()

        silhouetteFillPaint.style = Paint.Style.FILL
        silhouetteStrokePaint.apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = colorOuterContour
        }

        zoneFillPaint.style = Paint.Style.FILL
        zoneHighlightPaint.style = Paint.Style.FILL

        zoneStrokePaint.apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = colorInnerContour
        }

        workedZoneStrokePaint.apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        selectedStrokePaint.apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = if (isDarkSurface) 0xFFFFFFFF.toInt() else 0xFF09090B.toInt()
        }

        detailLinePaint.apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = if (isDarkSurface) {
                ColorUtils.setAlphaComponent(0xFFA1A1AA.toInt(), 145)
            } else {
                ColorUtils.setAlphaComponent(0xFF18181B.toInt(), 175)
            }
        }

        fiberLinePaint.apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = if (isDarkSurface) {
                ColorUtils.setAlphaComponent(0xFFFFFFFF.toInt(), 44)
            } else {
                ColorUtils.setAlphaComponent(0xFF18181B.toInt(), 42)
            }
        }

        labelPaint.apply {
            textAlign = Paint.Align.CENTER
            color = if (isDarkSurface) 0xFFA1A1AA.toInt() else 0xFF52525B.toInt()
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        legendPaint.apply {
            textAlign = Paint.Align.LEFT
            color = colorTextMuted
        }

        swatchPaint.style = Paint.Style.FILL

        buildGeometry()
        isClickable = true
    }

    fun getSilhouette(): BodySilhouette = silhouette

    fun setSilhouette(newSilhouette: BodySilhouette) {
        if (silhouette == newSilhouette) return
        silhouette = newSilhouette
        buildGeometry()
        if (width > 0 && height > 0) {
            rebuildMatrix(width, height)
        }
        invalidate()
    }

    fun setOnMuscleSelectedListener(listener: OnMuscleSelectedListener?) {
        this.listener = listener
    }

    fun setSelectedMuscle(muscle: MuscleGroup?) {
        if (selectedMuscle != muscle) {
            selectedMuscle = muscle
            invalidate()
        }
    }

    fun setMuscleVolumes(volumes: Map<MuscleGroup, Double>?, maxSets: Double) {
        effectiveSets.clear()
        if (volumes != null) {
            effectiveSets.putAll(volumes)
        }
        maxEffectiveSets = max(0.0, maxSets)
        startDiscreteReveal()
    }

    private fun startDiscreteReveal() {
        heatAnimator?.cancel()
        heatAnimator = ValueAnimator.ofFloat(0.28f, 1f).apply {
            duration = 280L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                animProgress = anim.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        heatAnimator?.cancel()
        heatAnimator = null
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildMatrix(w, h)
    }

    private fun rebuildMatrix(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        val padX = w * 0.01f
        val padY = h * 0.01f
        val availW = max(1f, w - 2f * padX)
        val availH = max(1f, h - 2f * padY)
        val scale = min(availW / SCENE_WIDTH, availH / SCENE_HEIGHT)
        val dx = (w - (SCENE_WIDTH * scale)) / 2f
        val dy = (h - (SCENE_HEIGHT * scale)) / 2f

        sceneMatrix.reset()
        sceneMatrix.postScale(scale, scale)
        sceneMatrix.postTranslate(dx, dy)
        sceneBounds.set(dx, dy, dx + SCENE_WIDTH * scale, dy + SCENE_HEIGHT * scale)

        val topTone = if (isDarkSurface) 0xFF15151A.toInt() else 0xFFFFFFFF.toInt()
        val bottomTone = if (isDarkSurface) 0xFF0E0E11.toInt() else 0xFFF4F4F7.toInt()
        silhouetteFillPaint.shader = LinearGradient(
            0f, sceneBounds.top, 0f, sceneBounds.bottom,
            topTone, bottomTone, Shader.TileMode.CLAMP
        )

        zoneHighlightPaint.shader = LinearGradient(
            0f, sceneBounds.top, 0f, sceneBounds.bottom,
            ColorUtils.setAlphaComponent(0xFFFFFFFF.toInt(), if (isDarkSurface) 34 else 26),
            ColorUtils.setAlphaComponent(0xFF000000.toInt(), if (isDarkSurface) 26 else 12),
            Shader.TileMode.CLAMP
        )

        silhouetteStrokePaint.strokeWidth = max(1.1f, 1.35f * scale)
        zoneStrokePaint.strokeWidth = max(0.68f, 0.78f * scale)
        workedZoneStrokePaint.strokeWidth = max(0.90f, 1.05f * scale)
        selectedStrokePaint.strokeWidth = max(1.85f, 2.2f * scale)
        detailLinePaint.strokeWidth = max(0.75f, 0.85f * scale)
        fiberLinePaint.strokeWidth = max(0.55f, 0.65f * scale)
        labelPaint.textSize = 11.2f * scale
        legendPaint.textSize = 10.2f * scale

        val clip = Region(0, 0, w, h)

        frontSilhouetteTransformedPaths.clear()
        for (base in frontSilhouetteBasePaths) {
            frontSilhouetteTransformedPaths.add(Path().also { base.transform(sceneMatrix, it) })
        }
        backSilhouetteTransformedPaths.clear()
        for (base in backSilhouetteBasePaths) {
            backSilhouetteTransformedPaths.add(Path().also { base.transform(sceneMatrix, it) })
        }
        detailTransformedLines.clear()
        for (base in detailBaseLines) {
            detailTransformedLines.add(Path().also { base.transform(sceneMatrix, it) })
        }
        fiberTransformedLines.clear()
        for (base in fiberBaseLines) {
            fiberTransformedLines.add(Path().also { base.transform(sceneMatrix, it) })
        }
        for (zone in zones) {
            zone.basePath.transform(sceneMatrix, zone.transformedPath)
            zone.hitRegion.setPath(zone.transformedPath, clip)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width == 0 || height == 0) return

        drawSceneText(canvas, context.getString(R.string.muscle_map_front), FRONT_CX, 15f, labelPaint)
        drawSceneText(canvas, context.getString(R.string.muscle_map_back), BACK_CX, 15f, labelPaint)

        // 1. Base anatomical plate silhouettes (head, ears, body, hands, feet)
        for (p in frontSilhouetteTransformedPaths) {
            canvas.drawPath(p, silhouetteFillPaint)
            canvas.drawPath(p, silhouetteStrokePaint)
        }
        for (p in backSilhouetteTransformedPaths) {
            canvas.drawPath(p, silhouetteFillPaint)
            canvas.drawPath(p, silhouetteStrokePaint)
        }

        // 2. Individually separated anatomical muscle bellies
        for (zone in zones) {
            val sets = getEffectiveSets(zone.group)
            val worked = sets > 0.0 && maxEffectiveSets > 0.0
            zoneFillPaint.color = computeFillColor(sets)
            canvas.drawPath(zone.transformedPath, zoneFillPaint)
            if (worked) {
                canvas.drawPath(zone.transformedPath, zoneHighlightPaint)
                val borderColor = if (isDarkSurface) {
                    ColorUtils.blendARGB(computeStrokeAccent(sets), 0xFFFFFFFF.toInt(), 0.42f)
                } else {
                    ColorUtils.blendARGB(computeStrokeAccent(sets), 0xFF18181B.toInt(), 0.55f)
                }
                workedZoneStrokePaint.color = ColorUtils.setAlphaComponent(borderColor, 220)
                canvas.drawPath(zone.transformedPath, workedZoneStrokePaint)
            } else {
                canvas.drawPath(zone.transformedPath, zoneStrokePaint)
            }
        }

        // 3. Fine anatomical fiber striations & skeletal landmarks
        for (line in fiberTransformedLines) {
            canvas.drawPath(line, fiberLinePaint)
        }
        for (line in detailTransformedLines) {
            canvas.drawPath(line, detailLinePaint)
        }

        // 4. Crisp outer contour pass so silhouettes stay razor-sharp above zone edges
        for (p in frontSilhouetteTransformedPaths) {
            canvas.drawPath(p, silhouetteStrokePaint)
        }
        for (p in backSilhouetteTransformedPaths) {
            canvas.drawPath(p, silhouetteStrokePaint)
        }

        // 5. Active selection highlight across all bellies belonging to selected MuscleGroup
        selectedMuscle?.let { active ->
            for (zone in zones) {
                if (zone.group == active) {
                    canvas.drawPath(zone.transformedPath, selectedStrokePaint)
                }
            }
        }

        drawIntensityLegend(canvas)
    }

    private fun drawSceneText(canvas: Canvas, text: String, sceneX: Float, sceneY: Float, paint: Paint) {
        tempPoint[0] = sceneX
        tempPoint[1] = sceneY
        sceneMatrix.mapPoints(tempPoint)
        canvas.drawText(text, tempPoint[0], tempPoint[1], paint)
    }

    private fun drawIntensityLegend(canvas: Canvas) {
        val yTop = 345f
        val boxSize = 9.5f
        val startX = 68f

        val lowLabel = context.getString(R.string.muscle_map_legend_low)
        val highLabel = context.getString(R.string.muscle_map_legend_high)

        legendPaint.textAlign = Paint.Align.RIGHT
        drawSceneText(canvas, lowLabel, startX - 6f, yTop + 8.5f, legendPaint)

        val levels = floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f)
        var x = startX
        val r = RectF()
        for (lvl in levels) {
            swatchPaint.color = colorForRatio(lvl)
            r.set(x, yTop, x + boxSize + 7f, yTop + boxSize)
            sceneMatrix.mapRect(r)
            val rad = r.height() * 0.4f
            canvas.drawRoundRect(r, rad, rad, swatchPaint)
            canvas.drawRoundRect(r, rad, rad, zoneStrokePaint)
            x += boxSize + 11f
        }

        legendPaint.textAlign = Paint.Align.LEFT
        drawSceneText(canvas, highLabel, x + 2f, yTop + 8.5f, legendPaint)

        legendPaint.textAlign = Paint.Align.RIGHT
        drawSceneText(
            canvas,
            context.getString(R.string.muscle_map_tap_hint),
            SCENE_WIDTH - 14f,
            yTop + 8.5f,
            legendPaint
        )
    }

    private fun getEffectiveSets(group: MuscleGroup): Double =
        max(0.0, effectiveSets[group] ?: 0.0)

    private fun computeFillColor(sets: Double): Int {
        if (sets <= 0.0 || maxEffectiveSets <= 0.0) return colorForRatio(0f)
        val ratio = min(1.0, max(0.14, sets / maxEffectiveSets)).toFloat()
        return colorForRatio(ratio * animProgress)
    }

    private fun computeStrokeAccent(sets: Double): Int {
        if (sets <= 0.0 || maxEffectiveSets <= 0.0) return colorInnerContour
        val ratio = min(1.0, max(0.14, sets / maxEffectiveSets)).toFloat() * animProgress
        return when {
            ratio < 0.30f -> colorAccentLow
            ratio < 0.65f -> colorAccentMid
            else -> colorAccentHigh
        }
    }

    private fun colorForRatio(ratio: Float): Int {
        if (ratio <= 0.01f) return colorInactiveZoneFill
        val base = if (isDarkSurface) colorBaseBodyFill else 0xFFFFFFFF.toInt()
        return when {
            ratio < 0.30f -> {
                val t = ratio / 0.30f
                val softLow = ColorUtils.blendARGB(base, colorAccentLow, if (isDarkSurface) 0.44f else 0.34f)
                val fullLow = ColorUtils.blendARGB(base, colorAccentLow, if (isDarkSurface) 0.84f else 0.72f)
                ColorUtils.blendARGB(softLow, fullLow, t)
            }
            ratio < 0.65f -> {
                val t = (ratio - 0.30f) / 0.35f
                val softMid = ColorUtils.blendARGB(base, colorAccentMid, if (isDarkSurface) 0.62f else 0.56f)
                val fullMid = ColorUtils.blendARGB(base, colorAccentMid, if (isDarkSurface) 0.94f else 0.88f)
                ColorUtils.blendARGB(softMid, fullMid, t)
            }
            else -> {
                val t = (ratio - 0.65f) / 0.35f
                val softHigh = ColorUtils.blendARGB(base, colorAccentHigh, if (isDarkSurface) 0.76f else 0.70f)
                ColorUtils.blendARGB(softHigh, colorAccentHigh, t)
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchDownX = event.x
                touchDownY = event.y
                return true
            }
            MotionEvent.ACTION_UP -> {
                val dx = event.x - touchDownX
                val dy = event.y - touchDownY
                val slop = 18f * resources.displayMetrics.density
                if (dx * dx + dy * dy <= slop * slop) {
                    val hit = findMuscleAt(event.x, event.y)
                    if (hit != null) {
                        UiHelper.vibrateClick(context)
                        selectedMuscle = hit
                        invalidate()
                        performClick()
                        listener?.onMuscleSelected(hit)
                        return true
                    }
                }
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean = super.performClick()

    private fun findMuscleAt(x: Float, y: Float): MuscleGroup? {
        val ix = x.roundToInt()
        val iy = y.roundToInt()
        for (i in zones.indices.reversed()) {
            val zone = zones[i]
            if (zone.hitRegion.contains(ix, iy)) {
                return zone.group
            }
        }
        val maxDistPx = 20f * resources.displayMetrics.density
        var bestDistSq = maxDistPx * maxDistPx
        var best: MuscleGroup? = null
        for (zone in zones) {
            tempPoint[0] = zone.baseCenterX
            tempPoint[1] = zone.baseCenterY
            sceneMatrix.mapPoints(tempPoint)
            val dx = x - tempPoint[0]
            val dy = y - tempPoint[1]
            val dSq = dx * dx + dy * dy
            if (dSq < bestDistSq) {
                bestDistSq = dSq
                best = zone.group
            }
        }
        return best
    }

    private fun buildGeometry() {
        zones.clear()
        frontSilhouetteBasePaths.clear()
        backSilhouetteBasePaths.clear()
        detailBaseLines.clear()
        fiberBaseLines.clear()

        val female = silhouette == BodySilhouette.FEMALE
        addAnatomicalSilhouette(FRONT_CX, true, female)
        addAnatomicalSilhouette(BACK_CX, false, female)

        buildFrontZones(FRONT_CX, female)
        buildBackZones(BACK_CX, female)
    }

    // ==================== FULL-BODY ANATOMICAL SILHOUETTES (MALE & FEMALE) ====================

    private fun addAnatomicalSilhouette(cx: Float, isFront: Boolean, female: Boolean) {
        val target = if (isFront) frontSilhouetteBasePaths else backSilhouetteBasePaths

        // 1. Cranium, jawline & chin (natural human proportions: ~7.5 heads tall)
        val headW = if (female) 10.2f else 11.4f
        val jawW = if (female) 7.6f else 9.4f
        val chinY = if (female) 51.5f else 52.8f

        val head = Path().apply {
            moveTo(cx, 23.0f)
            cubicTo(cx + headW * 0.90f, 23.0f, cx + headW * 1.12f, 30.0f, cx + headW * 1.02f, 38.8f)
            cubicTo(cx + jawW * 1.10f, 45.8f, cx + jawW * 0.58f, chinY - 0.8f, cx, chinY)
            cubicTo(cx - jawW * 0.58f, chinY - 0.8f, cx - jawW * 1.10f, 45.8f, cx - headW * 1.02f, 38.8f)
            cubicTo(cx - headW * 1.12f, 30.0f, cx - headW * 0.90f, 23.0f, cx, 23.0f)
            close()
        }
        target.add(head)

        // Clean minimalist anatomical head silhouette (no facial lines, no hair bun/ponytail)
        val headDetail = Path().apply {
            for (s in intArrayOf(-1, 1)) {
                moveTo(cx + s * (headW * 0.98f), 35.8f)
                cubicTo(cx + s * (headW * 1.24f), 36.2f, cx + s * (headW * 1.22f), 42.2f, cx + s * (jawW * 1.00f), 43.0f)
            }
        }
        detailBaseLines.add(headDetail)

        // 2. Proportions for athletic Male (V-taper, broad shoulders) vs Female (defined waist, balanced hips)
        val neckW = if (female) 5.2f else 7.0f
        val trapX = if (female) 23.5f else 30.0f
        val trapY = if (female) 66.8f else 65.5f
        val deltOut = if (female) 38.2f else 46.8f
        val elbowOut = if (female) 42.8f else 51.0f
        val forearmOut = if (female) 47.0f else 55.6f
        val wristOut = if (female) 48.2f else 56.6f
        val wristIn = if (female) 41.8f else 49.0f
        val elbowIn = if (female) 33.4f else 38.8f
        val axillaX = if (female) 23.5f else 29.8f
        val ribX = if (female) 19.6f else 25.5f
        val waistX = if (female) 14.5f else 20.4f
        val hipTopX = if (female) 24.4f else 22.8f
        val hipMaxX = if (female) 28.8f else 25.8f
        val thighMidX = if (female) 25.4f else 25.5f
        val kneeOutX = if (female) 18.2f else 19.8f
        val calfOutX = if (female) 19.2f else 21.4f
        val ankleOutX = if (female) 13.4f else 14.8f
        val footOutX = if (female) 20.2f else 22.4f
        val footInX = if (female) 7.2f else 7.8f
        val ankleInX = if (female) 7.6f else 8.2f
        val calfInX = 6.0f
        val kneeInX = if (female) 6.2f else 6.8f
        val thighInX = if (female) 3.2f else 3.6f

        val body = Path().apply {
            moveTo(cx - neckW, chinY - 2.6f)
            cubicTo(cx - neckW - 1.0f, 58.0f, cx - trapX * 0.62f, 61.5f, cx - trapX, trapY)
            cubicTo(cx - deltOut * 0.90f, 70.0f, cx - deltOut, 77.5f, cx - deltOut, 88.5f)
            cubicTo(cx - deltOut - 0.8f, 102.0f, cx - elbowOut, 118.0f, cx - elbowOut, 130.5f)
            cubicTo(cx - forearmOut, 142.0f, cx - forearmOut * 1.01f, 155.5f, cx - wristOut, 168.5f)
            cubicTo(cx - wristOut - 3.6f, 173.5f, cx - wristOut - 5.2f, 181.5f, cx - wristOut - 3.8f, 189.0f)
            cubicTo(cx - wristOut - 2.6f, 191.2f, cx - wristOut - 0.5f, 189.2f, cx - wristOut - 0.8f, 183.5f)
            cubicTo(cx - wristOut + 1.4f, 192.5f, cx - wristOut + 4.0f, 192.8f, cx - wristOut + 3.8f, 183.0f)
            cubicTo(cx - wristIn - 0.2f, 185.0f, cx - wristIn + 2.8f, 182.0f, cx - wristIn + 2.4f, 175.0f)
            cubicTo(cx - wristIn + 1.8f, 171.2f, cx - wristIn, 169.5f, cx - wristIn, 167.0f)
            cubicTo(cx - wristIn + 2.2f, 154.0f, cx - elbowIn - 2.5f, 140.5f, cx - elbowIn, 129.0f)
            cubicTo(cx - elbowIn + 3.2f, 116.0f, cx - axillaX - 2.4f, 102.0f, cx - axillaX, 94.0f)
            cubicTo(cx - ribX, 107.0f, cx - waistX - 1.2f, 120.0f, cx - waistX, 130.5f)
            cubicTo(cx - waistX - 1.6f, 140.0f, cx - hipTopX, 147.5f, cx - hipMaxX, 164.0f)
            cubicTo(cx - hipMaxX - 0.4f, 178.0f, cx - thighMidX, 195.0f, cx - kneeOutX - 1.8f, 218.0f)
            cubicTo(cx - kneeOutX, 226.5f, cx - kneeOutX - 0.6f, 234.5f, cx - calfOutX, 246.5f)
            cubicTo(cx - calfOutX - 0.8f, 259.5f, cx - ankleOutX - 3.0f, 279.0f, cx - ankleOutX, 298.5f)
            cubicTo(cx - footOutX, 307.5f, cx - footOutX - 1.0f, 319.0f, cx - footOutX + 5.0f, 321.5f)
            cubicTo(cx - footInX - 3.8f, 323.0f, cx - footInX, 319.5f, cx - ankleInX, 300.5f)
            cubicTo(cx - ankleInX + 1.0f, 281.0f, cx - calfInX, 263.0f, cx - calfInX, 246.5f)
            cubicTo(cx - kneeInX, 235.5f, cx - kneeInX - 0.4f, 226.0f, cx - thighInX - 3.0f, 213.0f)
            cubicTo(cx - thighInX, 196.5f, cx - 2.2f, 181.0f, cx - 1.6f, 171.5f)
            cubicTo(cx - 0.6f, 169.8f, cx + 0.6f, 169.8f, cx + 1.6f, 171.5f)
            cubicTo(cx + 2.2f, 181.0f, cx + thighInX, 196.5f, cx + thighInX + 3.0f, 213.0f)
            cubicTo(cx + kneeInX + 0.4f, 226.0f, cx + kneeInX, 235.5f, cx + calfInX, 246.5f)
            cubicTo(cx + calfInX, 263.0f, cx + ankleInX - 1.0f, 281.0f, cx + ankleInX, 300.5f)
            cubicTo(cx + footInX, 319.5f, cx + footInX + 3.8f, 323.0f, cx + footOutX - 5.0f, 321.5f)
            cubicTo(cx + footOutX + 1.0f, 319.0f, cx + footOutX, 307.5f, cx + ankleOutX, 298.5f)
            cubicTo(cx + ankleOutX + 3.0f, 279.0f, cx + calfOutX + 0.8f, 259.5f, cx + calfOutX, 246.5f)
            cubicTo(cx + kneeOutX + 0.6f, 234.5f, cx + kneeOutX, 226.5f, cx + kneeOutX + 1.8f, 218.0f)
            cubicTo(cx + thighMidX, 195.0f, cx + hipMaxX + 0.4f, 178.0f, cx + hipMaxX, 164.0f)
            cubicTo(cx + hipTopX, 147.5f, cx + waistX + 1.6f, 140.0f, cx + waistX, 130.5f)
            cubicTo(cx + waistX + 1.2f, 120.0f, cx + ribX, 107.0f, cx + axillaX, 94.0f)
            cubicTo(cx + axillaX + 2.4f, 102.0f, cx + elbowIn - 3.2f, 116.0f, cx + elbowIn, 129.0f)
            cubicTo(cx + elbowIn + 2.5f, 140.5f, cx + wristIn - 2.2f, 154.0f, cx + wristIn, 167.0f)
            cubicTo(cx + wristIn, 169.5f, cx + wristIn - 1.8f, 171.2f, cx + wristIn - 2.4f, 175.0f)
            cubicTo(cx + wristIn - 2.8f, 182.0f, cx + wristIn + 0.2f, 185.0f, cx + wristOut - 3.8f, 183.0f)
            cubicTo(cx + wristOut - 4.0f, 192.8f, cx + wristOut - 1.4f, 192.5f, cx + wristOut + 0.8f, 183.5f)
            cubicTo(cx + wristOut + 0.5f, 189.2f, cx + wristOut + 2.6f, 191.2f, cx + wristOut + 3.8f, 189.0f)
            cubicTo(cx + wristOut + 5.2f, 181.5f, cx + wristOut + 3.6f, 173.5f, cx + wristOut, 168.5f)
            cubicTo(cx + forearmOut * 1.01f, 155.5f, cx + forearmOut, 142.0f, cx + elbowOut, 130.5f)
            cubicTo(cx + elbowOut, 118.0f, cx + deltOut + 0.8f, 102.0f, cx + deltOut, 88.5f)
            cubicTo(cx + deltOut, 77.5f, cx + deltOut * 0.90f, 70.0f, cx + trapX, trapY)
            cubicTo(cx + trapX * 0.62f, 61.5f, cx + neckW + 1.0f, 58.0f, cx + neckW, chinY - 2.6f)
            close()
        }
        target.add(body)

        // Skeletal landmarks & joint creases
        val landmarks = Path()
        if (isFront) {
            val clavEnd = if (female) 22.0f else 27.8f
            landmarks.moveTo(cx - 2.0f, 68.5f)
            landmarks.quadTo(cx - clavEnd * 0.52f, 66.2f, cx - clavEnd, 70.0f)
            landmarks.moveTo(cx + 2.0f, 68.5f)
            landmarks.quadTo(cx + clavEnd * 0.52f, 66.2f, cx + clavEnd, 70.0f)
            landmarks.moveTo(cx - 2.2f, 68.8f)
            landmarks.quadTo(cx, 70.5f, cx + 2.2f, 68.8f)
            for (s in intArrayOf(-1, 1)) {
                val kx = cx + s * (if (female) 12.2f else 13.4f)
                landmarks.moveTo(kx - 3.6f, 227.5f)
                landmarks.quadTo(kx, 224.2f, kx + 3.6f, 227.5f)
                landmarks.moveTo(kx - 2.9f, 236.0f)
                landmarks.quadTo(kx, 238.2f, kx + 2.9f, 236.0f)
                landmarks.moveTo(cx + s * (ankleInX + 1.5f), 309.5f)
                landmarks.quadTo(cx + s * (footOutX - 4.5f), 311.5f, cx + s * (footOutX - 2.0f), 316.5f)
                landmarks.moveTo(cx + s * wristIn, 167.2f)
                landmarks.lineTo(cx + s * wristOut, 168.4f)
                landmarks.moveTo(cx + s * (elbowIn + 0.5f), 129.0f)
                landmarks.quadTo(cx + s * ((elbowIn + elbowOut) * 0.5f), 131.5f, cx + s * (elbowOut - 1.5f), 130.0f)
            }
        } else {
            for (s in intArrayOf(-1, 1)) {
                val kx = cx + s * (if (female) 12.2f else 13.4f)
                landmarks.moveTo(kx - 4.0f, 231.0f)
                landmarks.quadTo(kx, 233.0f, kx + 4.0f, 231.0f)
                val ax = cx + s * (if (female) 10.6f else 11.5f)
                landmarks.moveTo(ax - 1.5f, 275.0f)
                landmarks.quadTo(ax, 286.0f, ax - 0.8f, 305.0f)
                landmarks.moveTo(ax + 1.5f, 275.0f)
                landmarks.quadTo(ax, 286.0f, ax + 0.8f, 305.0f)
                landmarks.moveTo(cx + s * wristIn, 167.2f)
                landmarks.lineTo(cx + s * wristOut, 168.4f)
                landmarks.moveTo(cx + s * (elbowIn + 1.2f), 129.5f)
                landmarks.quadTo(cx + s * ((elbowIn + elbowOut) * 0.5f), 132.2f, cx + s * (elbowOut - 2.0f), 129.5f)
            }
            landmarks.moveTo(cx, 62.0f)
            landmarks.lineTo(cx, 152.0f)
        }
        detailBaseLines.add(landmarks)
    }

    // ==================== FRONT MUSCLE ZONES (SEPARATED ANATOMICAL BELLIES) ====================

    private fun buildFrontZones(cx: Float, female: Boolean) {
        val nW = if (female) 5.2f else 6.9f
        val nBase = if (female) 7.2f else 9.6f
        for (s in intArrayOf(-1, 1)) {
            val scm = Path().apply {
                moveTo(cx + s * 0.6f, 52.0f)
                cubicTo(cx + s * (nW * 0.72f), 51.2f, cx + s * nW, 52.0f, cx + s * (nW * 1.15f), 59.0f)
                cubicTo(cx + s * nBase, 64.5f, cx + s * (nBase * 0.65f), 68.0f, cx + s * 1.4f, 67.8f)
                cubicTo(cx + s * 0.8f, 62.0f, cx + s * 0.6f, 56.5f, cx + s * 0.6f, 52.0f)
                close()
            }
            zones.add(MuscleZone(MuscleGroup.NECK, true, scm, cx + s * (nW * 0.58f), 60.0f))
        }

        val segTopW = if (female) 10.6f else 13.0f
        val segMidW = if (female) 9.8f else 12.2f
        val segBotW = if (female) 8.8f else 11.0f
        for (s in intArrayOf(-1, 1)) {
            val ab1 = Path().apply {
                moveTo(cx + s * 0.9f, 105.0f)
                cubicTo(cx + s * (segTopW * 0.55f), 104.2f, cx + s * segTopW, 105.8f, cx + s * segTopW, 111.5f)
                cubicTo(cx + s * (segTopW * 0.96f), 116.8f, cx + s * (segTopW * 0.52f), 117.6f, cx + s * 0.9f, 117.0f)
                close()
            }
            zones.add(MuscleZone(MuscleGroup.ABS_CORE, true, ab1, cx + s * (segTopW * 0.5f), 111.0f))

            val ab2 = Path().apply {
                moveTo(cx + s * 0.9f, 118.4f)
                cubicTo(cx + s * (segMidW * 0.52f), 118.2f, cx + s * segMidW, 119.5f, cx + s * segMidW, 125.0f)
                cubicTo(cx + s * (segMidW * 0.95f), 130.5f, cx + s * (segMidW * 0.52f), 131.5f, cx + s * 0.9f, 130.8f)
                close()
            }
            zones.add(MuscleZone(MuscleGroup.ABS_CORE, true, ab2, cx + s * (segMidW * 0.5f), 124.5f))

            val ab3 = Path().apply {
                moveTo(cx + s * 0.9f, 132.2f)
                cubicTo(cx + s * (segBotW * 0.52f), 132.0f, cx + s * segBotW, 133.2f, cx + s * segBotW, 139.2f)
                cubicTo(cx + s * (segBotW * 0.92f), 144.8f, cx + s * (segBotW * 0.48f), 146.2f, cx + s * 0.9f, 145.6f)
                close()
            }
            zones.add(MuscleZone(MuscleGroup.ABS_CORE, true, ab3, cx + s * (segBotW * 0.5f), 139.0f))

            val ab4 = Path().apply {
                moveTo(cx + s * 0.9f, 147.0f)
                cubicTo(cx + s * (segBotW * 0.48f), 147.0f, cx + s * (segBotW * 0.88f), 147.5f, cx + s * (segBotW * 0.80f), 154.5f)
                cubicTo(cx + s * (segBotW * 0.46f), 162.5f, cx + s * 1.8f, 166.5f, cx + s * 0.7f, 167.2f)
                close()
            }
            zones.add(MuscleZone(MuscleGroup.ABS_CORE, true, ab4, cx + s * (segBotW * 0.4f), 156.5f))

            val obInTop = segTopW + 1.0f
            val obOutTop = if (female) 18.8f else 24.4f
            val obOutWaist = if (female) 14.5f else 20.2f
            val obOutHip = if (female) 22.8f else 22.4f
            val oblique = Path().apply {
                moveTo(cx + s * obInTop, 106.5f)
                cubicTo(cx + s * (obInTop + 3.8f), 107.8f, cx + s * obOutTop, 110.5f, cx + s * obOutTop, 117.5f)
                cubicTo(cx + s * obOutWaist, 128.0f, cx + s * (obOutWaist + 2.8f), 140.5f, cx + s * obOutHip, 152.5f)
                cubicTo(cx + s * (segBotW + 5.2f), 158.8f, cx + s * (segBotW + 1.2f), 159.2f, cx + s * (segBotW + 0.4f), 155.5f)
                cubicTo(cx + s * (segMidW + 1.0f), 137.0f, cx + s * (segTopW + 1.0f), 120.5f, cx + s * obInTop, 106.5f)
                close()
            }
            zones.add(MuscleZone(MuscleGroup.ABS_CORE, true, oblique, cx + s * ((obInTop + obOutWaist) * 0.5f), 133f))

            val absDetail = Path().apply {
                moveTo(cx + s * (obOutWaist + 0.5f), 116.0f)
                lineTo(cx + s * (segTopW + 1.8f), 119.5f)
                moveTo(cx + s * (obOutWaist + 0.2f), 127.0f)
                lineTo(cx + s * (segMidW + 1.6f), 130.0f)
            }
            fiberBaseLines.add(absDetail)
        }
        detailBaseLines.add(Path().apply { addCircle(cx, 147.2f, 1.15f, Path.Direction.CW) })

        for (s in intArrayOf(-1, 1)) {
            val trIn = if (female) 6.8f else 9.2f
            val trOut = if (female) 23.2f else 29.8f
            val frontTrap = Path().apply {
                moveTo(cx + s * trIn, 58.2f)
                cubicTo(cx + s * (trIn + 5.8f), 61.2f, cx + s * (trOut - 4.0f), 63.8f, cx + s * trOut, 67.5f)
                cubicTo(cx + s * (trOut - 4.8f), 69.8f, cx + s * (trIn + 4.2f), 68.5f, cx + s * (trIn + 0.4f), 66.8f)
                close()
            }
            zones.add(MuscleZone(MuscleGroup.UPPER_BACK_LATS, true, frontTrap, cx + s * ((trIn + trOut) * 0.5f), 64.5f))

            val latTopX = if (female) 23.0f else 29.2f
            val latBotX = if (female) 18.0f else 23.8f
            val frontLatWing = Path().apply {
                moveTo(cx + s * (latTopX - 2.6f), 93.0f)
                cubicTo(cx + s * latTopX, 95.8f, cx + s * (latTopX - 1.2f), 106.5f, cx + s * latBotX, 117.5f)
                cubicTo(cx + s * (latBotX - 4.5f), 112.5f, cx + s * (latTopX - 5.5f), 102.5f, cx + s * (latTopX - 2.6f), 93.0f)
                close()
            }
            zones.add(MuscleZone(MuscleGroup.UPPER_BACK_LATS, true, frontLatWing, cx + s * (latTopX - 2.5f), 105.0f))

            val pecOut = if (female) 22.8f else 27.6f
            val pecUpper = Path().apply {
                moveTo(cx + s * 1.4f, 72.2f)
                cubicTo(cx + s * (pecOut * 0.42f), 70.0f, cx + s * (pecOut * 0.84f), 71.2f, cx + s * pecOut, 76.2f)
                cubicTo(cx + s * (pecOut * 0.86f), 80.5f, cx + s * (pecOut * 0.45f), 81.2f, cx + s * 1.4f, 80.5f)
                close()
            }
            zones.add(MuscleZone(MuscleGroup.CHEST, true, pecUpper, cx + s * (pecOut * 0.5f), 76.2f))

            val pecLower = Path().apply {
                moveTo(cx + s * 1.4f, 81.6f)
                cubicTo(cx + s * (pecOut * 0.46f), 82.0f, cx + s * (pecOut * 0.88f), 81.5f, cx + s * (pecOut * 1.01f), 78.8f)
                cubicTo(cx + s * (pecOut * 1.04f), 88.0f, cx + s * (pecOut * 0.94f), 97.5f, cx + s * (pecOut * 0.72f), 102.5f)
                cubicTo(cx + s * (pecOut * 0.42f), 105.0f, cx + s * 3.8f, 103.5f, cx + s * 1.4f, 97.8f)
                close()
            }
            zones.add(MuscleZone(MuscleGroup.CHEST, true, pecLower, cx + s * (pecOut * 0.52f), 92.5f))

            val fdIn = if (female) 21.2f else 25.8f
            val fdOut = if (female) 31.8f else 38.6f
            val frontDelt = Path().apply {
                moveTo(cx + s * fdIn, 68.8f)
                cubicTo(cx + s * (fdIn + 6.8f), 69.2f, cx + s * fdOut, 74.5f, cx + s * fdOut, 83.8f)
                cubicTo(cx + s * (fdOut - 1.4f), 91.5f, cx + s * (fdIn + 4.8f), 95.8f, cx + s * (fdIn + 1.5f), 92.8f)
                cubicTo(cx + s * (fdIn + 0.8f), 83.5f, cx + s * fdIn, 75.8f, cx + s * fdIn, 68.8f)
                close()
            }
            zones.add(MuscleZone(MuscleGroup.FRONT_DELTS, true, frontDelt, cx + s * ((fdIn + fdOut) * 0.5f), 82.0f))

            val sdIn = if (female) 30.2f else 36.8f
            val sdOut = if (female) 38.2f else 46.8f
            val sideDelt = Path().apply {
                moveTo(cx + s * sdIn, 70.5f)
                cubicTo(cx + s * (sdOut - 1.5f), 72.5f, cx + s * sdOut, 81.0f, cx + s * (sdOut - 0.5f), 92.0f)
                cubicTo(cx + s * (sdOut - 2.2f), 97.5f, cx + s * (sdIn + 2.5f), 98.8f, cx + s * (sdIn + 0.8f), 95.0f)
                cubicTo(cx + s * (sdIn + 1.0f), 85.5f, cx + s * sdIn, 77.8f, cx + s * sdIn, 70.5f)
                close()
            }
            zones.add(MuscleZone(MuscleGroup.SIDE_DELTS, true, sideDelt, cx + s * ((sdIn + sdOut) * 0.5f), 85.0f))

            val biInTop = if (female) 24.4f else 30.4f
            val biOutTop = if (female) 37.8f else 46.2f
            val biOutBot = if (female) 42.2f else 50.6f
            val biInBot = if (female) 33.4f else 38.8f
            val bicep = Path().apply {
                moveTo(cx + s * biInTop, 94.5f)
                cubicTo(cx + s * (biOutTop - 3.6f), 93.8f, cx + s * biOutTop, 97.5f, cx + s * (biOutTop + 2.0f), 108.5f)
                cubicTo(cx + s * (biOutBot + 0.8f), 119.0f, cx + s * biOutBot, 127.2f, cx + s * (biInBot + 4.8f), 130.0f)
                cubicTo(cx + s * biInBot, 129.0f, cx + s * (biInTop + 3.6f), 118.0f, cx + s * biInTop, 94.5f)
                close()
            }
            zones.add(MuscleZone(MuscleGroup.BICEPS, true, bicep, cx + s * ((biInTop + biOutBot) * 0.5f), 112.0f))

            val faInTop = biInBot
            val faOutTop = biOutBot
            val faOutMid = if (female) 46.8f else 55.2f
            val faOutBot = if (female) 48.0f else 56.2f
            val faInBot = if (female) 41.8f else 49.0f
            val brachio = Path().apply {
                moveTo(cx + s * ((faInTop + faOutTop) * 0.5f), 129.5f)
                cubicTo(cx + s * (faOutTop - 1.5f), 127.5f, cx + s * (faOutTop + 1.8f), 131.5f, cx + s * faOutMid, 144.0f)
                cubicTo(cx + s * (faOutMid + 1.0f), 154.5f, cx + s * faOutBot, 163.0f, cx + s * (faOutBot - 1.0f), 167.8f)
                cubicTo(cx + s * (faInBot + 3.2f), 168.0f, cx + s * ((faInTop + faOutMid) * 0.5f), 149.0f, cx + s * ((faInTop + faOutTop) * 0.5f), 129.5f)
                close()
            }
            zones.add(MuscleZone(MuscleGroup.FOREARMS, true, brachio, cx + s * (faOutMid - 2.5f), 148.0f))

            val flexors = Path().apply {
                moveTo(cx + s * faInTop, 129.5f)
                cubicTo(cx + s * ((faInTop + faOutTop) * 0.5f), 129.5f, cx + s * ((faInTop + faOutMid) * 0.5f), 149.0f, cx + s * (faInBot + 3.2f), 167.8f)
                cubicTo(cx + s * faInBot, 168.0f, cx + s * (faInBot - 2.5f), 151.0f, cx + s * (faInTop + 1.0f), 138.0f)
                close()
            }
            zones.add(MuscleZone(MuscleGroup.FOREARMS, true, flexors, cx + s * (faInBot + 0.5f), 149.0f))

            val qInTop = if (female) 11.2f else 11.8f
            val qOutTop = if (female) 28.0f else 25.4f
            val qOutMid = if (female) 26.2f else 25.8f
            val qOutBot = if (female) 18.8f else 20.2f
            val qInBot = if (female) 6.8f else 7.4f
            val qMidX = (qInTop + qOutTop) * 0.50f

            val vastLat = Path().apply {
                moveTo(cx + s * (qMidX + 1.6f), 164.0f)
                cubicTo(cx + s * (qOutTop - 3.2f), 162.5f, cx + s * qOutTop, 166.5f, cx + s * qOutTop, 178.0f)
                cubicTo(cx + s * qOutMid, 194.0f, cx + s * (qOutBot + 3.5f), 210.0f, cx + s * qOutBot, 222.0f)
                cubicTo(cx + s * (qOutBot - 2.8f), 223.8f, cx + s * (qMidX + 0.2f), 205.0f, cx + s * (qMidX + 1.6f), 164.0f)
                close()
            }
            zones.add(MuscleZone(MuscleGroup.QUADS, true, vastLat, cx + s * (qOutMid - 3.5f), 192.0f))

            val rectFem = Path().apply {
                moveTo(cx + s * (qInTop + 1.8f), 163.5f)
                cubicTo(cx + s * (qMidX + 1.2f), 163.0f, cx + s * (qMidX + 1.8f), 182.0f, cx + s * (qOutBot - 2.6f), 222.0f)
                cubicTo(cx + s * ((qInBot + qOutBot) * 0.5f), 224.8f, cx + s * (qInBot + 3.8f), 224.0f, cx + s * (qInBot + 3.4f), 218.0f)
                cubicTo(cx + s * (qInTop + 0.5f), 194.0f, cx + s * (qInTop + 0.4f), 175.0f, cx + s * (qInTop + 1.8f), 163.5f)
                close()
            }
            zones.add(MuscleZone(MuscleGroup.QUADS, true, rectFem, cx + s * (qMidX - 1.5f), 193.0f))

            val vastMed = Path().apply {
                moveTo(cx + s * (qInTop - 0.5f), 188.0f)
                cubicTo(cx + s * (qInTop + 1.8f), 192.0f, cx + s * (qInBot + 3.5f), 208.0f, cx + s * (qInBot + 3.4f), 221.5f)
                cubicTo(cx + s * (qInBot + 1.5f), 224.2f, cx + s * (qInBot - 0.6f), 222.5f, cx + s * qInBot, 216.0f)
                cubicTo(cx + s * (qInBot - 0.4f), 204.0f, cx + s * (qInTop - 1.4f), 194.0f, cx + s * (qInTop - 0.5f), 188.0f)
                close()
            }
            zones.add(MuscleZone(MuscleGroup.QUADS, true, vastMed, cx + s * (qInBot + 1.8f), 209.0f))

            val adductor = Path().apply {
                moveTo(cx + s * 1.8f, 170.0f)
                cubicTo(cx + s * 6.8f, 166.5f, cx + s * (qInTop + 1.0f), 164.5f, cx + s * (qInTop + 1.0f), 170.5f)
                cubicTo(cx + s * (qInTop - 0.8f), 182.0f, cx + s * (qInTop - 1.2f), 194.0f, cx + s * (qInBot + 0.2f), 207.0f)
                cubicTo(cx + s * 3.8f, 200.0f, cx + s * 2.2f, 184.0f, cx + s * 1.8f, 170.0f)
                close()
            }
            zones.add(MuscleZone(MuscleGroup.ADDUCTORS, true, adductor, cx + s * 6.4f, 185.0f))

            val cInTop = if (female) 6.6f else 7.0f
            val cOutTop = if (female) 18.0f else 19.6f
            val cOutMid = if (female) 19.2f else 21.2f
            val cOutBot = if (female) 13.8f else 15.2f
            val cInBot = if (female) 8.2f else 8.8f
            val calf = Path().apply {
                moveTo(cx + s * cInTop, 240.5f)
                cubicTo(cx + s * ((cInTop + cOutTop) * 0.5f), 238.5f, cx + s * cOutTop, 239.8f, cx + s * cOutMid, 249.5f)
                cubicTo(cx + s * (cOutMid + 0.5f), 262.0f, cx + s * (cOutBot + 2.6f), 279.5f, cx + s * cOutBot, 296.5f)
                cubicTo(cx + s * ((cInBot + cOutBot) * 0.5f), 298.2f, cx + s * cInBot, 297.5f, cx + s * cInBot, 295.5f)
                cubicTo(cx + s * (cInTop - 0.6f), 276.5f, cx + s * (cInTop - 0.8f), 258.0f, cx + s * cInTop, 240.5f)
                close()
            }
            zones.add(MuscleZone(MuscleGroup.CALVES, true, calf, cx + s * ((cInTop + cOutMid) * 0.5f), 267.0f))

            val fibers = Path().apply {
                moveTo(cx + s * 3.8f, 75.5f)
                lineTo(cx + s * (pecOut * 0.85f), 74.0f)
                moveTo(cx + s * 3.6f, 89.5f)
                quadTo(cx + s * (pecOut * 0.52f), 91.5f, cx + s * (pecOut * 0.90f), 86.2f)
                moveTo(cx + s * ((biInTop + biOutTop) * 0.5f), 98.5f)
                quadTo(cx + s * ((biInTop + biOutBot) * 0.5f + 1.2f), 112.5f, cx + s * (biInBot + 4.4f), 125.0f)
                moveTo(cx + s * ((cInTop + cOutTop) * 0.5f - 1.4f), 245.5f)
                lineTo(cx + s * ((cInBot + cOutBot) * 0.5f - 0.8f), 290.0f)
            }
            fiberBaseLines.add(fibers)
        }
    }

    // ==================== BACK MUSCLE ZONES (SEPARATED ANATOMICAL BELLIES) ====================

    private fun buildBackZones(cx: Float, female: Boolean) {
        val nW = if (female) 5.2f else 6.9f
        val backNeck = Path().apply {
            moveTo(cx - nW, 50.0f)
            cubicTo(cx - 2.5f, 49.0f, cx + 2.5f, 49.0f, cx + nW, 50.0f)
            cubicTo(cx + nW * 1.15f, 54.8f, cx + nW * 1.28f, 58.8f, cx + nW * 1.35f, 61.5f)
            cubicTo(cx + 3.0f, 60.2f, cx - 3.0f, 60.2f, cx - nW * 1.35f, 61.5f)
            cubicTo(cx - nW * 1.28f, 58.8f, cx - nW * 1.15f, 54.8f, cx - nW, 50.0f)
            close()
        }
        zones.add(MuscleZone(MuscleGroup.NECK, false, backNeck, cx, 55.5f))

        val trapShX = if (female) 19.2f else 23.8f
        val trapDiamond = Path().apply {
            moveTo(cx, 59.5f)
            cubicTo(cx + 6.5f, 60.8f, cx + trapShX * 0.72f, 64.0f, cx + trapShX, 70.0f)
            cubicTo(cx + trapShX * 0.74f, 83.5f, cx + 8.5f, 102.0f, cx, 118.0f)
            cubicTo(cx - 8.5f, 102.0f, cx - trapShX * 0.74f, 83.5f, cx - trapShX, 70.0f)
            cubicTo(cx - trapShX * 0.72f, 64.0f, cx - 6.5f, 60.8f, cx, 59.5f)
            close()
        }
        zones.add(MuscleZone(MuscleGroup.UPPER_BACK_LATS, false, trapDiamond, cx, 86.0f))

        val lbTopW = if (female) 11.4f else 14.6f
        val lbBotW = if (female) 14.2f else 16.4f
        for (s in intArrayOf(-1, 1)) {
            val erector = Path().apply {
                moveTo(cx + s * 0.8f, 128.0f)
                cubicTo(cx + s * (lbTopW * 0.65f), 127.0f, cx + s * lbTopW, 128.5f, cx + s * lbTopW, 134.0f)
                cubicTo(cx + s * lbBotW, 141.0f, cx + s * (lbBotW * 1.02f), 148.0f, cx + s * (lbBotW * 0.90f), 153.5f)
                cubicTo(cx + s * 5.2f, 155.8f, cx + s * 1.4f, 155.8f, cx + s * 0.8f, 153.0f)
                close()
            }
            zones.add(MuscleZone(MuscleGroup.LOWER_BACK, false, erector, cx + s * (lbTopW * 0.56f), 141.5f))
        }

        val trapFibers = Path().apply {
            moveTo(cx - trapShX * 0.65f, 75.5f)
            quadTo(cx, 78.0f, cx + trapShX * 0.65f, 75.5f)
            moveTo(cx - trapShX * 0.42f, 92.0f)
            quadTo(cx, 94.5f, cx + trapShX * 0.42f, 92.0f)
        }
        fiberBaseLines.add(trapFibers)

        for (s in intArrayOf(-1, 1)) {
            val latW = if (female) 24.0f else 30.6f
            val waistLatW = if (female) 14.2f else 19.2f
            val scapulaPlate = Path().apply {
                moveTo(cx + s * (trapShX * 0.94f), 71.0f)
                cubicTo(cx + s * (latW * 0.92f), 73.5f, cx + s * latW, 81.5f, cx + s * (latW * 0.96f), 90.0f)
                cubicTo(cx + s * (latW * 0.68f), 96.5f, cx + s * 11.2f, 98.5f, cx + s * (trapShX * 0.56f), 94.5f)
                cubicTo(cx + s * (trapShX * 0.72f), 85.0f, cx + s * (trapShX * 0.86f), 76.5f, cx + s * (trapShX * 0.94f), 71.0f)
                close()
            }
            zones.add(MuscleZone(MuscleGroup.UPPER_BACK_LATS, false, scapulaPlate, cx + s * (latW * 0.68f), 85.0f))

            val latWing = Path().apply {
                moveTo(cx + s * (latW * 0.96f), 91.2f)
                cubicTo(cx + s * (latW * 1.00f), 102.0f, cx + s * (waistLatW + 4.8f), 117.0f, cx + s * (waistLatW + 1.2f), 127.5f)
                cubicTo(cx + s * (waistLatW - 1.8f), 132.0f, cx + s * (waistLatW - 4.2f), 133.5f, cx + s * (lbTopW * 0.86f), 131.0f)
                cubicTo(cx + s * 6.5f, 127.5f, cx + s * 1.6f, 125.0f, cx + s * 0.9f, 120.5f)
                cubicTo(cx + s * 7.8f, 108.5f, cx + s * (trapShX * 0.56f), 99.5f, cx + s * (trapShX * 0.58f), 95.8f)
                cubicTo(cx + s * 11.8f, 99.5f, cx + s * (latW * 0.70f), 97.5f, cx + s * (latW * 0.96f), 91.2f)
                close()
            }
            zones.add(MuscleZone(MuscleGroup.UPPER_BACK_LATS, false, latWing, cx + s * (waistLatW * 0.88f), 113.0f))

            val rdIn = if (female) 21.0f else 25.4f
            val rdOut = if (female) 31.8f else 38.6f
            val rearDelt = Path().apply {
                moveTo(cx + s * rdIn, 69.2f)
                cubicTo(cx + s * (rdIn + 6.8f), 69.2f, cx + s * rdOut, 74.5f, cx + s * rdOut, 84.0f)
                cubicTo(cx + s * (rdOut - 1.6f), 91.5f, cx + s * (rdIn + 4.8f), 95.5f, cx + s * (rdIn + 1.5f), 92.5f)
                cubicTo(cx + s * (rdIn + 0.8f), 83.5f, cx + s * rdIn, 75.8f, cx + s * rdIn, 69.2f)
                close()
            }
            zones.add(MuscleZone(MuscleGroup.REAR_DELTS, false, rearDelt, cx + s * ((rdIn + rdOut) * 0.5f), 82.0f))

            val sdIn = if (female) 30.2f else 36.8f
            val sdOut = if (female) 38.2f else 46.8f
            val sideDelt = Path().apply {
                moveTo(cx + s * sdIn, 70.5f)
                cubicTo(cx + s * (sdOut - 1.5f), 72.5f, cx + s * sdOut, 81.0f, cx + s * (sdOut - 0.5f), 92.0f)
                cubicTo(cx + s * (sdOut - 2.2f), 97.5f, cx + s * (sdIn + 2.5f), 98.8f, cx + s * (sdIn + 0.8f), 95.0f)
                cubicTo(cx + s * (sdIn + 1.0f), 85.5f, cx + s * sdIn, 77.8f, cx + s * sdIn, 70.5f)
                close()
            }
            zones.add(MuscleZone(MuscleGroup.SIDE_DELTS, false, sideDelt, cx + s * ((sdIn + sdOut) * 0.5f), 85.0f))

            val trInTop = if (female) 24.0f else 29.8f
            val trOutTop = if (female) 37.8f else 46.2f
            val trOutBot = if (female) 42.2f else 50.6f
            val trInBot = if (female) 33.4f else 38.8f
            val trSplitTop = (trInTop + trOutTop) * 0.52f
            val trSplitBot = (trInBot + trOutBot) * 0.52f

            val triLong = Path().apply {
                moveTo(cx + s * trInTop, 94.5f)
                cubicTo(cx + s * trSplitTop, 94.0f, cx + s * (trSplitTop + 1.0f), 110.0f, cx + s * trSplitBot, 129.0f)
                cubicTo(cx + s * trInBot, 128.5f, cx + s * (trInTop + 3.5f), 117.5f, cx + s * trInTop, 94.5f)
                close()
            }
            zones.add(MuscleZone(MuscleGroup.TRICEPS, false, triLong, cx + s * ((trInTop + trSplitBot) * 0.5f), 112.0f))

            val triLat = Path().apply {
                moveTo(cx + s * trSplitTop, 94.0f)
                cubicTo(cx + s * (trOutTop - 2.5f), 94.2f, cx + s * (trOutTop + 1.8f), 99.0f, cx + s * (trOutTop + 2.2f), 109.0f)
                cubicTo(cx + s * (trOutBot + 0.8f), 119.5f, cx + s * trOutBot, 127.2f, cx + s * trSplitBot, 129.0f)
                cubicTo(cx + s * (trSplitTop + 1.0f), 110.0f, cx + s * trSplitTop, 94.0f, cx + s * trSplitTop, 94.0f)
                close()
            }
            zones.add(MuscleZone(MuscleGroup.TRICEPS, false, triLat, cx + s * ((trSplitTop + trOutBot) * 0.5f), 112.0f))

            val faInTop = trInBot
            val faOutTop = trOutBot
            val faOutMid = if (female) 46.8f else 55.2f
            val faOutBot = if (female) 48.0f else 56.2f
            val faInBot = if (female) 41.8f else 49.0f
            val backForearm = Path().apply {
                moveTo(cx + s * faInTop, 129.5f)
                cubicTo(cx + s * (faOutTop - 1.5f), 127.5f, cx + s * (faOutTop + 1.8f), 131.5f, cx + s * faOutMid, 144.0f)
                cubicTo(cx + s * (faOutMid + 1.0f), 154.5f, cx + s * faOutBot, 163.0f, cx + s * (faOutBot - 1.0f), 167.8f)
                cubicTo(cx + s * (faInBot + 2.5f), 168.0f, cx + s * faInBot, 164.5f, cx + s * faInBot, 161.5f)
                cubicTo(cx + s * (faInBot - 2.5f), 150.5f, cx + s * (faInTop + 1.5f), 139.0f, cx + s * faInTop, 129.5f)
                close()
            }
            zones.add(MuscleZone(MuscleGroup.FOREARMS, false, backForearm, cx + s * ((faInBot + faOutMid) * 0.5f), 148.0f))

            val glOutTop = if (female) 25.0f else 22.8f
            val glOutMax = if (female) 28.8f else 25.4f
            val glOutBot = if (female) 25.8f else 22.8f

            val gluteMed = Path().apply {
                moveTo(cx + s * 6.0f, 153.2f)
                cubicTo(cx + s * (glOutTop - 4.5f), 150.8f, cx + s * glOutTop, 152.5f, cx + s * glOutMax, 160.0f)
                cubicTo(cx + s * (glOutMax - 4.5f), 161.5f, cx + s * 13.5f, 159.5f, cx + s * 6.0f, 153.2f)
                close()
            }
            zones.add(MuscleZone(MuscleGroup.GLUTES, false, gluteMed, cx + s * (glOutMax * 0.72f), 156.5f))

            val gluteMax = Path().apply {
                moveTo(cx + s * 1.1f, 156.0f)
                cubicTo(cx + s * 8.5f, 153.5f, cx + s * 16.5f, 156.5f, cx + s * glOutMax, 161.2f)
                cubicTo(cx + s * (glOutMax + 0.5f), 173.0f, cx + s * (glOutMax + 0.2f), 179.0f, cx + s * glOutBot, 185.0f)
                cubicTo(cx + s * 15.8f, 189.8f, cx + s * 5.0f, 188.0f, cx + s * 1.1f, 178.5f)
                close()
            }
            zones.add(MuscleZone(MuscleGroup.GLUTES, false, gluteMax, cx + s * (if (female) 14.8f else 13.2f), 172.0f))

            val hInTop = if (female) 3.5f else 3.8f
            val hOutTop = if (female) 25.4f else 24.2f
            val hOutBot = if (female) 18.8f else 20.0f
            val hInBot = if (female) 6.6f else 7.2f
            val hSplitTop = (hInTop + hOutTop) * 0.50f
            val hSplitBot = (hInBot + hOutBot) * 0.50f

            val semiHam = Path().apply {
                moveTo(cx + s * hInTop, 184.5f)
                cubicTo(cx + s * (hSplitTop * 0.72f), 186.5f, cx + s * hSplitTop, 186.8f, cx + s * hSplitTop, 187.0f)
                cubicTo(cx + s * (hSplitBot + 0.4f), 205.0f, cx + s * hSplitBot, 218.0f, cx + s * hSplitBot, 224.8f)
                cubicTo(cx + s * (hInBot + 1.5f), 225.2f, cx + s * hInBot, 224.2f, cx + s * hInBot, 222.0f)
                cubicTo(cx + s * (hInTop + 1.2f), 209.0f, cx + s * hInTop, 196.5f, cx + s * hInTop, 184.5f)
                close()
            }
            zones.add(MuscleZone(MuscleGroup.HAMSTRINGS, false, semiHam, cx + s * ((hInTop + hSplitBot) * 0.5f), 205.0f))

            val bicepsFem = Path().apply {
                moveTo(cx + s * hSplitTop, 187.0f)
                cubicTo(cx + s * (hOutTop - 4.0f), 186.5f, cx + s * hOutTop, 184.5f, cx + s * hOutTop, 184.5f)
                cubicTo(cx + s * (hOutTop + 0.6f), 198.5f, cx + s * (hOutBot + 3.4f), 212.0f, cx + s * hOutBot, 223.0f)
                cubicTo(cx + s * (hSplitBot + 2.5f), 225.2f, cx + s * hSplitBot, 224.8f, cx + s * hSplitBot, 224.8f)
                cubicTo(cx + s * (hSplitBot + 0.4f), 205.0f, cx + s * hSplitTop, 187.0f, cx + s * hSplitTop, 187.0f)
                close()
            }
            zones.add(MuscleZone(MuscleGroup.HAMSTRINGS, false, bicepsFem, cx + s * ((hSplitTop + hOutBot) * 0.5f), 205.0f))

            val bcInTop = if (female) 6.4f else 6.8f
            val bcOutTop = if (female) 18.0f else 19.6f
            val bcOutMid = if (female) 19.2f else 21.4f
            val bcOutBot = if (female) 13.6f else 15.0f
            val bcInBot = if (female) 8.0f else 8.6f
            val calfMidX = (bcInTop + bcOutMid) * 0.50f

            val gastroMed = Path().apply {
                moveTo(cx + s * bcInTop, 239.5f)
                cubicTo(cx + s * (calfMidX - 1.5f), 237.5f, cx + s * calfMidX, 238.5f, cx + s * calfMidX, 245.5f)
                cubicTo(cx + s * calfMidX, 257.5f, cx + s * (calfMidX - 0.8f), 266.0f, cx + s * (bcInTop + 1.4f), 270.0f)
                cubicTo(cx + s * (bcInTop - 0.8f), 260.0f, cx + s * (bcInTop - 0.8f), 248.0f, cx + s * bcInTop, 239.5f)
                close()
            }
            zones.add(MuscleZone(MuscleGroup.CALVES, false, gastroMed, cx + s * ((bcInTop + calfMidX) * 0.5f), 253.0f))

            val gastroLat = Path().apply {
                moveTo(cx + s * calfMidX, 240.5f)
                cubicTo(cx + s * (bcOutTop - 1.0f), 237.8f, cx + s * bcOutMid, 240.5f, cx + s * bcOutMid, 249.5f)
                cubicTo(cx + s * (bcOutMid + 0.5f), 258.5f, cx + s * (bcOutMid - 1.6f), 265.5f, cx + s * (calfMidX + 1.6f), 269.5f)
                cubicTo(cx + s * calfMidX, 263.5f, cx + s * calfMidX, 252.0f, cx + s * calfMidX, 240.5f)
                close()
            }
            zones.add(MuscleZone(MuscleGroup.CALVES, false, gastroLat, cx + s * ((calfMidX + bcOutMid) * 0.5f), 253.0f))

            val soleus = Path().apply {
                moveTo(cx + s * (bcInTop + 1.2f), 270.5f)
                cubicTo(cx + s * calfMidX, 272.5f, cx + s * (bcOutMid - 1.8f), 266.5f, cx + s * (bcOutMid - 1.4f), 269.5f)
                cubicTo(cx + s * (bcOutBot + 2.0f), 282.0f, cx + s * bcOutBot, 291.5f, cx + s * bcOutBot, 296.5f)
                cubicTo(cx + s * ((bcInBot + bcOutBot) * 0.5f), 298.2f, cx + s * bcInBot, 297.5f, cx + s * bcInBot, 295.5f)
                cubicTo(cx + s * (bcInBot - 0.6f), 285.0f, cx + s * (bcInTop + 0.5f), 276.0f, cx + s * (bcInTop + 1.2f), 270.5f)
                close()
            }
            zones.add(MuscleZone(MuscleGroup.CALVES, false, soleus, cx + s * calfMidX, 283.0f))

            val backFibers = Path().apply {
                moveTo(cx + s * (latW - 4.0f), 99.0f)
                quadTo(cx + s * (waistLatW - 1.0f), 114.0f, cx + s * 6.5f, 127.0f)
                moveTo(cx + s * ((faInTop + faOutTop) * 0.5f), 134.0f)
                lineTo(cx + s * ((faInBot + faOutBot) * 0.5f), 161.0f)
            }
            fiberBaseLines.add(backFibers)
        }
    }

    companion object {
        private const val SCENE_WIDTH = 440f
        private const val SCENE_HEIGHT = 368f
        private const val FRONT_CX = 112f
        private const val BACK_CX = 328f

        private val MAPPED_GROUPS: Set<MuscleGroup> = Collections.unmodifiableSet(
            EnumSet.of(
                MuscleGroup.NECK,
                MuscleGroup.CHEST,
                MuscleGroup.UPPER_BACK_LATS,
                MuscleGroup.LOWER_BACK,
                MuscleGroup.FRONT_DELTS,
                MuscleGroup.SIDE_DELTS,
                MuscleGroup.REAR_DELTS,
                MuscleGroup.BICEPS,
                MuscleGroup.TRICEPS,
                MuscleGroup.FOREARMS,
                MuscleGroup.ABS_CORE,
                MuscleGroup.GLUTES,
                MuscleGroup.QUADS,
                MuscleGroup.HAMSTRINGS,
                MuscleGroup.ADDUCTORS,
                MuscleGroup.CALVES
            )
        )

        @JvmStatic
        fun getSupportedMuscleGroups(silhouette: BodySilhouette): Set<MuscleGroup> =
            if (silhouette == BodySilhouette.FEMALE) MAPPED_GROUPS else MAPPED_GROUPS
    }
}
