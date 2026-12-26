package com.gymcore.app.ui.view

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import com.gymcore.app.R
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Hardware-accelerated 60 fps biomechanical vector demonstration view.
 * Renders 56 dedicated 1-to-1 exercise scenes with:
 * - Detailed gym apparatus helpers (benches, pulley rigs, Olympic barbells, dumbbells, squat racks, machines)
 * - Articulated body postures solved via 2-bone inverse kinematics (constant anatomical limb lengths)
 * - Semantic pulsing muscle belly (#10B981 light / #34D399 dark) synced with concentric contraction
 * - Animated dashed motion trajectories with directional arrows (#2563EB light / #38BDF8 dark)
 * - Focal driving-joint indicator and integrated localized legend inside the viewport
 */
class ExerciseVectorMotionView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    enum class MovementType {
        // Chest (11)
        BENCH_PRESS_FLAT,
        DUMBBELL_BENCH_PRESS,
        FLOOR_PRESS,
        MACHINE_CHEST_PRESS,
        DUMBBELL_INCLINE_PRESS,
        BARBELL_INCLINE_PRESS,
        DUMBBELL_CHEST_FLY,
        CABLE_CROSSOVER_FLY,
        PEC_DECK_FLY,
        DIPS,
        PUSH_UP,
        // Shoulders (7)
        BARBELL_OVERHEAD_PRESS,
        DUMBBELL_OVERHEAD_PRESS,
        ARNOLD_PRESS,
        DUMBBELL_LATERAL_RAISE,
        CABLE_LATERAL_RAISE,
        REAR_DELT_FLY,
        FACE_PULL,
        // Back (9)
        PULL_UP,
        WEIGHTED_PULL_UP,
        LAT_PULLDOWN,
        BARBELL_BENT_ROW,
        DUMBBELL_BENT_ROW,
        PENDLAY_ROW,
        SEATED_CABLE_ROW,
        ONE_ARM_DUMBBELL_ROW,
        CHEST_SUPPORTED_ROW,
        // Biceps & Triceps (8)
        BARBELL_BICEP_CURL,
        DUMBBELL_BICEP_CURL,
        INCLINE_DUMBBELL_CURL,
        HAMMER_CURL,
        PREACHER_CURL,
        TRICEP_PUSHDOWN,
        SKULLCRUSHER,
        OVERHEAD_TRICEP_EXTENSION,
        // Legs, Glutes & Calves (17)
        BACK_SQUAT,
        FRONT_SQUAT,
        GOBLET_SQUAT,
        LEG_PRESS,
        BULGARIAN_SPLIT_SQUAT,
        WALKING_LUNGE,
        LEG_EXTENSION,
        CONVENTIONAL_DEADLIFT,
        SUMO_DEADLIFT,
        ROMANIAN_DEADLIFT,
        DUMBBELL_ROMANIAN_DEADLIFT,
        LEG_CURL,
        SEATED_LEG_CURL,
        HIP_THRUST,
        GLUTE_BRIDGE,
        CALF_RAISE,
        SEATED_CALF_RAISE,
        // Core (4)
        CORE_PLANK,
        CABLE_CRUNCH,
        HANGING_LEG_RAISE,
        CRUNCH_LEG_RAISE,
        // Fallback only for unknown user-typed custom exercises
        GENERIC_DUMBBELL;

        val isSpecific: Boolean
            get() = this != GENERIC_DUMBBELL

        companion object {
            @JvmStatic
            fun fromMotionType(raw: String?): MovementType? {
                if (raw == null) {
                    return null
                }
                val clean = raw.trim().uppercase(Locale.US)
                if (clean.isEmpty()) {
                    return null
                }
                // Backward-compatible aliases from previous catalog revisions
                when (clean) {
                    "DIPS_PARALLEL" -> return DIPS
                    "PULL_UP_LAT_PULLDOWN" -> return PULL_UP
                    "HAMMER_PREACHER_CURL" -> return PREACHER_CURL
                    "TRICEP_OVERHEAD_SKULLCRUSHER" -> return SKULLCRUSHER
                    "LYING_LEG_CURL" -> return LEG_CURL
                    "BENCH_PRESS_INCLINE" -> return DUMBBELL_INCLINE_PRESS
                    "OVERHEAD_PRESS" -> return BARBELL_OVERHEAD_PRESS
                    "BICEP_CURL" -> return BARBELL_BICEP_CURL
                    "FRONT_GOBLET_SQUAT" -> return GOBLET_SQUAT
                }
                return try {
                    valueOf(clean)
                } catch (_: IllegalArgumentException) {
                    null
                }
            }

            @JvmStatic
            fun fromMotionTypeOrFallback(motionType: String?, animationAsset: String?): MovementType {
                val exact = fromMotionType(motionType)
                if (exact != null) {
                    return exact
                }
                return fromAnimationAsset(animationAsset)
            }

            @JvmStatic
            fun fromAnimationAsset(asset: String?): MovementType {
                if (asset == null) {
                    return GENERIC_DUMBBELL
                }
                if (asset.contains("press_horizontal")) return BENCH_PRESS_FLAT
                if (asset.contains("press_vertical")) return BARBELL_OVERHEAD_PRESS
                if (asset.contains("pull_vertical")) return PULL_UP
                if (asset.contains("row_pull")) return BARBELL_BENT_ROW
                if (asset.contains("curl_arm")) return BARBELL_BICEP_CURL
                if (asset.contains("squat")) return BACK_SQUAT
                if (asset.contains("hinge_deadlift")) return CONVENTIONAL_DEADLIFT
                if (asset.contains("core_plank")) return CORE_PLANK
                return GENERIC_DUMBBELL
            }
        }
    }

    private var movementType: MovementType = MovementType.GENERIC_DUMBBELL

    /** 0 = stretched/eccentric start, 1 = peak concentric contraction. */
    private var phase = 0f
    private var rawCycle = 0f
    private var concentric = true
    private var animator: ValueAnimator? = null

    // Preallocated paints & reusable geometry (zero allocations in onDraw)
    @JvmField val bodyStroke = Paint(ANATOMICAL_PAINT_FLAGS)
    @JvmField val bodySecondaryStroke = Paint(ANATOMICAL_PAINT_FLAGS)
    @JvmField val bodyFillPaint = Paint(ANATOMICAL_PAINT_FLAGS)
    @JvmField val bodySecondaryFillPaint = Paint(ANATOMICAL_PAINT_FLAGS)
    @JvmField val bodyOutlineStroke = Paint(ANATOMICAL_PAINT_FLAGS)
    @JvmField val bodySecondaryOutlineStroke = Paint(ANATOMICAL_PAINT_FLAGS)
    @JvmField val anatomyDetailStroke = Paint(ANATOMICAL_PAINT_FLAGS)
    @JvmField val headFill = Paint(ANATOMICAL_PAINT_FLAGS)
    @JvmField val jointFill = Paint(ANATOMICAL_PAINT_FLAGS)
    @JvmField val equipmentStroke = Paint(ANATOMICAL_PAINT_FLAGS)
    @JvmField val equipmentThinStroke = Paint(ANATOMICAL_PAINT_FLAGS)
    @JvmField val equipmentFill = Paint(ANATOMICAL_PAINT_FLAGS)
    @JvmField val cableStroke = Paint(ANATOMICAL_PAINT_FLAGS)
    @JvmField val floorStroke = Paint(ANATOMICAL_PAINT_FLAGS)
    @JvmField val barStroke = Paint(ANATOMICAL_PAINT_FLAGS)
    @JvmField val weightStroke = Paint(ANATOMICAL_PAINT_FLAGS)
    @JvmField val weightFill = Paint(ANATOMICAL_PAINT_FLAGS)
    @JvmField val hubFill = Paint(ANATOMICAL_PAINT_FLAGS)
    @JvmField val guideDash = Paint(ANATOMICAL_PAINT_FLAGS)
    @JvmField val arrowFill = Paint(ANATOMICAL_PAINT_FLAGS)
    @JvmField val muscleHalo = Paint(ANATOMICAL_PAINT_FLAGS)
    @JvmField val muscleCore = Paint(ANATOMICAL_PAINT_FLAGS)
    @JvmField val muscleFiberStroke = Paint(ANATOMICAL_PAINT_FLAGS)
    @JvmField val focalOuter = Paint(ANATOMICAL_PAINT_FLAGS)
    @JvmField val focalRing = Paint(ANATOMICAL_PAINT_FLAGS)
    @JvmField val focalCenter = Paint(ANATOMICAL_PAINT_FLAGS)

    private val floorShadowPaint = Paint(ANATOMICAL_PAINT_FLAGS)
    private val padFillPaint = Paint(ANATOMICAL_PAINT_FLAGS)
    private val plateFillPaint = Paint(ANATOMICAL_PAINT_FLAGS)
    private val jointSpherePaint = Paint(ANATOMICAL_PAINT_FLAGS)

    private val legendBgPaint = Paint(ANATOMICAL_PAINT_FLAGS)
    private val legendBorderPaint = Paint(ANATOMICAL_PAINT_FLAGS)
    private val legendTextPaint = Paint(ANATOMICAL_PAINT_FLAGS)
    private val legendDotPaint = Paint(ANATOMICAL_PAINT_FLAGS)
    private val legendArrowPaint = Paint(ANATOMICAL_PAINT_FLAGS)

    private val dashFrames = arrayOfNulls<DashPathEffect>(DASH_FRAME_COUNT)
    @JvmField val tempPath = Path()
    @JvmField val musclePath = Path()
    @JvmField val tempRect = RectF()
    @JvmField val ikOut = FloatArray(2)
    private val shaderMatrix = Matrix()

    private lateinit var primaryBodyShader: LinearGradient
    private lateinit var secondaryBodyShader: LinearGradient
    private lateinit var headVolumeShader: RadialGradient
    private lateinit var muscleCoralShader: RadialGradient
    private lateinit var floorShadowShader: RadialGradient
    private lateinit var padVolumeShader: LinearGradient
    private lateinit var barMetallicShader: LinearGradient
    private lateinit var plateBevelShader: RadialGradient
    private lateinit var jointSphereShader: RadialGradient

    private var legendActiveMuscle = "Músculo activo"
    private var legendMotionPath = "Dirección del movimiento"
    private var density = 1f
    private var motionCueDrawnThisFrame = false

    init {
        init(context)
    }

    private fun init(context: Context) {
        setLayerType(LAYER_TYPE_HARDWARE, null)
        density = context.resources.displayMetrics.density

        val night = (context.resources.configuration.uiMode
            and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

        val surfaceCard = ContextCompat.getColor(context, R.color.surface_card)
        val surfaceElevated = ContextCompat.getColor(context, R.color.surface_elevated)
        val borderSubtle = ContextCompat.getColor(context, R.color.border_subtle)
        val textSecondary = ContextCompat.getColor(context, R.color.text_secondary)

        // Adaptive anatomical palette (Light & Dark, zero muddy backgrounds):
        // Active muscle highlighted in anatomical red/coral (#EF4444 Light / #F87171 Dark)
        val silhouetteOutline = if (night) 0xFFE4E4E7.toInt() else 0xFF27272A.toInt()
        val silhouetteSecondaryOutline = if (night) 0xFF9CA3AF.toInt() else 0xFF52525B.toInt()
        val bodyBaseLight = if (night) 0xFF71717A.toInt() else 0xFFFFFFFF.toInt()
        val bodyBaseMid = if (night) 0xFF52525B.toInt() else 0xFFE4E4E7.toInt()
        val bodyBaseDark = if (night) 0xFF27272A.toInt() else 0xFFB4B4BE.toInt()
        val secBaseLight = if (night) 0xFF52525B.toInt() else 0xFFE4E4E7.toInt()
        val secBaseDark = if (night) 0xFF27272A.toInt() else 0xFFA1A1AA.toInt()

        val apparatusColor = if (night) 0xFF52525B.toInt() else 0xFF3F3F46.toInt()
        val padTopColor = if (night) 0xFF52525B.toInt() else 0xFFD4D4D8.toInt()
        val padMidColor = if (night) 0xFF3F3F46.toInt() else 0xFFA1A1AA.toInt()
        val padBottomColor = if (night) 0xFF27272A.toInt() else 0xFF71717A.toInt()
        val muscleCoral = 0xFFEF4444.toInt()
        val muscleCoralBright = 0xFFFCA5A5.toInt()
        val muscleCoralDeep = 0xFFB91C1C.toInt()
        val motionBlue = if (night) 0xFF38BDF8.toInt() else 0xFF2563EB.toInt()
        val plateLight = if (night) 0xFF7DD3FC.toInt() else 0xFF60A5FA.toInt()
        val plateDeep = if (night) 0xFF0369A1.toInt() else 0xFF1E40AF.toInt()

        bodyStroke.style = Paint.Style.STROKE
        bodyStroke.color = silhouetteOutline
        bodyStroke.strokeWidth = 5.4f
        bodyStroke.strokeCap = Paint.Cap.ROUND
        bodyStroke.strokeJoin = Paint.Join.ROUND

        bodySecondaryStroke.style = Paint.Style.STROKE
        bodySecondaryStroke.color = ColorUtils.setAlphaComponent(silhouetteOutline, if (night) 132 else 140)
        bodySecondaryStroke.strokeWidth = 4.4f
        bodySecondaryStroke.strokeCap = Paint.Cap.ROUND
        bodySecondaryStroke.strokeJoin = Paint.Join.ROUND

        primaryBodyShader = LinearGradient(
            -1f, 0f, 1f, 0f,
            intArrayOf(bodyBaseLight, bodyBaseMid, bodyBaseDark),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        bodyFillPaint.style = Paint.Style.FILL
        bodyFillPaint.shader = primaryBodyShader

        secondaryBodyShader = LinearGradient(
            -1f, 0f, 1f, 0f,
            intArrayOf(secBaseLight, secBaseDark),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        bodySecondaryFillPaint.style = Paint.Style.FILL
        bodySecondaryFillPaint.shader = secondaryBodyShader

        bodyOutlineStroke.style = Paint.Style.STROKE
        bodyOutlineStroke.color = ColorUtils.setAlphaComponent(silhouetteOutline, if (night) 185 else 195)
        bodyOutlineStroke.strokeWidth = 1.55f
        bodyOutlineStroke.strokeCap = Paint.Cap.ROUND
        bodyOutlineStroke.strokeJoin = Paint.Join.ROUND

        bodySecondaryOutlineStroke.style = Paint.Style.STROKE
        bodySecondaryOutlineStroke.color = ColorUtils.setAlphaComponent(silhouetteSecondaryOutline, if (night) 150 else 165)
        bodySecondaryOutlineStroke.strokeWidth = 1.25f
        bodySecondaryOutlineStroke.strokeCap = Paint.Cap.ROUND
        bodySecondaryOutlineStroke.strokeJoin = Paint.Join.ROUND

        anatomyDetailStroke.style = Paint.Style.STROKE
        anatomyDetailStroke.color = ColorUtils.setAlphaComponent(silhouetteOutline, if (night) 72 else 58)
        anatomyDetailStroke.strokeWidth = 1.05f
        anatomyDetailStroke.strokeCap = Paint.Cap.ROUND

        headVolumeShader = RadialGradient(
            -0.25f, -0.25f, 1.15f,
            intArrayOf(bodyBaseLight, bodyBaseMid, bodyBaseDark),
            floatArrayOf(0f, 0.6f, 1f),
            Shader.TileMode.CLAMP
        )
        headFill.style = Paint.Style.FILL
        headFill.shader = headVolumeShader

        jointFill.style = Paint.Style.FILL
        jointFill.color = silhouetteOutline

        jointSphereShader = RadialGradient(
            -0.3f, -0.3f, 1.15f,
            intArrayOf(bodyBaseLight, bodyBaseMid, bodyBaseDark),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        jointSpherePaint.style = Paint.Style.FILL
        jointSpherePaint.shader = jointSphereShader

        floorShadowShader = RadialGradient(
            0f, 0f, 1f,
            intArrayOf(
                ColorUtils.setAlphaComponent(0xFF000000.toInt(), if (night) 120 else 54),
                ColorUtils.setAlphaComponent(0xFF000000.toInt(), if (night) 48 else 20),
                0x00000000
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        floorShadowPaint.style = Paint.Style.FILL
        floorShadowPaint.shader = floorShadowShader

        padVolumeShader = LinearGradient(
            0f, -0.5f, 0f, 0.5f,
            intArrayOf(padTopColor, padMidColor, padBottomColor),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )
        padFillPaint.style = Paint.Style.FILL
        padFillPaint.shader = padVolumeShader

        barMetallicShader = LinearGradient(
            0f, -2f, 0f, 2f,
            intArrayOf(
                if (night) 0xFFF4F4F5.toInt() else 0xFF71717A.toInt(),
                if (night) 0xFFA1A1AA.toInt() else 0xFF27272A.toInt()
            ),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )

        plateBevelShader = RadialGradient(
            -0.28f, -0.28f, 1.2f,
            intArrayOf(plateLight, motionBlue, plateDeep),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        plateFillPaint.style = Paint.Style.FILL
        plateFillPaint.shader = plateBevelShader

        equipmentStroke.style = Paint.Style.STROKE
        equipmentStroke.color = apparatusColor
        equipmentStroke.strokeWidth = 3.6f
        equipmentStroke.strokeCap = Paint.Cap.ROUND
        equipmentStroke.strokeJoin = Paint.Join.ROUND

        equipmentThinStroke.style = Paint.Style.STROKE
        equipmentThinStroke.color = ColorUtils.setAlphaComponent(apparatusColor, 200)
        equipmentThinStroke.strokeWidth = 2.2f
        equipmentThinStroke.strokeCap = Paint.Cap.ROUND
        equipmentThinStroke.strokeJoin = Paint.Join.ROUND

        equipmentFill.style = Paint.Style.FILL
        equipmentFill.color = ColorUtils.setAlphaComponent(apparatusColor, if (night) 92 else 68)

        cableStroke.style = Paint.Style.STROKE
        cableStroke.color = ColorUtils.setAlphaComponent(if (night) 0xFFA1A1AA.toInt() else 0xFF52525B.toInt(), 225)
        cableStroke.strokeWidth = 2.0f
        cableStroke.strokeCap = Paint.Cap.ROUND

        floorStroke.style = Paint.Style.STROKE
        floorStroke.color = ColorUtils.setAlphaComponent(apparatusColor, 140)
        floorStroke.strokeWidth = 2.6f
        floorStroke.strokeCap = Paint.Cap.ROUND

        barStroke.style = Paint.Style.STROKE
        barStroke.color = if (night) 0xFFD4D4D8.toInt() else 0xFF27272A.toInt()
        barStroke.shader = barMetallicShader
        barStroke.strokeWidth = 4.0f
        barStroke.strokeCap = Paint.Cap.ROUND

        weightStroke.style = Paint.Style.STROKE
        weightStroke.color = motionBlue
        weightStroke.strokeWidth = 4.4f
        weightStroke.strokeCap = Paint.Cap.ROUND
        weightStroke.strokeJoin = Paint.Join.ROUND

        weightFill.style = Paint.Style.FILL
        weightFill.color = motionBlue

        hubFill.style = Paint.Style.FILL
        hubFill.color = surfaceElevated

        guideDash.style = Paint.Style.STROKE
        guideDash.color = ColorUtils.setAlphaComponent(motionBlue, if (night) 215 else 205)
        guideDash.strokeWidth = 2.6f
        guideDash.strokeCap = Paint.Cap.ROUND

        arrowFill.style = Paint.Style.FILL
        arrowFill.color = motionBlue

        muscleCoralShader = RadialGradient(
            -0.2f, -0.2f, 1.15f,
            intArrayOf(muscleCoralBright, muscleCoral, muscleCoralDeep),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )

        muscleHalo.style = Paint.Style.FILL
        muscleHalo.color = muscleCoralDeep

        muscleCore.style = Paint.Style.FILL
        muscleCore.color = muscleCoral
        muscleCore.shader = muscleCoralShader

        muscleFiberStroke.style = Paint.Style.STROKE
        muscleFiberStroke.color = ColorUtils.setAlphaComponent(0xFFFFFFFF.toInt(), if (night) 105 else 120)
        muscleFiberStroke.strokeWidth = 0.9f
        muscleFiberStroke.strokeCap = Paint.Cap.ROUND

        focalOuter.style = Paint.Style.FILL
        focalOuter.color = ColorUtils.setAlphaComponent(motionBlue, 55)

        focalRing.style = Paint.Style.STROKE
        focalRing.color = motionBlue
        focalRing.strokeWidth = 2.2f

        focalCenter.style = Paint.Style.FILL
        focalCenter.color = if (night) 0xFFFFFFFF.toInt() else surfaceCard

        for (i in 0 until DASH_FRAME_COUNT) {
            val offset = (i / DASH_FRAME_COUNT.toFloat()) * 12f
            dashFrames[i] = DashPathEffect(floatArrayOf(6f, 6f), offset)
        }

        legendBgPaint.style = Paint.Style.FILL
        legendBgPaint.color = ColorUtils.setAlphaComponent(surfaceCard, if (night) 218 else 234)

        legendBorderPaint.style = Paint.Style.STROKE
        legendBorderPaint.color = ColorUtils.setAlphaComponent(borderSubtle, 185)
        legendBorderPaint.strokeWidth = 1f * density

        legendTextPaint.color = textSecondary
        legendTextPaint.textSize = 10.5f * density
        legendTextPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)

        legendDotPaint.style = Paint.Style.FILL
        legendDotPaint.color = muscleCoral

        legendArrowPaint.style = Paint.Style.STROKE
        legendArrowPaint.color = motionBlue
        legendArrowPaint.strokeWidth = 1.8f * density
        legendArrowPaint.strokeCap = Paint.Cap.ROUND
        legendArrowPaint.strokeJoin = Paint.Join.ROUND

        refreshLocalizedLegend(context)
    }

    fun refreshLocalizedLegend(context: Context) {
        legendActiveMuscle = context.getString(R.string.guide_legend_active_muscle)
        legendMotionPath = context.getString(R.string.guide_legend_motion_path)
        invalidate()
    }

    fun setMovementType(type: MovementType?) {
        movementType = type ?: MovementType.GENERIC_DUMBBELL
        invalidate()
    }

    fun getMovementType(): MovementType = movementType

    fun startAnimation() {
        val current = animator
        if (current != null && current.isRunning) {
            return
        }
        val anim = ValueAnimator.ofFloat(0f, 1f)
        anim.duration = 2400L
        anim.repeatCount = ValueAnimator.INFINITE
        anim.interpolator = LinearInterpolator()
        anim.addUpdateListener { va ->
            rawCycle = va.animatedValue as Float
            concentric = rawCycle < 0.5f
            phase = (0.5 - 0.5 * cos(rawCycle * PI * 2.0)).toFloat()
            invalidate()
        }
        animator = anim
        anim.start()
    }

    fun stopAnimation() {
        animator?.let {
            it.cancel()
            animator = null
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startAnimation()
    }

    override fun onDetachedFromWindow() {
        stopAnimation()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width
        val h = height
        if (w <= 0 || h <= 0) {
            return
        }

        val legendReserve = 28f * density
        val stageAvailH = max(40f, h - legendReserve)
        val totalW = STAGE_WIDTH + MOTION_LANE_RIGHT
        val totalH = STAGE_HEIGHT + MOTION_LANE_TOP
        val scale = min(w / totalW, stageAvailH / totalH)
        val dx = (w - totalW * scale) * 0.5f
        val dy = (stageAvailH - totalH * scale) * 0.5f + MOTION_LANE_TOP * scale

        var frameIdx = abs((rawCycle * DASH_FRAME_COUNT * 2f).toInt()) % DASH_FRAME_COUNT
        if (concentric) {
            frameIdx = (DASH_FRAME_COUNT - frameIdx) % DASH_FRAME_COUNT
        }
        guideDash.pathEffect = dashFrames[frameIdx]
        motionCueDrawnThisFrame = false

        canvas.save()
        canvas.translate(dx, dy)
        canvas.scale(scale, scale)

        ExerciseBiomechanicsRenderer.draw(this, canvas, movementType, phase, concentric)

        canvas.restore()

        drawIntegratedLegend(canvas, w, h)
    }

    private fun drawIntegratedLegend(canvas: Canvas, w: Int, h: Int) {
        val padH = 8f * density
        val pillH = 21f * density
        val margin = 4f * density
        val top = h - pillH - margin
        val bottom = h - margin
        val centerY = (top + bottom) * 0.5f
        val fm = legendTextPaint.fontMetrics
        val textBaseline = centerY - (fm.ascent + fm.descent) * 0.5f

        // Bottom-left pill: ● Active muscle
        val dotR = 3.8f * density
        val leftTextW = legendTextPaint.measureText(legendActiveMuscle)
        val leftPillW = padH + dotR * 2f + 5f * density + leftTextW + padH
        tempRect.set(margin, top, margin + leftPillW, bottom)
        canvas.drawRoundRect(tempRect, pillH * 0.5f, pillH * 0.5f, legendBgPaint)
        canvas.drawRoundRect(tempRect, pillH * 0.5f, pillH * 0.5f, legendBorderPaint)
        canvas.drawCircle(margin + padH + dotR, centerY, dotR, legendDotPaint)
        canvas.drawText(
            legendActiveMuscle,
            margin + padH + dotR * 2f + 5f * density,
            textBaseline,
            legendTextPaint
        )

        // Bottom-right pill: ➔ Motion direction
        val arrowW = 10f * density
        val rightTextW = legendTextPaint.measureText(legendMotionPath)
        val rightPillW = padH + arrowW + 5f * density + rightTextW + padH
        val rightLeft = max(margin + leftPillW + 4f * density, w - margin - rightPillW)
        tempRect.set(rightLeft, top, w - margin, bottom)
        canvas.drawRoundRect(tempRect, pillH * 0.5f, pillH * 0.5f, legendBgPaint)
        canvas.drawRoundRect(tempRect, pillH * 0.5f, pillH * 0.5f, legendBorderPaint)

        val ax1 = rightLeft + padH
        val ax2 = ax1 + arrowW
        val ah = 3.2f * density
        canvas.drawLine(ax1, centerY, ax2, centerY, legendArrowPaint)
        canvas.drawLine(ax2 - ah, centerY - ah, ax2, centerY, legendArrowPaint)
        canvas.drawLine(ax2 - ah, centerY + ah, ax2, centerY, legendArrowPaint)
        canvas.drawText(legendMotionPath, ax2 + 5f * density, textBaseline, legendTextPaint)
    }

    // ================= 2-BONE INVERSE KINEMATICS SOLVER =================

    /**
     * Exact analytical 2-bone inverse kinematics for anatomically constant upper-arm/forearm or
     * thigh/shin segment lengths. Writes the solved middle joint (elbow/knee) into [ikOut].
     *
     * @param bendSign +1 or -1 selecting the anatomical bend side of the joint.
     */
    fun solveTwoBoneIK(
        rootX: Float,
        rootY: Float,
        targetX: Float,
        targetY: Float,
        len1: Float,
        len2: Float,
        bendSign: Float
    ) {
        solveTwoBoneIK(rootX, rootY, targetX, targetY, len1, len2, bendSign, ikOut)
    }

    // ================= DEDICATED GYM APPARATUS VECTOR HELPERS =================

    fun drawFloor(c: Canvas, y: Float) {
        // Soft radial cast shadow beneath athlete/apparatus for 3D depth
        val shadowCx = STAGE_WIDTH * 0.5f
        val shadowRx = STAGE_WIDTH * 0.36f
        val shadowRy = 7.5f
        shaderMatrix.reset()
        shaderMatrix.setScale(shadowRx, shadowRy)
        shaderMatrix.postTranslate(shadowCx, y + 2.5f)
        floorShadowShader.setLocalMatrix(shaderMatrix)
        tempRect.set(
            shadowCx - shadowRx, y - shadowRy + 2.5f,
            shadowCx + shadowRx, y + shadowRy + 2.5f
        )
        c.drawOval(tempRect, floorShadowPaint)
        c.drawLine(16f, y, STAGE_WIDTH - 16f, y, floorStroke)
    }

    fun drawFloorMat(c: Canvas, left: Float, right: Float, floorY: Float) {
        drawFloor(c, floorY)
        drawPad(c, left, floorY - 5f, right, floorY, 2.5f)
    }

    fun drawCalfBlock(c: Canvas, left: Float, right: Float, topY: Float, floorY: Float) {
        drawFloor(c, floorY)
        drawPad(c, left, topY, right, floorY, 3f)
        // Grip tread lines on top of step
        c.drawLine(left + 5f, topY + 4f, right - 5f, topY + 4f, equipmentThinStroke)
    }

    fun drawFlatBench(
        c: Canvas,
        left: Float,
        right: Float,
        topY: Float,
        floorY: Float,
        withRack: Boolean
    ) {
        drawPad(c, left, topY, right, topY + 10f, 4f)
        val legL = left + 14f
        val legR = right - 14f
        c.drawLine(legL, topY + 10f, legL, floorY, equipmentStroke)
        c.drawLine(legR, topY + 10f, legR, floorY, equipmentStroke)
        c.drawLine(legL - 8f, floorY, legL + 8f, floorY, equipmentStroke)
        c.drawLine(legR - 8f, floorY, legR + 8f, floorY, equipmentStroke)
        c.drawLine(legL, topY + 24f, legR, topY + 24f, equipmentThinStroke)
        if (withRack) {
            val rackX = left + 22f
            c.drawLine(rackX, topY - 58f, rackX, floorY, equipmentStroke)
            // J-cup hook
            c.drawLine(rackX, topY - 48f, rackX + 7f, topY - 48f, equipmentStroke)
            c.drawLine(rackX + 7f, topY - 48f, rackX + 7f, topY - 52f, equipmentStroke)
        }
    }

    fun drawInclineBench(
        c: Canvas,
        pivotX: Float,
        pivotY: Float,
        angleDeg: Float,
        backLen: Float,
        seatLen: Float,
        floorY: Float
    ) {
        // Support frame & floor rail
        val angleRad = Math.toRadians(angleDeg.toDouble())
        val backEndX = pivotX - cos(angleRad).toFloat() * backLen
        val seatEndX = pivotX + seatLen
        val railL = min(backEndX, min(pivotX, seatEndX)) - 6f
        val railR = max(backEndX, max(pivotX, seatEndX)) + 6f
        c.drawLine(railL, floorY, railR, floorY, equipmentStroke)

        val backFootX = pivotX - cos(angleRad).toFloat() * (backLen * 0.65f)
        val backMidY = pivotY - sin(angleRad).toFloat() * (backLen * 0.65f)
        c.drawLine(backFootX, backMidY + 4f, backFootX, floorY, equipmentStroke)
        c.drawLine(pivotX + seatLen * 0.55f, pivotY + 8f, pivotX + seatLen * 0.55f, floorY, equipmentStroke)

        // Angled backrest cushion (+angleDeg rotates (-backLen, 0) UP in Y-down Canvas coordinates)
        c.save()
        c.rotate(angleDeg, pivotX, pivotY)
        drawPad(c, pivotX - backLen, pivotY - 5f, pivotX + 2f, pivotY + 5f, 4f)
        c.restore()

        // Seat pad
        drawPad(c, min(pivotX, seatEndX), pivotY - 2f, max(pivotX, seatEndX), pivotY + 8f, 4f)
    }

    fun drawInclineRack(c: Canvas, rackX: Float, topY: Float, floorY: Float) {
        c.drawLine(rackX, topY, rackX, floorY, equipmentStroke)
        c.drawLine(rackX - 10f, floorY, rackX + 14f, floorY, equipmentStroke)
        // J-cup at upper incline bar height
        c.drawLine(rackX, topY + 12f, rackX + 8f, topY + 12f, equipmentStroke)
        c.drawLine(rackX + 8f, topY + 12f, rackX + 8f, topY + 7f, equipmentStroke)
    }

    fun drawPreacherBench(
        c: Canvas,
        seatLeft: Float,
        padPivotX: Float,
        padPivotY: Float,
        floorY: Float
    ) {
        // Seat pad + vertical posts + cross brace
        drawPad(c, seatLeft, floorY - 38f, seatLeft + 44f, floorY - 29f, 4f)
        c.drawLine(seatLeft + 18f, floorY - 29f, seatLeft + 18f, floorY, equipmentStroke)
        c.drawLine(padPivotX, padPivotY + 4f, padPivotX, floorY, equipmentStroke)
        c.drawLine(seatLeft + 18f, floorY - 14f, padPivotX, floorY - 14f, equipmentThinStroke)
        c.drawLine(seatLeft + 8f, floorY, padPivotX + 12f, floorY, equipmentStroke)

        // 45° angled Scott preacher cushion + bar rest notch
        c.save()
        c.rotate(44f, padPivotX, padPivotY)
        drawPad(c, padPivotX - 24f, padPivotY - 5f, padPivotX + 34f, padPivotY + 5f, 4f)
        c.restore()
    }

    fun drawHighPulleyRig(
        c: Canvas,
        towerX: Float,
        topY: Float,
        pulleyX: Float,
        pulleyY: Float,
        floorY: Float,
        withSeatAndKneePads: Boolean,
        seatX: Float
    ) {
        // Vertical cable tower & base
        c.drawLine(towerX, topY, towerX, floorY, equipmentStroke)
        c.drawLine(pulleyX - 4f, topY, towerX + 14f, topY, equipmentStroke)
        c.drawLine(towerX - 10f, floorY, towerX + 20f, floorY, equipmentStroke)
        // Weight stack blocks
        val stackTop = floorY - 68f
        drawPad(c, towerX + 4f, stackTop, towerX + 18f, floorY - 8f, 3f)
        var sy = stackTop + 12f
        while (sy < floorY - 14f) {
            c.drawLine(towerX + 5f, sy, towerX + 17f, sy, equipmentThinStroke)
            sy += 12f
        }
        drawPulleyWheel(c, pulleyX, pulleyY, 6f)

        if (withSeatAndKneePads) {
            // Lat pulldown seat + thigh knee roller pad
            drawPad(c, seatX - 24f, floorY - 40f, seatX + 22f, floorY - 31f, 4f)
            c.drawLine(seatX, floorY - 31f, seatX, floorY, equipmentStroke)
            c.drawLine(seatX, floorY - 10f, towerX, floorY - 10f, equipmentThinStroke)
            // Thigh roller brace
            c.drawLine(seatX + 20f, floorY - 58f, seatX + 20f, floorY - 31f, equipmentStroke)
            drawPad(c, seatX + 8f, floorY - 62f, seatX + 26f, floorY - 52f, 5f)
        }
    }

    fun drawLowPulleyRig(
        c: Canvas,
        towerX: Float,
        pulleyY: Float,
        benchLeft: Float,
        benchRight: Float,
        floorY: Float
    ) {
        // Tower & weight stack
        c.drawLine(towerX, 24f, towerX, floorY, equipmentStroke)
        drawPad(c, towerX + 4f, floorY - 76f, towerX + 18f, floorY - 10f, 3f)
        var sy = floorY - 64f
        while (sy < floorY - 14f) {
            c.drawLine(towerX + 5f, sy, towerX + 17f, sy, equipmentThinStroke)
            sy += 12f
        }
        drawPulleyWheel(c, towerX - 8f, pulleyY, 6.5f)

        // Long seated row bench + angled steel footrest plate
        drawPad(c, benchLeft, floorY - 38f, benchRight, floorY - 28f, 4f)
        c.drawLine(benchLeft + 14f, floorY - 28f, benchLeft + 14f, floorY, equipmentStroke)
        c.drawLine(benchRight - 10f, floorY - 28f, benchRight - 10f, floorY, equipmentStroke)
        c.drawLine(benchRight - 10f, floorY - 10f, towerX, floorY - 10f, equipmentThinStroke)
        // Angled footplate
        c.drawLine(towerX - 24f, floorY - 48f, towerX - 36f, floorY - 10f, equipmentStroke)
    }

    fun drawDualCableCrossoverRig(
        c: Canvas,
        leftX: Float,
        rightX: Float,
        topY: Float,
        floorY: Float
    ) {
        // Top crossbar + twin cable columns + twin weight stacks + pulleys
        c.drawLine(leftX, topY, rightX, topY, equipmentThinStroke)
        c.drawLine(leftX, topY, leftX, floorY, equipmentStroke)
        c.drawLine(rightX, topY, rightX, floorY, equipmentStroke)
        c.drawLine(leftX - 10f, floorY, leftX + 10f, floorY, equipmentStroke)
        c.drawLine(rightX - 10f, floorY, rightX + 10f, floorY, equipmentStroke)
        drawPad(c, leftX - 12f, floorY - 64f, leftX - 2f, floorY - 10f, 2.5f)
        drawPad(c, rightX + 2f, floorY - 64f, rightX + 12f, floorY - 10f, 2.5f)
        drawPulleyWheel(c, leftX + 8f, topY + 8f, 5.5f)
        drawPulleyWheel(c, rightX - 8f, topY + 8f, 5.5f)
    }

    fun drawSquatRack(c: Canvas, rackX: Float, topY: Float, floorY: Float) {
        c.drawLine(rackX, topY, rackX, floorY, equipmentStroke)
        c.drawLine(rackX - 18f, floorY, rackX + 22f, floorY, equipmentStroke)
        c.drawLine(rackX - 14f, topY + 12f, rackX, topY + 26f, equipmentThinStroke)
        // Safety catch arm
        c.drawLine(rackX, floorY - 54f, rackX + 26f, floorY - 54f, equipmentThinStroke)
        // J-cup at upper shoulder height
        c.drawLine(rackX, topY + 26f, rackX + 8f, topY + 26f, equipmentStroke)
    }

    fun drawLegPressMachine(
        c: Canvas,
        railX1: Float,
        railY1: Float,
        railX2: Float,
        railY2: Float,
        backPivotX: Float,
        backPivotY: Float,
        floorY: Float
    ) {
        // Heavy steel base & 45° angled guide rails
        c.drawLine(46f, floorY, 214f, floorY, equipmentStroke)
        c.drawLine(railX1, railY1, railX2, railY2, equipmentStroke)
        c.drawLine(railX1 + 8f, railY1 + 8f, railX2 + 8f, railY2 + 8f, equipmentThinStroke)
        c.drawLine(railX2 - 18f, railY2 + 24f, railX2 - 18f, floorY, equipmentStroke)

        // Reclined backrest pad (+42° lifts left end UP behind athlete's back) + seat pad
        c.save()
        c.rotate(42f, backPivotX, backPivotY)
        drawPad(c, backPivotX - 58f, backPivotY - 6f, backPivotX + 4f, backPivotY + 4f, 4f)
        c.restore()
        drawPad(c, backPivotX - 2f, backPivotY + 2f, backPivotX + 30f, backPivotY + 12f, 4f)
    }

    fun drawLegExtensionCurlMachine(
        c: Canvas,
        seated: Boolean,
        pivotX: Float,
        pivotY: Float,
        floorY: Float
    ) {
        if (seated) {
            // Backrest + seat + vertical legs + cam wheel at knee pivot
            drawPad(c, pivotX - 76f, pivotY - 46f, pivotX - 66f, pivotY + 14f, 4f)
            drawPad(c, pivotX - 70f, pivotY + 6f, pivotX + 2f, pivotY + 16f, 4f)
            c.drawLine(pivotX - 54f, pivotY + 16f, pivotX - 54f, floorY, equipmentStroke)
            c.drawLine(pivotX - 2f, pivotY + 16f, pivotX - 2f, floorY, equipmentStroke)
            c.drawLine(pivotX - 62f, floorY, pivotX + 10f, floorY, equipmentStroke)
            drawPulleyWheel(c, pivotX, pivotY, 6f)
        } else {
            // Prone padded leg curl deck + angled hip contour + knee pivot wheel
            drawPad(c, pivotX - 104f, pivotY + 6f, pivotX + 4f, pivotY + 16f, 4f)
            c.drawLine(pivotX - 90f, pivotY + 16f, pivotX - 90f, floorY, equipmentStroke)
            c.drawLine(pivotX - 8f, pivotY + 16f, pivotX - 8f, floorY, equipmentStroke)
            c.drawLine(pivotX - 98f, floorY, pivotX + 4f, floorY, equipmentStroke)
            drawPulleyWheel(c, pivotX, pivotY, 6f)
        }
    }

    fun drawPullUpBar(c: Canvas, leftX: Float, rightX: Float, barY: Float) {
        c.drawLine(leftX - 8f, barY, rightX + 8f, barY, barStroke)
        c.drawLine(leftX + 6f, barY - 14f, leftX + 6f, barY, equipmentStroke)
        c.drawLine(rightX - 6f, barY - 14f, rightX - 6f, barY, equipmentStroke)
        // Rubber grip zones
        c.drawLine(leftX + 24f, barY, leftX + 44f, barY, weightStroke)
        c.drawLine(rightX - 44f, barY, rightX - 24f, barY, weightStroke)
    }

    fun drawParallelBars(c: Canvas, leftX: Float, rightX: Float, barY: Float, floorY: Float) {
        c.drawLine(leftX, barY, leftX, floorY, equipmentStroke)
        c.drawLine(rightX, barY, rightX, floorY, equipmentStroke)
        c.drawLine(leftX - 12f, floorY, leftX + 12f, floorY, equipmentStroke)
        c.drawLine(rightX - 12f, floorY, rightX + 12f, floorY, equipmentStroke)
        c.drawLine(leftX - 8f, barY, leftX + 18f, barY, barStroke)
        c.drawLine(rightX - 18f, barY, rightX + 8f, barY, barStroke)
    }

    /** Seated horizontal chest press machine with rear weight stack, backrest & seat. */
    fun drawSeatedPressMachine(
        c: Canvas,
        towerX: Float,
        backX: Float,
        seatRight: Float,
        seatY: Float,
        floorY: Float
    ) {
        // Rear weight stack tower
        c.drawLine(towerX, 34f, towerX, floorY, equipmentStroke)
        c.drawLine(towerX - 10f, floorY, seatRight + 6f, floorY, equipmentStroke)
        drawPad(c, towerX - 16f, floorY - 76f, towerX - 2f, floorY - 10f, 3f)
        var sy = floorY - 64f
        while (sy < floorY - 14f) {
            c.drawLine(towerX - 15f, sy, towerX - 3f, sy, equipmentThinStroke)
            sy += 12f
        }
        // Overhead pivot beam
        c.drawLine(towerX, 38f, backX + 26f, 38f, equipmentStroke)
        drawPulleyWheel(c, backX + 22f, 44f, 5.5f)
        // Backrest & seat pads
        drawPad(c, backX - 6f, seatY - 62f, backX + 4f, seatY + 2f, 4f)
        drawPad(c, backX, seatY, seatRight, seatY + 10f, 4f)
        c.drawLine(backX + 18f, seatY + 10f, backX + 18f, floorY, equipmentStroke)
    }

    /** Front-view seated Pec Deck machine frame with overhead pivot arms & central pad. */
    fun drawPecDeckMachine(c: Canvas, cx: Float, topY: Float, floorY: Float) {
        c.drawLine(cx - 56f, topY, cx + 56f, topY, equipmentStroke)
        c.drawLine(cx, topY, cx, floorY, equipmentThinStroke)
        c.drawLine(cx - 42f, floorY, cx + 42f, floorY, equipmentStroke)
        drawPulleyWheel(c, cx - 44f, topY + 6f, 5f)
        drawPulleyWheel(c, cx + 44f, topY + 6f, 5f)
        // Central backrest & seat cushions
        drawPad(c, cx - 14f, 60f, cx + 14f, 114f, 5f)
        drawPad(c, cx - 22f, 116f, cx + 22f, 126f, 4f)
        c.drawLine(cx, 126f, cx, floorY, equipmentStroke)
    }

    /** Front-view vertical utility bench for seated dumbbell / Arnold shoulder presses. */
    fun drawVerticalBenchFront(
        c: Canvas,
        cx: Float,
        backTopY: Float,
        seatY: Float,
        floorY: Float
    ) {
        drawPad(c, cx - 13f, backTopY, cx + 13f, seatY - 2f, 5f)
        drawPad(c, cx - 22f, seatY, cx + 22f, seatY + 10f, 4f)
        c.drawLine(cx - 14f, seatY + 10f, cx - 16f, floorY, equipmentStroke)
        c.drawLine(cx + 14f, seatY + 10f, cx + 16f, floorY, equipmentStroke)
        c.drawLine(cx - 24f, floorY, cx + 24f, floorY, equipmentStroke)
    }

    /** Left-side single-column cable tower with weight stack & low pulley wheel. */
    fun drawLowSinglePulleyTower(
        c: Canvas,
        towerX: Float,
        topY: Float,
        pulleyY: Float,
        floorY: Float
    ) {
        c.drawLine(towerX, topY, towerX, floorY, equipmentStroke)
        c.drawLine(towerX - 14f, floorY, towerX + 16f, floorY, equipmentStroke)
        drawPad(c, towerX - 18f, floorY - 76f, towerX - 4f, floorY - 12f, 3f)
        var sy = floorY - 64f
        while (sy < floorY - 16f) {
            c.drawLine(towerX - 17f, sy, towerX - 5f, sy, equipmentThinStroke)
            sy += 12f
        }
        drawPulleyWheel(c, towerX + 8f, pulleyY, 6f)
    }

    /** Draws an Olympic barbell: either side-profile (plate disc + collar) or front-view full bar. */
    fun drawOlympicBarbell(
        c: Canvas,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        plateRadius: Float
    ) {
        val dist = hypot(x2 - x1, y2 - y1)
        if (dist < 2f) {
            // Side profile view: 3D beveled bumper plate, metallic sleeve & collar ring
            shaderMatrix.reset()
            shaderMatrix.setScale(plateRadius, plateRadius)
            shaderMatrix.postTranslate(x1, y1)
            plateBevelShader.setLocalMatrix(shaderMatrix)
            c.drawCircle(x1, y1, plateRadius, plateFillPaint)
            c.drawCircle(x1, y1, plateRadius * 0.72f, equipmentThinStroke)
            c.drawCircle(x1, y1, plateRadius * 0.34f, hubFill)
            c.drawCircle(x1, y1, 2.2f, jointFill)
        } else {
            // Front view full Olympic bar with twin stacked plates on each sleeve
            shaderMatrix.reset()
            shaderMatrix.postTranslate(0f, (y1 + y2) * 0.5f)
            barMetallicShader.setLocalMatrix(shaderMatrix)
            c.drawLine(x1, y1, x2, y2, barStroke)
            drawBarbellSleevePlates(c, x1 + 8f, y1, plateRadius)
            drawBarbellSleevePlates(c, x2 - 8f, y2, plateRadius)
        }
    }

    private fun drawBarbellSleevePlates(c: Canvas, cx: Float, cy: Float, h: Float) {
        shaderMatrix.reset()
        shaderMatrix.setScale(4f, h)
        shaderMatrix.postTranslate(cx, cy)
        plateBevelShader.setLocalMatrix(shaderMatrix)
        tempRect.set(cx - 4.5f, cy - h, cx + 1.5f, cy + h)
        c.drawRoundRect(tempRect, 2.2f, 2.2f, plateFillPaint)
        tempRect.set(cx + 2.5f, cy - h * 0.74f, cx + 6.5f, cy + h * 0.74f)
        c.drawRoundRect(tempRect, 1.8f, 1.8f, equipmentFill)
        c.drawRoundRect(tempRect, 1.8f, 1.8f, equipmentThinStroke)
    }

    /** Draws a crisp pair of dumbbells (or single dumbbell when second coordinates are NaN). */
    fun drawDumbbells(
        c: Canvas,
        x1: Float,
        y1: Float,
        angle1Deg: Float,
        x2: Float,
        y2: Float,
        angle2Deg: Float
    ) {
        drawSingleDumbbell(c, x1, y1, angle1Deg)
        if (!x2.isNaN() && !y2.isNaN()) {
            drawSingleDumbbell(c, x2, y2, angle2Deg)
        }
    }

    private fun drawSingleDumbbell(c: Canvas, cx: Float, cy: Float, angleDeg: Float) {
        c.save()
        if (angleDeg != 0f) {
            c.rotate(angleDeg, cx, cy)
        }
        shaderMatrix.reset()
        shaderMatrix.postTranslate(0f, cy)
        barMetallicShader.setLocalMatrix(shaderMatrix)
        c.drawLine(cx - 8f, cy, cx + 8f, cy, barStroke)

        shaderMatrix.reset()
        shaderMatrix.setScale(4f, 6.5f)
        shaderMatrix.postTranslate(cx - 9f, cy)
        plateBevelShader.setLocalMatrix(shaderMatrix)
        tempRect.set(cx - 12f, cy - 6.5f, cx - 6.5f, cy + 6.5f)
        c.drawRoundRect(tempRect, 2.2f, 2.2f, plateFillPaint)

        shaderMatrix.reset()
        shaderMatrix.setScale(4f, 6.5f)
        shaderMatrix.postTranslate(cx + 9f, cy)
        plateBevelShader.setLocalMatrix(shaderMatrix)
        tempRect.set(cx + 6.5f, cy - 6.5f, cx + 12f, cy + 6.5f)
        c.drawRoundRect(tempRect, 2.2f, 2.2f, plateFillPaint)
        c.restore()
    }

    fun drawPad(c: Canvas, left: Float, top: Float, right: Float, bottom: Float, radius: Float) {
        val h = max(1f, bottom - top)
        shaderMatrix.reset()
        shaderMatrix.setScale(1f, h)
        shaderMatrix.postTranslate(0f, (top + bottom) * 0.5f)
        padVolumeShader.setLocalMatrix(shaderMatrix)
        tempRect.set(left, top, right, bottom)
        c.drawRoundRect(tempRect, radius, radius, padFillPaint)
        c.drawRoundRect(tempRect, radius, radius, equipmentStroke)
    }

    fun drawPulleyWheel(c: Canvas, cx: Float, cy: Float, r: Float) {
        shaderMatrix.reset()
        shaderMatrix.setScale(r, r)
        shaderMatrix.postTranslate(cx, cy)
        padVolumeShader.setLocalMatrix(shaderMatrix)
        c.drawCircle(cx, cy, r, padFillPaint)
        c.drawCircle(cx, cy, r, equipmentStroke)
        c.drawCircle(cx, cy, r * 0.30f, jointFill)
    }

    // ================= ANATOMICAL BEZIER SILHOUETTE & CORAL MUSCLE MARKERS =================

    fun drawHead(c: Canvas, cx: Float, cy: Float, radius: Float) {
        tempPath.reset()
        // Organic cranium + subtle jawline chin contour
        tempPath.moveTo(cx, cy - radius)
        tempPath.cubicTo(
            cx + radius * 0.92f, cy - radius,
            cx + radius * 1.04f, cy - radius * 0.1f,
            cx + radius * 0.86f, cy + radius * 0.45f
        )
        tempPath.cubicTo(
            cx + radius * 0.65f, cy + radius * 0.92f,
            cx + radius * 0.28f, cy + radius * 1.05f,
            cx, cy + radius * 1.05f
        )
        tempPath.cubicTo(
            cx - radius * 0.28f, cy + radius * 1.05f,
            cx - radius * 0.65f, cy + radius * 0.92f,
            cx - radius * 0.86f, cy + radius * 0.45f
        )
        tempPath.cubicTo(
            cx - radius * 1.04f, cy - radius * 0.1f,
            cx - radius * 0.92f, cy - radius,
            cx, cy - radius
        )
        tempPath.close()

        shaderMatrix.reset()
        shaderMatrix.setScale(radius, radius)
        shaderMatrix.postTranslate(cx, cy)
        headVolumeShader.setLocalMatrix(shaderMatrix)

        c.drawPath(tempPath, headFill)
        c.drawPath(tempPath, bodyOutlineStroke)
    }

    /** Organic athletic front torso (traps, clavicles, pecs & V-taper waist) using cubic Béziers. */
    fun drawFrontTorso(c: Canvas, cx: Float, shY: Float, hipY: Float, shoulderHalfW: Float) {
        val waistHalfW = shoulderHalfW * 0.62f
        val midY = lerp(shY, hipY, 0.48f)

        tempPath.reset()
        // Neck & upper trapezius collar
        tempPath.moveTo(cx - 4.5f, shY - 9f)
        tempPath.cubicTo(
            cx - 6f, shY - 4f,
            cx - shoulderHalfW * 0.55f, shY - 2f,
            cx - shoulderHalfW, shY + 1f
        )
        tempPath.cubicTo(
            cx - shoulderHalfW * 1.08f, shY + 6f,
            cx - waistHalfW * 1.15f, midY,
            cx - waistHalfW, hipY
        )
        tempPath.cubicTo(
            cx - waistHalfW * 0.5f, hipY + 4f,
            cx + waistHalfW * 0.5f, hipY + 4f,
            cx + waistHalfW, hipY
        )
        tempPath.cubicTo(
            cx + waistHalfW * 1.15f, midY,
            cx + shoulderHalfW * 1.08f, shY + 6f,
            cx + shoulderHalfW, shY + 1f
        )
        tempPath.cubicTo(
            cx + shoulderHalfW * 0.55f, shY - 2f,
            cx + 6f, shY - 4f,
            cx + 4.5f, shY - 9f
        )
        tempPath.close()

        shaderMatrix.reset()
        shaderMatrix.setScale(shoulderHalfW, 1f)
        shaderMatrix.postTranslate(cx, 0f)
        primaryBodyShader.setLocalMatrix(shaderMatrix)

        c.drawPath(tempPath, bodyFillPaint)
        c.drawPath(tempPath, bodyOutlineStroke)

        // Subtle anatomical linea alba & pec curves
        tempPath.reset()
        tempPath.moveTo(cx, shY + 4f)
        tempPath.lineTo(cx, hipY - 4f)
        tempPath.moveTo(cx - shoulderHalfW * 0.72f, shY + 11f)
        tempPath.quadTo(cx - shoulderHalfW * 0.35f, shY + 15f, cx - 1.5f, shY + 11f)
        tempPath.moveTo(cx + shoulderHalfW * 0.72f, shY + 11f)
        tempPath.quadTo(cx + shoulderHalfW * 0.35f, shY + 15f, cx + 1.5f, shY + 11f)
        c.drawPath(tempPath, anatomyDetailStroke)
    }

    fun drawLimb(c: Canvas, x1: Float, y1: Float, x2: Float, y2: Float) {
        drawOrganicSegment(c, x1, y1, x2, y2, secondary = false)
    }

    fun drawSecondaryLimb(c: Canvas, x1: Float, y1: Float, x2: Float, y2: Float) {
        drawOrganicSegment(c, x1, y1, x2, y2, secondary = true)
    }

    fun drawPolyline(c: Canvas, vararg coords: Float) {
        if (coords.size < 4) {
            return
        }
        var i = 0
        while (i + 3 < coords.size) {
            drawOrganicSegment(c, coords[i], coords[i + 1], coords[i + 2], coords[i + 3], secondary = false)
            i += 2
        }
    }

    private fun drawOrganicSegment(
        c: Canvas,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        secondary: Boolean
    ) {
        val dx = x2 - x1
        val dy = y2 - y1
        val len = hypot(dx, dy)
        if (len < 1.2f) {
            return
        }

        // Proportion muscle fullness naturally by anatomical segment length
        val rStart: Float
        val rBelly: Float
        val rEnd: Float
        val bellyBias: Float
        if (len >= 50f) {
            // Torso / long thigh contour
            rStart = 6.2f
            rBelly = 7.8f
            rEnd = 4.9f
            bellyBias = 0.36f
        } else if (len >= 34f) {
            // Upper arm / thigh / calf
            rStart = 4.3f
            rBelly = 5.6f
            rEnd = 3.2f
            bellyBias = 0.38f
        } else {
            // Forearm / lower segment
            rStart = 3.5f
            rBelly = 4.5f
            rEnd = 2.5f
            bellyBias = 0.35f
        }

        buildOrganicMuscleSegmentPath(tempPath, x1, y1, x2, y2, rStart, rBelly, rEnd, bellyBias)

        val deg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        shaderMatrix.reset()
        shaderMatrix.setScale(rBelly, 1f)
        shaderMatrix.postRotate(deg + 90f)
        shaderMatrix.postTranslate((x1 + x2) * 0.5f, (y1 + y2) * 0.5f)

        if (secondary) {
            secondaryBodyShader.setLocalMatrix(shaderMatrix)
            c.drawPath(tempPath, bodySecondaryFillPaint)
            c.drawPath(tempPath, bodySecondaryOutlineStroke)
        } else {
            primaryBodyShader.setLocalMatrix(shaderMatrix)
            c.drawPath(tempPath, bodyFillPaint)
            c.drawPath(tempPath, bodyOutlineStroke)
        }
    }

    fun drawJoint(c: Canvas, cx: Float, cy: Float) {
        val r = 3.2f
        shaderMatrix.reset()
        shaderMatrix.setScale(r, r)
        shaderMatrix.postTranslate(cx, cy)
        jointSphereShader.setLocalMatrix(shaderMatrix)
        c.drawCircle(cx, cy, r, jointSpherePaint)
        c.drawCircle(cx, cy, r, bodyOutlineStroke)
    }

    fun drawFocalJoint(c: Canvas, cx: Float, cy: Float, p: Float) {
        val haloR = 8.5f + 2.6f * p
        focalOuter.alpha = (48 + 56 * p).roundToInt()
        c.drawCircle(cx, cy, haloR, focalOuter)
        c.drawCircle(cx, cy, 5.2f, focalRing)
        c.drawCircle(cx, cy, 2.4f, focalCenter)
    }

    fun drawMuscleZone(
        c: Canvas,
        cx: Float,
        cy: Float,
        rx: Float,
        ry: Float,
        angleDeg: Float,
        p: Float,
        isConcentric: Boolean
    ) {
        val intensity = clamp01(p * if (isConcentric) 1.0f else 0.78f)
        val pulseScale = 0.92f + 0.28f * intensity
        val hRx = rx * 1.48f * pulseScale
        val hRy = ry * 1.48f * pulseScale
        val cRx = rx * pulseScale
        val cRy = ry * pulseScale

        c.save()
        if (angleDeg != 0f) {
            c.rotate(angleDeg, cx, cy)
        }

        // Soft anatomical red/coral outer halo
        muscleHalo.alpha = (28 + 68 * intensity).roundToInt()
        buildFusiformMusclePath(musclePath, cx, cy, hRx, hRy)
        c.drawPath(musclePath, muscleHalo)

        // Volumetric coral muscle belly with radial gradient
        shaderMatrix.reset()
        shaderMatrix.setScale(cRx, cRy)
        shaderMatrix.postTranslate(cx, cy)
        muscleCoralShader.setLocalMatrix(shaderMatrix)
        muscleCore.alpha = (135 + 115 * intensity).roundToInt()
        buildFusiformMusclePath(musclePath, cx, cy, cRx, cRy)
        c.drawPath(musclePath, muscleCore)

        // Subtle anatomical muscle fiber striations along the belly
        muscleFiberStroke.alpha = (55 + 75 * intensity).roundToInt()
        musclePath.reset()
        musclePath.moveTo(cx - cRx * 0.65f, cy - cRy * 0.28f)
        musclePath.quadTo(cx, cy - cRy * 0.48f, cx + cRx * 0.65f, cy - cRy * 0.28f)
        musclePath.moveTo(cx - cRx * 0.72f, cy)
        musclePath.lineTo(cx + cRx * 0.72f, cy)
        musclePath.moveTo(cx - cRx * 0.65f, cy + cRy * 0.28f)
        musclePath.quadTo(cx, cy + cRy * 0.48f, cx + cRx * 0.65f, cy + cRy * 0.28f)
        c.drawPath(musclePath, muscleFiberStroke)

        c.restore()
    }

    fun drawMotionLine(
        c: Canvas,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        p: Float,
        isConcentric: Boolean
    ) {
        if (motionCueDrawnThisFrame) {
            return
        }
        val rawDx = x2 - x1
        val rawDy = y2 - y1
        val rawLen = hypot(rawDx, rawDy)
        if (rawLen < 0.5f) {
            return
        }
        motionCueDrawnThisFrame = true
        val ux = rawDx / rawLen
        val uy = rawDy / rawLen

        val sx1: Float
        val sy1: Float
        val sx2: Float
        val sy2: Float
        if (abs(ux) >= abs(uy)) {
            // Horizontal-dominant path -> clear top lane above the figure
            val cx = STAGE_WIDTH * 0.5f
            val cy = -MOTION_LANE_TOP * 0.52f
            val halfLen = 32f
            val dirX = if (ux >= 0f) 1f else -1f
            sx1 = cx - dirX * halfLen
            sx2 = cx + dirX * halfLen
            sy1 = cy
            sy2 = cy
        } else {
            // Vertical or diagonal path -> clear right lateral lane beside the figure
            val cx = STAGE_WIDTH + MOTION_LANE_RIGHT * 0.52f
            val cy = STAGE_HEIGHT * 0.54f
            val halfLen = 30f
            val clampedUx = ux.coerceIn(-0.34f, 0.34f)
            val norm = hypot(clampedUx, uy)
            val dxUnit = if (norm > 0.001f) clampedUx / norm else 0f
            val dyUnit = if (norm > 0.001f) uy / norm else if (uy >= 0f) 1f else -1f
            sx1 = cx - dxUnit * halfLen
            sy1 = cy - dyUnit * halfLen
            sx2 = cx + dxUnit * halfLen
            sy2 = cy + dyUnit * halfLen
        }

        c.drawLine(sx1, sy1, sx2, sy2, guideDash)
        val angle = atan2((sy2 - sy1).toDouble(), (sx2 - sx1).toDouble()).toFloat()
        val dirAngle = if (isConcentric) angle else angle + PI.toFloat()
        val headT = clamp01(if (isConcentric) 0.25f + 0.65f * p else 0.10f + 0.65f * p)
        drawArrowhead(c, lerp(sx1, sx2, headT), lerp(sy1, sy2, headT), dirAngle, 7.2f)
        drawArrowhead(c, if (isConcentric) sx2 else sx1, if (isConcentric) sy2 else sy1, dirAngle, 5.4f)
    }

    fun drawMotionArc(
        c: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        startDeg: Float,
        endDeg: Float,
        p: Float,
        isConcentric: Boolean
    ) {
        if (motionCueDrawnThisFrame) {
            return
        }
        motionCueDrawnThisFrame = true

        // Place arc guide in the clear right lateral lane so it never overlaps body or apparatus
        val clearCx = STAGE_WIDTH + MOTION_LANE_RIGHT * 0.50f
        val clearCy = STAGE_HEIGHT * 0.54f
        val clearR = 13.5f

        tempRect.set(clearCx - clearR, clearCy - clearR, clearCx + clearR, clearCy + clearR)
        c.drawArc(tempRect, startDeg, endDeg - startDeg, false, guideDash)

        val sweep = endDeg - startDeg
        val sign = if (sweep >= 0f) 1f else -1f
        val t = clamp01(if (isConcentric) 0.25f + 0.65f * p else 0.10f + 0.65f * p)
        val deg = lerp(startDeg, endDeg, t)
        val rad = Math.toRadians(deg.toDouble())
        val ax = clearCx + cos(rad).toFloat() * clearR
        val ay = clearCy + sin(rad).toFloat() * clearR
        val tangent = (rad + (if (isConcentric) sign else -sign) * PI * 0.5).toFloat()
        drawArrowhead(c, ax, ay, tangent, 6.8f)

        val tipDeg = if (isConcentric) endDeg else startDeg
        val tipRad = Math.toRadians(tipDeg.toDouble())
        val tx = clearCx + cos(tipRad).toFloat() * clearR
        val ty = clearCy + sin(tipRad).toFloat() * clearR
        val tipTangent = (tipRad + (if (isConcentric) sign else -sign) * PI * 0.5).toFloat()
        drawArrowhead(c, tx, ty, tipTangent, 5.2f)
    }

    fun drawArrowhead(c: Canvas, tipX: Float, tipY: Float, angleRad: Float, size: Float) {
        val wing = size * 0.56f
        val cosVal = cos(angleRad)
        val sinVal = sin(angleRad)
        val bx = tipX - cosVal * size
        val by = tipY - sinVal * size
        tempPath.reset()
        tempPath.moveTo(tipX, tipY)
        tempPath.lineTo(bx - sinVal * wing, by + cosVal * wing)
        tempPath.lineTo(bx + sinVal * wing, by - cosVal * wing)
        tempPath.close()
        c.drawPath(tempPath, arrowFill)
    }

    fun drawPlate(c: Canvas, cx: Float, cy: Float, radius: Float) {
        c.drawCircle(cx, cy, radius, weightFill)
        c.drawCircle(cx, cy, radius * 0.36f, hubFill)
    }

    companion object {
        const val STAGE_WIDTH = 260f
        const val STAGE_HEIGHT = 176f
        private const val MOTION_LANE_RIGHT = 34f
        private const val MOTION_LANE_TOP = 18f
        private const val DASH_FRAME_COUNT = 12
        private const val ANATOMICAL_PAINT_FLAGS =
            Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG

        /**
         * Pure analytical 2-bone IK solver (also unit-testable in JVM without Android Canvas).
         * In Android Canvas coordinates (X right, Y down), the perpendicular basis is `(-uy, +ux)`,
         * which rotates the root-to-target vector 90 degrees clockwise.
         */
        @JvmStatic
        fun solveTwoBoneIK(
            rootX: Float,
            rootY: Float,
            targetX: Float,
            targetY: Float,
            len1: Float,
            len2: Float,
            bendSign: Float,
            out: FloatArray
        ) {
            val dx = targetX - rootX
            val dy = targetY - rootY
            val rawDist = hypot(dx, dy)
            val minD = abs(len1 - len2) + 0.5f
            val maxD = (len1 + len2) - 0.5f
            val dist = rawDist.coerceIn(minD, maxD)

            if (rawDist < 0.001f) {
                out[0] = rootX
                out[1] = rootY + len1
                return
            }
            val ux = dx / rawDist
            val uy = dy / rawDist
            val along = (len1 * len1 - len2 * len2 + dist * dist) / (2f * dist)
            val perpSq = max(0f, len1 * len1 - along * along)
            val perp = sqrt(perpSq) * bendSign

            out[0] = rootX + ux * along - uy * perp
            out[1] = rootY + uy * along + ux * perp
        }

        private fun buildOrganicMuscleSegmentPath(
            out: Path,
            x1: Float,
            y1: Float,
            x2: Float,
            y2: Float,
            rStart: Float,
            rBelly: Float,
            rEnd: Float,
            bellyBias: Float
        ) {
            val dx = x2 - x1
            val dy = y2 - y1
            val len = hypot(dx, dy)
            val ux = dx / len
            val uy = dy / len
            val nx = -uy
            val ny = ux

            val bx = lerp(x1, x2, bellyBias)
            val by = lerp(y1, y2, bellyBias)
            val c1t = bellyBias * 0.45f
            val c2t = lerp(bellyBias, 1f, 0.52f)

            out.reset()
            // Start cap (proximal joint)
            out.moveTo(x1 + nx * rStart, y1 + ny * rStart)
            // Side A: swell to muscle belly then taper to distal tendon
            out.cubicTo(
                lerp(x1, x2, c1t) + nx * rBelly * 1.02f, lerp(y1, y2, c1t) + ny * rBelly * 1.02f,
                bx + nx * rBelly, by + ny * rBelly,
                lerp(x1, x2, c2t) + nx * lerp(rBelly, rEnd, 0.45f),
                lerp(y1, y2, c2t) + ny * lerp(rBelly, rEnd, 0.45f)
            )
            out.quadTo(
                x2 + nx * rEnd * 0.9f, y2 + ny * rEnd * 0.9f,
                x2 + ux * rEnd, y2 + uy * rEnd
            )
            // Distal cap -> Side B
            out.quadTo(
                x2 - nx * rEnd * 0.9f, y2 - ny * rEnd * 0.9f,
                lerp(x1, x2, c2t) - nx * lerp(rBelly, rEnd, 0.45f),
                lerp(y1, y2, c2t) - ny * lerp(rBelly, rEnd, 0.45f)
            )
            out.cubicTo(
                bx - nx * rBelly * 0.94f, by - ny * rBelly * 0.94f,
                lerp(x1, x2, c1t) - nx * rBelly * 0.96f, lerp(y1, y2, c1t) - ny * rBelly * 0.96f,
                x1 - nx * rStart, y1 - ny * rStart
            )
            out.quadTo(x1 - ux * rStart, y1 - uy * rStart, x1 + nx * rStart, y1 + ny * rStart)
            out.close()
        }

        private fun buildFusiformMusclePath(
            out: Path,
            cx: Float,
            cy: Float,
            rx: Float,
            ry: Float
        ) {
            out.reset()
            out.moveTo(cx - rx, cy)
            out.cubicTo(cx - rx * 0.6f, cy - ry * 1.15f, cx + rx * 0.6f, cy - ry * 1.15f, cx + rx, cy)
            out.cubicTo(cx + rx * 0.6f, cy + ry * 1.15f, cx - rx * 0.6f, cy + ry * 1.15f, cx - rx, cy)
            out.close()
        }

        @JvmStatic
        fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

        private fun clamp01(v: Float): Float = v.coerceIn(0f, 1f)
    }
}
