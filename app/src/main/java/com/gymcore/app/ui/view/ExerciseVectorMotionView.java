package com.gymcore.app.ui.view;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.gymcore.app.R;

import java.util.Locale;

/**
 * Hardware-accelerated 60 fps biomechanical vector demonstration view.
 * Renders 56 dedicated 1-to-1 exercise scenes with:
 * - Detailed gym apparatus helpers (benches, pulley rigs, Olympic barbells, dumbbells, squat racks, machines)
 * - Articulated body postures solved via 2-bone inverse kinematics (constant anatomical limb lengths)
 * - Semantic pulsing muscle belly (#10B981 light / #34D399 dark) synced with concentric contraction
 * - Animated dashed motion trajectories with directional arrows (#2563EB light / #38BDF8 dark)
 * - Focal driving-joint indicator and integrated localized legend inside the viewport
 */
public class ExerciseVectorMotionView extends View {

    public static final float STAGE_WIDTH = 260f;
    public static final float STAGE_HEIGHT = 176f;
    private static final float MOTION_LANE_RIGHT = 34f;
    private static final float MOTION_LANE_TOP = 18f;
    private static final int DASH_FRAME_COUNT = 12;

    public enum MovementType {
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

        public boolean isSpecific() {
            return this != GENERIC_DUMBBELL;
        }

        @Nullable
        public static MovementType fromMotionType(@Nullable String raw) {
            if (raw == null) {
                return null;
            }
            String clean = raw.trim().toUpperCase(Locale.US);
            if (clean.isEmpty()) {
                return null;
            }
            // Backward-compatible aliases from previous catalog revisions
            if ("DIPS_PARALLEL".equals(clean)) return DIPS;
            if ("PULL_UP_LAT_PULLDOWN".equals(clean)) return PULL_UP;
            if ("HAMMER_PREACHER_CURL".equals(clean)) return PREACHER_CURL;
            if ("TRICEP_OVERHEAD_SKULLCRUSHER".equals(clean)) return SKULLCRUSHER;
            if ("LYING_LEG_CURL".equals(clean)) return LEG_CURL;
            if ("BENCH_PRESS_INCLINE".equals(clean)) return DUMBBELL_INCLINE_PRESS;
            if ("OVERHEAD_PRESS".equals(clean)) return BARBELL_OVERHEAD_PRESS;
            if ("BICEP_CURL".equals(clean)) return BARBELL_BICEP_CURL;
            if ("FRONT_GOBLET_SQUAT".equals(clean)) return GOBLET_SQUAT;
            try {
                return MovementType.valueOf(clean);
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }

        @NonNull
        public static MovementType fromMotionTypeOrFallback(@Nullable String motionType,
                                                            @Nullable String animationAsset) {
            MovementType exact = fromMotionType(motionType);
            if (exact != null) {
                return exact;
            }
            return fromAnimationAsset(animationAsset);
        }

        @NonNull
        public static MovementType fromAnimationAsset(@Nullable String asset) {
            if (asset == null) {
                return GENERIC_DUMBBELL;
            }
            if (asset.contains("press_horizontal")) return BENCH_PRESS_FLAT;
            if (asset.contains("press_vertical")) return BARBELL_OVERHEAD_PRESS;
            if (asset.contains("pull_vertical")) return PULL_UP;
            if (asset.contains("row_pull")) return BARBELL_BENT_ROW;
            if (asset.contains("curl_arm")) return BARBELL_BICEP_CURL;
            if (asset.contains("squat")) return BACK_SQUAT;
            if (asset.contains("hinge_deadlift")) return CONVENTIONAL_DEADLIFT;
            if (asset.contains("core_plank")) return CORE_PLANK;
            return GENERIC_DUMBBELL;
        }
    }

    private MovementType movementType = MovementType.GENERIC_DUMBBELL;
    /** 0 = stretched/eccentric start, 1 = peak concentric contraction. */
    private float phase = 0f;
    private float rawCycle = 0f;
    private boolean concentric = true;
    private ValueAnimator animator;

    private static final int ANATOMICAL_PAINT_FLAGS =
            Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG;

    // Preallocated paints & reusable geometry (zero allocations in onDraw)
    final Paint bodyStroke = new Paint(ANATOMICAL_PAINT_FLAGS);
    final Paint bodySecondaryStroke = new Paint(ANATOMICAL_PAINT_FLAGS);
    final Paint bodyFillPaint = new Paint(ANATOMICAL_PAINT_FLAGS);
    final Paint bodySecondaryFillPaint = new Paint(ANATOMICAL_PAINT_FLAGS);
    final Paint bodyOutlineStroke = new Paint(ANATOMICAL_PAINT_FLAGS);
    final Paint bodySecondaryOutlineStroke = new Paint(ANATOMICAL_PAINT_FLAGS);
    final Paint anatomyDetailStroke = new Paint(ANATOMICAL_PAINT_FLAGS);
    final Paint headFill = new Paint(ANATOMICAL_PAINT_FLAGS);
    final Paint jointFill = new Paint(ANATOMICAL_PAINT_FLAGS);
    final Paint equipmentStroke = new Paint(ANATOMICAL_PAINT_FLAGS);
    final Paint equipmentThinStroke = new Paint(ANATOMICAL_PAINT_FLAGS);
    final Paint equipmentFill = new Paint(ANATOMICAL_PAINT_FLAGS);
    final Paint cableStroke = new Paint(ANATOMICAL_PAINT_FLAGS);
    final Paint floorStroke = new Paint(ANATOMICAL_PAINT_FLAGS);
    final Paint barStroke = new Paint(ANATOMICAL_PAINT_FLAGS);
    final Paint weightStroke = new Paint(ANATOMICAL_PAINT_FLAGS);
    final Paint weightFill = new Paint(ANATOMICAL_PAINT_FLAGS);
    final Paint hubFill = new Paint(ANATOMICAL_PAINT_FLAGS);
    final Paint guideDash = new Paint(ANATOMICAL_PAINT_FLAGS);
    final Paint arrowFill = new Paint(ANATOMICAL_PAINT_FLAGS);
    final Paint muscleHalo = new Paint(ANATOMICAL_PAINT_FLAGS);
    final Paint muscleCore = new Paint(ANATOMICAL_PAINT_FLAGS);
    final Paint muscleFiberStroke = new Paint(ANATOMICAL_PAINT_FLAGS);
    final Paint focalOuter = new Paint(ANATOMICAL_PAINT_FLAGS);
    final Paint focalRing = new Paint(ANATOMICAL_PAINT_FLAGS);
    final Paint focalCenter = new Paint(ANATOMICAL_PAINT_FLAGS);
    private final Paint floorShadowPaint = new Paint(ANATOMICAL_PAINT_FLAGS);
    private final Paint padFillPaint = new Paint(ANATOMICAL_PAINT_FLAGS);
    private final Paint plateFillPaint = new Paint(ANATOMICAL_PAINT_FLAGS);
    private final Paint jointSpherePaint = new Paint(ANATOMICAL_PAINT_FLAGS);

    private final Paint legendBgPaint = new Paint(ANATOMICAL_PAINT_FLAGS);
    private final Paint legendBorderPaint = new Paint(ANATOMICAL_PAINT_FLAGS);
    private final Paint legendTextPaint = new Paint(ANATOMICAL_PAINT_FLAGS);
    private final Paint legendDotPaint = new Paint(ANATOMICAL_PAINT_FLAGS);
    private final Paint legendArrowPaint = new Paint(ANATOMICAL_PAINT_FLAGS);

    private final DashPathEffect[] dashFrames = new DashPathEffect[DASH_FRAME_COUNT];
    final Path tempPath = new Path();
    final Path musclePath = new Path();
    final RectF tempRect = new RectF();
    final float[] ikOut = new float[2];
    private final Matrix shaderMatrix = new Matrix();
    private LinearGradient primaryBodyShader;
    private LinearGradient secondaryBodyShader;
    private RadialGradient headVolumeShader;
    private RadialGradient muscleCoralShader;
    private RadialGradient floorShadowShader;
    private LinearGradient padVolumeShader;
    private LinearGradient barMetallicShader;
    private RadialGradient plateBevelShader;
    private RadialGradient jointSphereShader;

    private String legendActiveMuscle = "Músculo activo";
    private String legendMotionPath = "Dirección del movimiento";
    private float density = 1f;
    private boolean motionCueDrawnThisFrame = false;

    public ExerciseVectorMotionView(Context context) {
        super(context);
        init(context);
    }

    public ExerciseVectorMotionView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public ExerciseVectorMotionView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        setLayerType(LAYER_TYPE_HARDWARE, null);
        density = context.getResources().getDisplayMetrics().density;

        boolean night = (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;

        int surfaceCard = ContextCompat.getColor(context, R.color.surface_card);
        int surfaceElevated = ContextCompat.getColor(context, R.color.surface_elevated);
        int borderSubtle = ContextCompat.getColor(context, R.color.border_subtle);
        int textSecondary = ContextCompat.getColor(context, R.color.text_secondary);

        // Adaptive anatomical palette (Light & Dark, zero muddy backgrounds):
        // Active muscle highlighted in anatomical red/coral (#EF4444 Light / #F87171 Dark)
        int silhouetteOutline = night ? 0xFFE4E4E7 : 0xFF27272A;
        int silhouetteSecondaryOutline = night ? 0xFF9CA3AF : 0xFF52525B;
        int bodyBaseLight = night ? 0xFF71717A : 0xFFFFFFFF;
        int bodyBaseMid = night ? 0xFF52525B : 0xFFE4E4E7;
        int bodyBaseDark = night ? 0xFF27272A : 0xFFB4B4BE;
        int secBaseLight = night ? 0xFF52525B : 0xFFE4E4E7;
        int secBaseDark = night ? 0xFF27272A : 0xFFA1A1AA;

        int apparatusColor = night ? 0xFF52525B : 0xFF3F3F46;
        int padTopColor = night ? 0xFF52525B : 0xFFD4D4D8;
        int padMidColor = night ? 0xFF3F3F46 : 0xFFA1A1AA;
        int padBottomColor = night ? 0xFF27272A : 0xFF71717A;
        int muscleCoral = 0xFFEF4444;
        int muscleCoralBright = 0xFFFCA5A5;
        int muscleCoralDeep = 0xFFB91C1C;
        int motionBlue = night ? 0xFF38BDF8 : 0xFF2563EB;
        int plateLight = night ? 0xFF7DD3FC : 0xFF60A5FA;
        int plateDeep = night ? 0xFF0369A1 : 0xFF1E40AF;

        bodyStroke.setStyle(Paint.Style.STROKE);
        bodyStroke.setColor(silhouetteOutline);
        bodyStroke.setStrokeWidth(5.4f);
        bodyStroke.setStrokeCap(Paint.Cap.ROUND);
        bodyStroke.setStrokeJoin(Paint.Join.ROUND);

        bodySecondaryStroke.setStyle(Paint.Style.STROKE);
        bodySecondaryStroke.setColor(ColorUtils.setAlphaComponent(silhouetteOutline, night ? 132 : 140));
        bodySecondaryStroke.setStrokeWidth(4.4f);
        bodySecondaryStroke.setStrokeCap(Paint.Cap.ROUND);
        bodySecondaryStroke.setStrokeJoin(Paint.Join.ROUND);

        primaryBodyShader = new LinearGradient(
                -1f, 0f, 1f, 0f,
                new int[]{bodyBaseLight, bodyBaseMid, bodyBaseDark},
                new float[]{0f, 0.5f, 1f},
                Shader.TileMode.CLAMP);
        bodyFillPaint.setStyle(Paint.Style.FILL);
        bodyFillPaint.setShader(primaryBodyShader);

        secondaryBodyShader = new LinearGradient(
                -1f, 0f, 1f, 0f,
                new int[]{secBaseLight, secBaseDark},
                new float[]{0f, 1f},
                Shader.TileMode.CLAMP);
        bodySecondaryFillPaint.setStyle(Paint.Style.FILL);
        bodySecondaryFillPaint.setShader(secondaryBodyShader);

        bodyOutlineStroke.setStyle(Paint.Style.STROKE);
        bodyOutlineStroke.setColor(ColorUtils.setAlphaComponent(silhouetteOutline, night ? 185 : 195));
        bodyOutlineStroke.setStrokeWidth(1.55f);
        bodyOutlineStroke.setStrokeCap(Paint.Cap.ROUND);
        bodyOutlineStroke.setStrokeJoin(Paint.Join.ROUND);

        bodySecondaryOutlineStroke.setStyle(Paint.Style.STROKE);
        bodySecondaryOutlineStroke.setColor(ColorUtils.setAlphaComponent(silhouetteSecondaryOutline, night ? 150 : 165));
        bodySecondaryOutlineStroke.setStrokeWidth(1.25f);
        bodySecondaryOutlineStroke.setStrokeCap(Paint.Cap.ROUND);
        bodySecondaryOutlineStroke.setStrokeJoin(Paint.Join.ROUND);

        anatomyDetailStroke.setStyle(Paint.Style.STROKE);
        anatomyDetailStroke.setColor(ColorUtils.setAlphaComponent(silhouetteOutline, night ? 72 : 58));
        anatomyDetailStroke.setStrokeWidth(1.05f);
        anatomyDetailStroke.setStrokeCap(Paint.Cap.ROUND);

        headVolumeShader = new RadialGradient(
                -0.25f, -0.25f, 1.15f,
                new int[]{bodyBaseLight, bodyBaseMid, bodyBaseDark},
                new float[]{0f, 0.6f, 1f},
                Shader.TileMode.CLAMP);
        headFill.setStyle(Paint.Style.FILL);
        headFill.setShader(headVolumeShader);

        jointFill.setStyle(Paint.Style.FILL);
        jointFill.setColor(silhouetteOutline);

        jointSphereShader = new RadialGradient(
                -0.3f, -0.3f, 1.15f,
                new int[]{bodyBaseLight, bodyBaseMid, bodyBaseDark},
                new float[]{0f, 0.55f, 1f},
                Shader.TileMode.CLAMP);
        jointSpherePaint.setStyle(Paint.Style.FILL);
        jointSpherePaint.setShader(jointSphereShader);

        floorShadowShader = new RadialGradient(
                0f, 0f, 1f,
                new int[]{
                        ColorUtils.setAlphaComponent(0xFF000000, night ? 120 : 54),
                        ColorUtils.setAlphaComponent(0xFF000000, night ? 48 : 20),
                        0x00000000
                },
                new float[]{0f, 0.55f, 1f},
                Shader.TileMode.CLAMP);
        floorShadowPaint.setStyle(Paint.Style.FILL);
        floorShadowPaint.setShader(floorShadowShader);

        padVolumeShader = new LinearGradient(
                0f, -0.5f, 0f, 0.5f,
                new int[]{padTopColor, padMidColor, padBottomColor},
                new float[]{0f, 0.48f, 1f},
                Shader.TileMode.CLAMP);
        padFillPaint.setStyle(Paint.Style.FILL);
        padFillPaint.setShader(padVolumeShader);

        barMetallicShader = new LinearGradient(
                0f, -2f, 0f, 2f,
                new int[]{night ? 0xFFF4F4F5 : 0xFF71717A, night ? 0xFFA1A1AA : 0xFF27272A},
                new float[]{0f, 1f},
                Shader.TileMode.CLAMP);

        plateBevelShader = new RadialGradient(
                -0.28f, -0.28f, 1.2f,
                new int[]{plateLight, motionBlue, plateDeep},
                new float[]{0f, 0.55f, 1f},
                Shader.TileMode.CLAMP);
        plateFillPaint.setStyle(Paint.Style.FILL);
        plateFillPaint.setShader(plateBevelShader);

        equipmentStroke.setStyle(Paint.Style.STROKE);
        equipmentStroke.setColor(apparatusColor);
        equipmentStroke.setStrokeWidth(3.6f);
        equipmentStroke.setStrokeCap(Paint.Cap.ROUND);
        equipmentStroke.setStrokeJoin(Paint.Join.ROUND);

        equipmentThinStroke.setStyle(Paint.Style.STROKE);
        equipmentThinStroke.setColor(ColorUtils.setAlphaComponent(apparatusColor, 200));
        equipmentThinStroke.setStrokeWidth(2.2f);
        equipmentThinStroke.setStrokeCap(Paint.Cap.ROUND);
        equipmentThinStroke.setStrokeJoin(Paint.Join.ROUND);

        equipmentFill.setStyle(Paint.Style.FILL);
        equipmentFill.setColor(ColorUtils.setAlphaComponent(apparatusColor, night ? 92 : 68));

        cableStroke.setStyle(Paint.Style.STROKE);
        cableStroke.setColor(ColorUtils.setAlphaComponent(night ? 0xFFA1A1AA : 0xFF52525B, 225));
        cableStroke.setStrokeWidth(2.0f);
        cableStroke.setStrokeCap(Paint.Cap.ROUND);

        floorStroke.setStyle(Paint.Style.STROKE);
        floorStroke.setColor(ColorUtils.setAlphaComponent(apparatusColor, 140));
        floorStroke.setStrokeWidth(2.6f);
        floorStroke.setStrokeCap(Paint.Cap.ROUND);

        barStroke.setStyle(Paint.Style.STROKE);
        barStroke.setColor(night ? 0xFFD4D4D8 : 0xFF27272A);
        barStroke.setShader(barMetallicShader);
        barStroke.setStrokeWidth(4.0f);
        barStroke.setStrokeCap(Paint.Cap.ROUND);

        weightStroke.setStyle(Paint.Style.STROKE);
        weightStroke.setColor(motionBlue);
        weightStroke.setStrokeWidth(4.4f);
        weightStroke.setStrokeCap(Paint.Cap.ROUND);
        weightStroke.setStrokeJoin(Paint.Join.ROUND);

        weightFill.setStyle(Paint.Style.FILL);
        weightFill.setColor(motionBlue);

        hubFill.setStyle(Paint.Style.FILL);
        hubFill.setColor(surfaceElevated);

        guideDash.setStyle(Paint.Style.STROKE);
        guideDash.setColor(ColorUtils.setAlphaComponent(motionBlue, night ? 215 : 205));
        guideDash.setStrokeWidth(2.6f);
        guideDash.setStrokeCap(Paint.Cap.ROUND);

        arrowFill.setStyle(Paint.Style.FILL);
        arrowFill.setColor(motionBlue);

        muscleCoralShader = new RadialGradient(
                -0.2f, -0.2f, 1.15f,
                new int[]{muscleCoralBright, muscleCoral, muscleCoralDeep},
                new float[]{0f, 0.55f, 1f},
                Shader.TileMode.CLAMP);

        muscleHalo.setStyle(Paint.Style.FILL);
        muscleHalo.setColor(muscleCoralDeep);

        muscleCore.setStyle(Paint.Style.FILL);
        muscleCore.setColor(muscleCoral);
        muscleCore.setShader(muscleCoralShader);

        muscleFiberStroke.setStyle(Paint.Style.STROKE);
        muscleFiberStroke.setColor(ColorUtils.setAlphaComponent(0xFFFFFFFF, night ? 105 : 120));
        muscleFiberStroke.setStrokeWidth(0.9f);
        muscleFiberStroke.setStrokeCap(Paint.Cap.ROUND);

        focalOuter.setStyle(Paint.Style.FILL);
        focalOuter.setColor(ColorUtils.setAlphaComponent(motionBlue, 55));

        focalRing.setStyle(Paint.Style.STROKE);
        focalRing.setColor(motionBlue);
        focalRing.setStrokeWidth(2.2f);

        focalCenter.setStyle(Paint.Style.FILL);
        focalCenter.setColor(night ? 0xFFFFFFFF : surfaceCard);

        for (int i = 0; i < DASH_FRAME_COUNT; i++) {
            float offset = (i / (float) DASH_FRAME_COUNT) * 12f;
            dashFrames[i] = new DashPathEffect(new float[]{6f, 6f}, offset);
        }

        legendBgPaint.setStyle(Paint.Style.FILL);
        legendBgPaint.setColor(ColorUtils.setAlphaComponent(surfaceCard, night ? 218 : 234));

        legendBorderPaint.setStyle(Paint.Style.STROKE);
        legendBorderPaint.setColor(ColorUtils.setAlphaComponent(borderSubtle, 185));
        legendBorderPaint.setStrokeWidth(1f * density);

        legendTextPaint.setColor(textSecondary);
        legendTextPaint.setTextSize(10.5f * density);
        legendTextPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));

        legendDotPaint.setStyle(Paint.Style.FILL);
        legendDotPaint.setColor(muscleCoral);

        legendArrowPaint.setStyle(Paint.Style.STROKE);
        legendArrowPaint.setColor(motionBlue);
        legendArrowPaint.setStrokeWidth(1.8f * density);
        legendArrowPaint.setStrokeCap(Paint.Cap.ROUND);
        legendArrowPaint.setStrokeJoin(Paint.Join.ROUND);

        refreshLocalizedLegend(context);
    }

    public void refreshLocalizedLegend(@NonNull Context context) {
        legendActiveMuscle = context.getString(R.string.guide_legend_active_muscle);
        legendMotionPath = context.getString(R.string.guide_legend_motion_path);
        invalidate();
    }

    public void setMovementType(@Nullable MovementType type) {
        this.movementType = type == null ? MovementType.GENERIC_DUMBBELL : type;
        invalidate();
    }

    public MovementType getMovementType() {
        return movementType;
    }

    public void startAnimation() {
        if (animator != null && animator.isRunning()) {
            return;
        }
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(2400L);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(anim -> {
            rawCycle = (float) anim.getAnimatedValue();
            concentric = rawCycle < 0.5f;
            phase = (float) (0.5 - 0.5 * Math.cos(rawCycle * Math.PI * 2.0));
            invalidate();
        });
        animator.start();
    }

    public void stopAnimation() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        startAnimation();
    }

    @Override
    protected void onDetachedFromWindow() {
        stopAnimation();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }

        float legendReserve = 28f * density;
        float stageAvailH = Math.max(40f, h - legendReserve);
        float totalW = STAGE_WIDTH + MOTION_LANE_RIGHT;
        float totalH = STAGE_HEIGHT + MOTION_LANE_TOP;
        float scale = Math.min(w / totalW, stageAvailH / totalH);
        float dx = (w - totalW * scale) * 0.5f;
        float dy = (stageAvailH - totalH * scale) * 0.5f + MOTION_LANE_TOP * scale;

        int frameIdx = Math.abs((int) (rawCycle * DASH_FRAME_COUNT * 2f)) % DASH_FRAME_COUNT;
        if (concentric) {
            frameIdx = (DASH_FRAME_COUNT - frameIdx) % DASH_FRAME_COUNT;
        }
        guideDash.setPathEffect(dashFrames[frameIdx]);
        motionCueDrawnThisFrame = false;

        canvas.save();
        canvas.translate(dx, dy);
        canvas.scale(scale, scale);

        ExerciseBiomechanicsRenderer.draw(this, canvas, movementType, phase, concentric);

        canvas.restore();

        drawIntegratedLegend(canvas, w, h);
    }

    private void drawIntegratedLegend(Canvas canvas, int w, int h) {
        float padH = 8f * density;
        float pillH = 21f * density;
        float margin = 4f * density;
        float top = h - pillH - margin;
        float bottom = h - margin;
        float centerY = (top + bottom) * 0.5f;
        Paint.FontMetrics fm = legendTextPaint.getFontMetrics();
        float textBaseline = centerY - (fm.ascent + fm.descent) * 0.5f;

        // Bottom-left pill: ● Active muscle
        float dotR = 3.8f * density;
        float leftTextW = legendTextPaint.measureText(legendActiveMuscle);
        float leftPillW = padH + dotR * 2f + 5f * density + leftTextW + padH;
        tempRect.set(margin, top, margin + leftPillW, bottom);
        canvas.drawRoundRect(tempRect, pillH * 0.5f, pillH * 0.5f, legendBgPaint);
        canvas.drawRoundRect(tempRect, pillH * 0.5f, pillH * 0.5f, legendBorderPaint);
        canvas.drawCircle(margin + padH + dotR, centerY, dotR, legendDotPaint);
        canvas.drawText(legendActiveMuscle, margin + padH + dotR * 2f + 5f * density,
                textBaseline, legendTextPaint);

        // Bottom-right pill: ➔ Motion direction
        float arrowW = 10f * density;
        float rightTextW = legendTextPaint.measureText(legendMotionPath);
        float rightPillW = padH + arrowW + 5f * density + rightTextW + padH;
        float rightLeft = Math.max(margin + leftPillW + 4f * density, w - margin - rightPillW);
        tempRect.set(rightLeft, top, w - margin, bottom);
        canvas.drawRoundRect(tempRect, pillH * 0.5f, pillH * 0.5f, legendBgPaint);
        canvas.drawRoundRect(tempRect, pillH * 0.5f, pillH * 0.5f, legendBorderPaint);

        float ax1 = rightLeft + padH;
        float ax2 = ax1 + arrowW;
        float ah = 3.2f * density;
        canvas.drawLine(ax1, centerY, ax2, centerY, legendArrowPaint);
        canvas.drawLine(ax2 - ah, centerY - ah, ax2, centerY, legendArrowPaint);
        canvas.drawLine(ax2 - ah, centerY + ah, ax2, centerY, legendArrowPaint);
        canvas.drawText(legendMotionPath, ax2 + 5f * density, textBaseline, legendTextPaint);
    }

    // ================= 2-BONE INVERSE KINEMATICS SOLVER =================

    /**
     * Exact analytical 2-bone inverse kinematics for anatomically constant upper-arm/forearm or
     * thigh/shin segment lengths. Writes the solved middle joint (elbow/knee) into {@link #ikOut}.
     *
     * @param bendSign +1 or -1 selecting the anatomical bend side of the joint.
     */
    void solveTwoBoneIK(float rootX, float rootY, float targetX, float targetY,
                        float len1, float len2, float bendSign) {
        solveTwoBoneIK(rootX, rootY, targetX, targetY, len1, len2, bendSign, ikOut);
    }

    /**
     * Pure analytical 2-bone IK solver (also unit-testable in JVM without Android Canvas).
     * In Android Canvas coordinates (X right, Y down), the perpendicular basis is {@code (-uy, +ux)},
     * which rotates the root-to-target vector 90 degrees clockwise.
     */
    public static void solveTwoBoneIK(float rootX, float rootY, float targetX, float targetY,
                                      float len1, float len2, float bendSign, float[] out) {
        float dx = targetX - rootX;
        float dy = targetY - rootY;
        float rawDist = (float) Math.hypot(dx, dy);
        float minD = Math.abs(len1 - len2) + 0.5f;
        float maxD = (len1 + len2) - 0.5f;
        float dist = Math.max(minD, Math.min(maxD, rawDist));

        if (rawDist < 0.001f) {
            out[0] = rootX;
            out[1] = rootY + len1;
            return;
        }
        float ux = dx / rawDist;
        float uy = dy / rawDist;
        float along = (len1 * len1 - len2 * len2 + dist * dist) / (2f * dist);
        float perpSq = Math.max(0f, len1 * len1 - along * along);
        float perp = (float) Math.sqrt(perpSq) * bendSign;

        out[0] = rootX + ux * along - uy * perp;
        out[1] = rootY + uy * along + ux * perp;
    }

    // ================= DEDICATED GYM APPARATUS VECTOR HELPERS =================

    void drawFloor(Canvas c, float y) {
        // Soft radial cast shadow beneath athlete/apparatus for 3D depth
        float shadowCx = STAGE_WIDTH * 0.5f;
        float shadowRx = STAGE_WIDTH * 0.36f;
        float shadowRy = 7.5f;
        shaderMatrix.reset();
        shaderMatrix.setScale(shadowRx, shadowRy);
        shaderMatrix.postTranslate(shadowCx, y + 2.5f);
        floorShadowShader.setLocalMatrix(shaderMatrix);
        tempRect.set(shadowCx - shadowRx, y - shadowRy + 2.5f,
                shadowCx + shadowRx, y + shadowRy + 2.5f);
        c.drawOval(tempRect, floorShadowPaint);
        c.drawLine(16f, y, STAGE_WIDTH - 16f, y, floorStroke);
    }

    void drawFloorMat(Canvas c, float left, float right, float floorY) {
        drawFloor(c, floorY);
        drawPad(c, left, floorY - 5f, right, floorY, 2.5f);
    }

    void drawCalfBlock(Canvas c, float left, float right, float topY, float floorY) {
        drawFloor(c, floorY);
        drawPad(c, left, topY, right, floorY, 3f);
        // Grip tread lines on top of step
        c.drawLine(left + 5f, topY + 4f, right - 5f, topY + 4f, equipmentThinStroke);
    }

    void drawFlatBench(Canvas c, float left, float right, float topY, float floorY, boolean withRack) {
        drawPad(c, left, topY, right, topY + 10f, 4f);
        float legL = left + 14f;
        float legR = right - 14f;
        c.drawLine(legL, topY + 10f, legL, floorY, equipmentStroke);
        c.drawLine(legR, topY + 10f, legR, floorY, equipmentStroke);
        c.drawLine(legL - 8f, floorY, legL + 8f, floorY, equipmentStroke);
        c.drawLine(legR - 8f, floorY, legR + 8f, floorY, equipmentStroke);
        c.drawLine(legL, topY + 24f, legR, topY + 24f, equipmentThinStroke);
        if (withRack) {
            float rackX = left + 22f;
            c.drawLine(rackX, topY - 58f, rackX, floorY, equipmentStroke);
            // J-cup hook
            c.drawLine(rackX, topY - 48f, rackX + 7f, topY - 48f, equipmentStroke);
            c.drawLine(rackX + 7f, topY - 48f, rackX + 7f, topY - 52f, equipmentStroke);
        }
    }

    void drawInclineBench(Canvas c, float pivotX, float pivotY, float angleDeg,
                          float backLen, float seatLen, float floorY) {
        // Support frame & floor rail
        float backEndX = pivotX - (float) Math.cos(Math.toRadians(angleDeg)) * backLen;
        float seatEndX = pivotX + seatLen;
        float railL = Math.min(backEndX, Math.min(pivotX, seatEndX)) - 6f;
        float railR = Math.max(backEndX, Math.max(pivotX, seatEndX)) + 6f;
        c.drawLine(railL, floorY, railR, floorY, equipmentStroke);

        float backFootX = pivotX - (float) Math.cos(Math.toRadians(angleDeg)) * (backLen * 0.65f);
        float backMidY = pivotY - (float) Math.sin(Math.toRadians(angleDeg)) * (backLen * 0.65f);
        c.drawLine(backFootX, backMidY + 4f, backFootX, floorY, equipmentStroke);
        c.drawLine(pivotX + seatLen * 0.55f, pivotY + 8f, pivotX + seatLen * 0.55f, floorY, equipmentStroke);

        // Angled backrest cushion (+angleDeg rotates (-backLen, 0) UP in Y-down Canvas coordinates)
        c.save();
        c.rotate(angleDeg, pivotX, pivotY);
        drawPad(c, pivotX - backLen, pivotY - 5f, pivotX + 2f, pivotY + 5f, 4f);
        c.restore();

        // Seat pad
        drawPad(c, Math.min(pivotX, seatEndX), pivotY - 2f, Math.max(pivotX, seatEndX), pivotY + 8f, 4f);
    }

    void drawInclineRack(Canvas c, float rackX, float topY, float floorY) {
        c.drawLine(rackX, topY, rackX, floorY, equipmentStroke);
        c.drawLine(rackX - 10f, floorY, rackX + 14f, floorY, equipmentStroke);
        // J-cup at upper incline bar height
        c.drawLine(rackX, topY + 12f, rackX + 8f, topY + 12f, equipmentStroke);
        c.drawLine(rackX + 8f, topY + 12f, rackX + 8f, topY + 7f, equipmentStroke);
    }

    void drawPreacherBench(Canvas c, float seatLeft, float padPivotX, float padPivotY, float floorY) {
        // Seat pad + vertical posts + cross brace
        drawPad(c, seatLeft, floorY - 38f, seatLeft + 44f, floorY - 29f, 4f);
        c.drawLine(seatLeft + 18f, floorY - 29f, seatLeft + 18f, floorY, equipmentStroke);
        c.drawLine(padPivotX, padPivotY + 4f, padPivotX, floorY, equipmentStroke);
        c.drawLine(seatLeft + 18f, floorY - 14f, padPivotX, floorY - 14f, equipmentThinStroke);
        c.drawLine(seatLeft + 8f, floorY, padPivotX + 12f, floorY, equipmentStroke);

        // 45° angled Scott preacher cushion + bar rest notch
        c.save();
        c.rotate(44f, padPivotX, padPivotY);
        drawPad(c, padPivotX - 24f, padPivotY - 5f, padPivotX + 34f, padPivotY + 5f, 4f);
        c.restore();
    }

    void drawHighPulleyRig(Canvas c, float towerX, float topY, float pulleyX, float pulleyY,
                           float floorY, boolean withSeatAndKneePads, float seatX) {
        // Vertical cable tower & base
        c.drawLine(towerX, topY, towerX, floorY, equipmentStroke);
        c.drawLine(pulleyX - 4f, topY, towerX + 14f, topY, equipmentStroke);
        c.drawLine(towerX - 10f, floorY, towerX + 20f, floorY, equipmentStroke);
        // Weight stack blocks
        float stackTop = floorY - 68f;
        drawPad(c, towerX + 4f, stackTop, towerX + 18f, floorY - 8f, 3f);
        for (float sy = stackTop + 12f; sy < floorY - 14f; sy += 12f) {
            c.drawLine(towerX + 5f, sy, towerX + 17f, sy, equipmentThinStroke);
        }
        drawPulleyWheel(c, pulleyX, pulleyY, 6f);

        if (withSeatAndKneePads) {
            // Lat pulldown seat + thigh knee roller pad
            drawPad(c, seatX - 24f, floorY - 40f, seatX + 22f, floorY - 31f, 4f);
            c.drawLine(seatX, floorY - 31f, seatX, floorY, equipmentStroke);
            c.drawLine(seatX, floorY - 10f, towerX, floorY - 10f, equipmentThinStroke);
            // Thigh roller brace
            c.drawLine(seatX + 20f, floorY - 58f, seatX + 20f, floorY - 31f, equipmentStroke);
            drawPad(c, seatX + 8f, floorY - 62f, seatX + 26f, floorY - 52f, 5f);
        }
    }

    void drawLowPulleyRig(Canvas c, float towerX, float pulleyY, float benchLeft, float benchRight,
                          float floorY) {
        // Tower & weight stack
        c.drawLine(towerX, 24f, towerX, floorY, equipmentStroke);
        drawPad(c, towerX + 4f, floorY - 76f, towerX + 18f, floorY - 10f, 3f);
        for (float sy = floorY - 64f; sy < floorY - 14f; sy += 12f) {
            c.drawLine(towerX + 5f, sy, towerX + 17f, sy, equipmentThinStroke);
        }
        drawPulleyWheel(c, towerX - 8f, pulleyY, 6.5f);

        // Long seated row bench + angled steel footrest plate
        drawPad(c, benchLeft, floorY - 38f, benchRight, floorY - 28f, 4f);
        c.drawLine(benchLeft + 14f, floorY - 28f, benchLeft + 14f, floorY, equipmentStroke);
        c.drawLine(benchRight - 10f, floorY - 28f, benchRight - 10f, floorY, equipmentStroke);
        c.drawLine(benchRight - 10f, floorY - 10f, towerX, floorY - 10f, equipmentThinStroke);
        // Angled footplate
        c.drawLine(towerX - 24f, floorY - 48f, towerX - 36f, floorY - 10f, equipmentStroke);
    }

    void drawDualCableCrossoverRig(Canvas c, float leftX, float rightX, float topY, float floorY) {
        // Top crossbar + twin cable columns + twin weight stacks + pulleys
        c.drawLine(leftX, topY, rightX, topY, equipmentThinStroke);
        c.drawLine(leftX, topY, leftX, floorY, equipmentStroke);
        c.drawLine(rightX, topY, rightX, floorY, equipmentStroke);
        c.drawLine(leftX - 10f, floorY, leftX + 10f, floorY, equipmentStroke);
        c.drawLine(rightX - 10f, floorY, rightX + 10f, floorY, equipmentStroke);
        drawPad(c, leftX - 12f, floorY - 64f, leftX - 2f, floorY - 10f, 2.5f);
        drawPad(c, rightX + 2f, floorY - 64f, rightX + 12f, floorY - 10f, 2.5f);
        drawPulleyWheel(c, leftX + 8f, topY + 8f, 5.5f);
        drawPulleyWheel(c, rightX - 8f, topY + 8f, 5.5f);
    }

    void drawSquatRack(Canvas c, float rackX, float topY, float floorY) {
        c.drawLine(rackX, topY, rackX, floorY, equipmentStroke);
        c.drawLine(rackX - 18f, floorY, rackX + 22f, floorY, equipmentStroke);
        c.drawLine(rackX - 14f, topY + 12f, rackX, topY + 26f, equipmentThinStroke);
        // Safety catch arm
        c.drawLine(rackX, floorY - 54f, rackX + 26f, floorY - 54f, equipmentThinStroke);
        // J-cup at upper shoulder height
        c.drawLine(rackX, topY + 26f, rackX + 8f, topY + 26f, equipmentStroke);
    }

    void drawLegPressMachine(Canvas c, float railX1, float railY1, float railX2, float railY2,
                             float backPivotX, float backPivotY, float floorY) {
        // Heavy steel base & 45° angled guide rails
        c.drawLine(46f, floorY, 214f, floorY, equipmentStroke);
        c.drawLine(railX1, railY1, railX2, railY2, equipmentStroke);
        c.drawLine(railX1 + 8f, railY1 + 8f, railX2 + 8f, railY2 + 8f, equipmentThinStroke);
        c.drawLine(railX2 - 18f, railY2 + 24f, railX2 - 18f, floorY, equipmentStroke);

        // Reclined backrest pad (+42° lifts left end UP behind athlete's back) + seat pad
        c.save();
        c.rotate(42f, backPivotX, backPivotY);
        drawPad(c, backPivotX - 58f, backPivotY - 6f, backPivotX + 4f, backPivotY + 4f, 4f);
        c.restore();
        drawPad(c, backPivotX - 2f, backPivotY + 2f, backPivotX + 30f, backPivotY + 12f, 4f);
    }

    void drawLegExtensionCurlMachine(Canvas c, boolean seated, float pivotX, float pivotY, float floorY) {
        if (seated) {
            // Backrest + seat + vertical legs + cam wheel at knee pivot
            drawPad(c, pivotX - 76f, pivotY - 46f, pivotX - 66f, pivotY + 14f, 4f);
            drawPad(c, pivotX - 70f, pivotY + 6f, pivotX + 2f, pivotY + 16f, 4f);
            c.drawLine(pivotX - 54f, pivotY + 16f, pivotX - 54f, floorY, equipmentStroke);
            c.drawLine(pivotX - 2f, pivotY + 16f, pivotX - 2f, floorY, equipmentStroke);
            c.drawLine(pivotX - 62f, floorY, pivotX + 10f, floorY, equipmentStroke);
            drawPulleyWheel(c, pivotX, pivotY, 6f);
        } else {
            // Prone padded leg curl deck + angled hip contour + knee pivot wheel
            drawPad(c, pivotX - 104f, pivotY + 6f, pivotX + 4f, pivotY + 16f, 4f);
            c.drawLine(pivotX - 90f, pivotY + 16f, pivotX - 90f, floorY, equipmentStroke);
            c.drawLine(pivotX - 8f, pivotY + 16f, pivotX - 8f, floorY, equipmentStroke);
            c.drawLine(pivotX - 98f, floorY, pivotX + 4f, floorY, equipmentStroke);
            drawPulleyWheel(c, pivotX, pivotY, 6f);
        }
    }

    void drawPullUpBar(Canvas c, float leftX, float rightX, float barY) {
        c.drawLine(leftX - 8f, barY, rightX + 8f, barY, barStroke);
        c.drawLine(leftX + 6f, barY - 14f, leftX + 6f, barY, equipmentStroke);
        c.drawLine(rightX - 6f, barY - 14f, rightX - 6f, barY, equipmentStroke);
        // Rubber grip zones
        c.drawLine(leftX + 24f, barY, leftX + 44f, barY, weightStroke);
        c.drawLine(rightX - 44f, barY, rightX - 24f, barY, weightStroke);
    }

    void drawParallelBars(Canvas c, float leftX, float rightX, float barY, float floorY) {
        c.drawLine(leftX, barY, leftX, floorY, equipmentStroke);
        c.drawLine(rightX, barY, rightX, floorY, equipmentStroke);
        c.drawLine(leftX - 12f, floorY, leftX + 12f, floorY, equipmentStroke);
        c.drawLine(rightX - 12f, floorY, rightX + 12f, floorY, equipmentStroke);
        c.drawLine(leftX - 8f, barY, leftX + 18f, barY, barStroke);
        c.drawLine(rightX - 18f, barY, rightX + 8f, barY, barStroke);
    }

    /** Seated horizontal chest press machine with rear weight stack, backrest & seat. */
    void drawSeatedPressMachine(Canvas c, float towerX, float backX, float seatRight,
                                float seatY, float floorY) {
        // Rear weight stack tower
        c.drawLine(towerX, 34f, towerX, floorY, equipmentStroke);
        c.drawLine(towerX - 10f, floorY, seatRight + 6f, floorY, equipmentStroke);
        drawPad(c, towerX - 16f, floorY - 76f, towerX - 2f, floorY - 10f, 3f);
        for (float sy = floorY - 64f; sy < floorY - 14f; sy += 12f) {
            c.drawLine(towerX - 15f, sy, towerX - 3f, sy, equipmentThinStroke);
        }
        // Overhead pivot beam
        c.drawLine(towerX, 38f, backX + 26f, 38f, equipmentStroke);
        drawPulleyWheel(c, backX + 22f, 44f, 5.5f);
        // Backrest & seat pads
        drawPad(c, backX - 6f, seatY - 62f, backX + 4f, seatY + 2f, 4f);
        drawPad(c, backX, seatY, seatRight, seatY + 10f, 4f);
        c.drawLine(backX + 18f, seatY + 10f, backX + 18f, floorY, equipmentStroke);
    }

    /** Front-view seated Pec Deck machine frame with overhead pivot arms & central pad. */
    void drawPecDeckMachine(Canvas c, float cx, float topY, float floorY) {
        c.drawLine(cx - 56f, topY, cx + 56f, topY, equipmentStroke);
        c.drawLine(cx, topY, cx, floorY, equipmentThinStroke);
        c.drawLine(cx - 42f, floorY, cx + 42f, floorY, equipmentStroke);
        drawPulleyWheel(c, cx - 44f, topY + 6f, 5f);
        drawPulleyWheel(c, cx + 44f, topY + 6f, 5f);
        // Central backrest & seat cushions
        drawPad(c, cx - 14f, 60f, cx + 14f, 114f, 5f);
        drawPad(c, cx - 22f, 116f, cx + 22f, 126f, 4f);
        c.drawLine(cx, 126f, cx, floorY, equipmentStroke);
    }

    /** Front-view vertical utility bench for seated dumbbell / Arnold shoulder presses. */
    void drawVerticalBenchFront(Canvas c, float cx, float backTopY, float seatY, float floorY) {
        drawPad(c, cx - 13f, backTopY, cx + 13f, seatY - 2f, 5f);
        drawPad(c, cx - 22f, seatY, cx + 22f, seatY + 10f, 4f);
        c.drawLine(cx - 14f, seatY + 10f, cx - 16f, floorY, equipmentStroke);
        c.drawLine(cx + 14f, seatY + 10f, cx + 16f, floorY, equipmentStroke);
        c.drawLine(cx - 24f, floorY, cx + 24f, floorY, equipmentStroke);
    }

    /** Left-side single-column cable tower with weight stack & low pulley wheel. */
    void drawLowSinglePulleyTower(Canvas c, float towerX, float topY, float pulleyY, float floorY) {
        c.drawLine(towerX, topY, towerX, floorY, equipmentStroke);
        c.drawLine(towerX - 14f, floorY, towerX + 16f, floorY, equipmentStroke);
        drawPad(c, towerX - 18f, floorY - 76f, towerX - 4f, floorY - 12f, 3f);
        for (float sy = floorY - 64f; sy < floorY - 16f; sy += 12f) {
            c.drawLine(towerX - 17f, sy, towerX - 5f, sy, equipmentThinStroke);
        }
        drawPulleyWheel(c, towerX + 8f, pulleyY, 6f);
    }

    /** Draws an Olympic barbell: either side-profile (plate disc + collar) or front-view full bar. */
    void drawOlympicBarbell(Canvas c, float x1, float y1, float x2, float y2, float plateRadius) {
        float dist = (float) Math.hypot(x2 - x1, y2 - y1);
        if (dist < 2f) {
            // Side profile view: 3D beveled bumper plate, metallic sleeve & collar ring
            shaderMatrix.reset();
            shaderMatrix.setScale(plateRadius, plateRadius);
            shaderMatrix.postTranslate(x1, y1);
            plateBevelShader.setLocalMatrix(shaderMatrix);
            c.drawCircle(x1, y1, plateRadius, plateFillPaint);
            c.drawCircle(x1, y1, plateRadius * 0.72f, equipmentThinStroke);
            c.drawCircle(x1, y1, plateRadius * 0.34f, hubFill);
            c.drawCircle(x1, y1, 2.2f, jointFill);
        } else {
            // Front view full Olympic bar with twin stacked plates on each sleeve
            shaderMatrix.reset();
            shaderMatrix.postTranslate(0f, (y1 + y2) * 0.5f);
            barMetallicShader.setLocalMatrix(shaderMatrix);
            c.drawLine(x1, y1, x2, y2, barStroke);
            drawBarbellSleevePlates(c, x1 + 8f, y1, plateRadius);
            drawBarbellSleevePlates(c, x2 - 8f, y2, plateRadius);
        }
    }

    private void drawBarbellSleevePlates(Canvas c, float cx, float cy, float h) {
        shaderMatrix.reset();
        shaderMatrix.setScale(4f, h);
        shaderMatrix.postTranslate(cx, cy);
        plateBevelShader.setLocalMatrix(shaderMatrix);
        tempRect.set(cx - 4.5f, cy - h, cx + 1.5f, cy + h);
        c.drawRoundRect(tempRect, 2.2f, 2.2f, plateFillPaint);
        tempRect.set(cx + 2.5f, cy - h * 0.74f, cx + 6.5f, cy + h * 0.74f);
        c.drawRoundRect(tempRect, 1.8f, 1.8f, equipmentFill);
        c.drawRoundRect(tempRect, 1.8f, 1.8f, equipmentThinStroke);
    }

    /** Draws a crisp pair of dumbbells (or single dumbbell when second coordinates are NaN). */
    void drawDumbbells(Canvas c, float x1, float y1, float angle1Deg,
                       float x2, float y2, float angle2Deg) {
        drawSingleDumbbell(c, x1, y1, angle1Deg);
        if (!Float.isNaN(x2) && !Float.isNaN(y2)) {
            drawSingleDumbbell(c, x2, y2, angle2Deg);
        }
    }

    private void drawSingleDumbbell(Canvas c, float cx, float cy, float angleDeg) {
        c.save();
        if (angleDeg != 0f) {
            c.rotate(angleDeg, cx, cy);
        }
        shaderMatrix.reset();
        shaderMatrix.postTranslate(0f, cy);
        barMetallicShader.setLocalMatrix(shaderMatrix);
        c.drawLine(cx - 8f, cy, cx + 8f, cy, barStroke);

        shaderMatrix.reset();
        shaderMatrix.setScale(4f, 6.5f);
        shaderMatrix.postTranslate(cx - 9f, cy);
        plateBevelShader.setLocalMatrix(shaderMatrix);
        tempRect.set(cx - 12f, cy - 6.5f, cx - 6.5f, cy + 6.5f);
        c.drawRoundRect(tempRect, 2.2f, 2.2f, plateFillPaint);

        shaderMatrix.reset();
        shaderMatrix.setScale(4f, 6.5f);
        shaderMatrix.postTranslate(cx + 9f, cy);
        plateBevelShader.setLocalMatrix(shaderMatrix);
        tempRect.set(cx + 6.5f, cy - 6.5f, cx + 12f, cy + 6.5f);
        c.drawRoundRect(tempRect, 2.2f, 2.2f, plateFillPaint);
        c.restore();
    }

    void drawPad(Canvas c, float left, float top, float right, float bottom, float radius) {
        float h = Math.max(1f, bottom - top);
        shaderMatrix.reset();
        shaderMatrix.setScale(1f, h);
        shaderMatrix.postTranslate(0f, (top + bottom) * 0.5f);
        padVolumeShader.setLocalMatrix(shaderMatrix);
        tempRect.set(left, top, right, bottom);
        c.drawRoundRect(tempRect, radius, radius, padFillPaint);
        c.drawRoundRect(tempRect, radius, radius, equipmentStroke);
    }

    void drawPulleyWheel(Canvas c, float cx, float cy, float r) {
        shaderMatrix.reset();
        shaderMatrix.setScale(r, r);
        shaderMatrix.postTranslate(cx, cy);
        padVolumeShader.setLocalMatrix(shaderMatrix);
        c.drawCircle(cx, cy, r, padFillPaint);
        c.drawCircle(cx, cy, r, equipmentStroke);
        c.drawCircle(cx, cy, r * 0.30f, jointFill);
    }

    // ================= ANATOMICAL BEZIER SILHOUETTE & CORAL MUSCLE MARKERS =================

    void drawHead(Canvas c, float cx, float cy, float radius) {
        tempPath.reset();
        // Organic cranium + subtle jawline chin contour
        tempPath.moveTo(cx, cy - radius);
        tempPath.cubicTo(cx + radius * 0.92f, cy - radius, cx + radius * 1.04f, cy - radius * 0.1f,
                cx + radius * 0.86f, cy + radius * 0.45f);
        tempPath.cubicTo(cx + radius * 0.65f, cy + radius * 0.92f, cx + radius * 0.28f, cy + radius * 1.05f,
                cx, cy + radius * 1.05f);
        tempPath.cubicTo(cx - radius * 0.28f, cy + radius * 1.05f, cx - radius * 0.65f, cy + radius * 0.92f,
                cx - radius * 0.86f, cy + radius * 0.45f);
        tempPath.cubicTo(cx - radius * 1.04f, cy - radius * 0.1f, cx - radius * 0.92f, cy - radius,
                cx, cy - radius);
        tempPath.close();

        shaderMatrix.reset();
        shaderMatrix.setScale(radius, radius);
        shaderMatrix.postTranslate(cx, cy);
        headVolumeShader.setLocalMatrix(shaderMatrix);

        c.drawPath(tempPath, headFill);
        c.drawPath(tempPath, bodyOutlineStroke);
    }

    /** Organic athletic front torso (traps, clavicles, pecs & V-taper waist) using cubic Béziers. */
    void drawFrontTorso(Canvas c, float cx, float shY, float hipY, float shoulderHalfW) {
        float waistHalfW = shoulderHalfW * 0.62f;
        float midY = lerp(shY, hipY, 0.48f);

        tempPath.reset();
        // Neck & upper trapezius collar
        tempPath.moveTo(cx - 4.5f, shY - 9f);
        tempPath.cubicTo(cx - 6f, shY - 4f, cx - shoulderHalfW * 0.55f, shY - 2f,
                cx - shoulderHalfW, shY + 1f);
        tempPath.cubicTo(cx - shoulderHalfW * 1.08f, shY + 6f, cx - waistHalfW * 1.15f, midY,
                cx - waistHalfW, hipY);
        tempPath.cubicTo(cx - waistHalfW * 0.5f, hipY + 4f, cx + waistHalfW * 0.5f, hipY + 4f,
                cx + waistHalfW, hipY);
        tempPath.cubicTo(cx + waistHalfW * 1.15f, midY, cx + shoulderHalfW * 1.08f, shY + 6f,
                cx + shoulderHalfW, shY + 1f);
        tempPath.cubicTo(cx + shoulderHalfW * 0.55f, shY - 2f, cx + 6f, shY - 4f,
                cx + 4.5f, shY - 9f);
        tempPath.close();

        shaderMatrix.reset();
        shaderMatrix.setScale(shoulderHalfW, 1f);
        shaderMatrix.postTranslate(cx, 0f);
        primaryBodyShader.setLocalMatrix(shaderMatrix);

        c.drawPath(tempPath, bodyFillPaint);
        c.drawPath(tempPath, bodyOutlineStroke);

        // Subtle anatomical linea alba & pec curves
        tempPath.reset();
        tempPath.moveTo(cx, shY + 4f);
        tempPath.lineTo(cx, hipY - 4f);
        tempPath.moveTo(cx - shoulderHalfW * 0.72f, shY + 11f);
        tempPath.quadTo(cx - shoulderHalfW * 0.35f, shY + 15f, cx - 1.5f, shY + 11f);
        tempPath.moveTo(cx + shoulderHalfW * 0.72f, shY + 11f);
        tempPath.quadTo(cx + shoulderHalfW * 0.35f, shY + 15f, cx + 1.5f, shY + 11f);
        c.drawPath(tempPath, anatomyDetailStroke);
    }

    void drawLimb(Canvas c, float x1, float y1, float x2, float y2) {
        drawOrganicSegment(c, x1, y1, x2, y2, false);
    }

    void drawSecondaryLimb(Canvas c, float x1, float y1, float x2, float y2) {
        drawOrganicSegment(c, x1, y1, x2, y2, true);
    }

    void drawPolyline(Canvas c, float... coords) {
        if (coords.length < 4) {
            return;
        }
        for (int i = 0; i + 3 < coords.length; i += 2) {
            drawOrganicSegment(c, coords[i], coords[i + 1], coords[i + 2], coords[i + 3], false);
        }
    }

    private void drawOrganicSegment(Canvas c, float x1, float y1, float x2, float y2, boolean secondary) {
        float dx = x2 - x1;
        float dy = y2 - y1;
        float len = (float) Math.hypot(dx, dy);
        if (len < 1.2f) {
            return;
        }

        // Proportion muscle fullness naturally by anatomical segment length
        float rStart;
        float rBelly;
        float rEnd;
        float bellyBias;
        if (len >= 50f) {
            // Torso / long thigh contour
            rStart = 6.2f;
            rBelly = 7.8f;
            rEnd = 4.9f;
            bellyBias = 0.36f;
        } else if (len >= 34f) {
            // Upper arm / thigh / calf
            rStart = 4.3f;
            rBelly = 5.6f;
            rEnd = 3.2f;
            bellyBias = 0.38f;
        } else {
            // Forearm / lower segment
            rStart = 3.5f;
            rBelly = 4.5f;
            rEnd = 2.5f;
            bellyBias = 0.35f;
        }

        buildOrganicMuscleSegmentPath(tempPath, x1, y1, x2, y2, rStart, rBelly, rEnd, bellyBias);

        float deg = (float) Math.toDegrees(Math.atan2(dy, dx));
        shaderMatrix.reset();
        shaderMatrix.setScale(rBelly, 1f);
        shaderMatrix.postRotate(deg + 90f);
        shaderMatrix.postTranslate((x1 + x2) * 0.5f, (y1 + y2) * 0.5f);

        if (secondary) {
            secondaryBodyShader.setLocalMatrix(shaderMatrix);
            c.drawPath(tempPath, bodySecondaryFillPaint);
            c.drawPath(tempPath, bodySecondaryOutlineStroke);
        } else {
            primaryBodyShader.setLocalMatrix(shaderMatrix);
            c.drawPath(tempPath, bodyFillPaint);
            c.drawPath(tempPath, bodyOutlineStroke);
        }
    }

    private static void buildOrganicMuscleSegmentPath(
            Path out, float x1, float y1, float x2, float y2,
            float rStart, float rBelly, float rEnd, float bellyBias) {
        float dx = x2 - x1;
        float dy = y2 - y1;
        float len = (float) Math.hypot(dx, dy);
        float ux = dx / len;
        float uy = dy / len;
        float nx = -uy;
        float ny = ux;

        float bx = lerp(x1, x2, bellyBias);
        float by = lerp(y1, y2, bellyBias);
        float c1t = bellyBias * 0.45f;
        float c2t = lerp(bellyBias, 1f, 0.52f);

        out.reset();
        // Start cap (proximal joint)
        out.moveTo(x1 + nx * rStart, y1 + ny * rStart);
        // Side A: swell to muscle belly then taper to distal tendon
        out.cubicTo(
                lerp(x1, x2, c1t) + nx * rBelly * 1.02f, lerp(y1, y2, c1t) + ny * rBelly * 1.02f,
                bx + nx * rBelly, by + ny * rBelly,
                lerp(x1, x2, c2t) + nx * lerp(rBelly, rEnd, 0.45f),
                lerp(y1, y2, c2t) + ny * lerp(rBelly, rEnd, 0.45f)
        );
        out.quadTo(
                x2 + nx * rEnd * 0.9f, y2 + ny * rEnd * 0.9f,
                x2 + ux * rEnd, y2 + uy * rEnd
        );
        // Distal cap -> Side B
        out.quadTo(
                x2 - nx * rEnd * 0.9f, y2 - ny * rEnd * 0.9f,
                lerp(x1, x2, c2t) - nx * lerp(rBelly, rEnd, 0.45f),
                lerp(y1, y2, c2t) - ny * lerp(rBelly, rEnd, 0.45f)
        );
        out.cubicTo(
                bx - nx * rBelly * 0.94f, by - ny * rBelly * 0.94f,
                lerp(x1, x2, c1t) - nx * rBelly * 0.96f, lerp(y1, y2, c1t) - ny * rBelly * 0.96f,
                x1 - nx * rStart, y1 - ny * rStart
        );
        out.quadTo(x1 - ux * rStart, y1 - uy * rStart, x1 + nx * rStart, y1 + ny * rStart);
        out.close();
    }

    void drawJoint(Canvas c, float cx, float cy) {
        float r = 3.2f;
        shaderMatrix.reset();
        shaderMatrix.setScale(r, r);
        shaderMatrix.postTranslate(cx, cy);
        jointSphereShader.setLocalMatrix(shaderMatrix);
        c.drawCircle(cx, cy, r, jointSpherePaint);
        c.drawCircle(cx, cy, r, bodyOutlineStroke);
    }

    void drawFocalJoint(Canvas c, float cx, float cy, float p) {
        float haloR = 8.5f + 2.6f * p;
        focalOuter.setAlpha(Math.round(48 + 56 * p));
        c.drawCircle(cx, cy, haloR, focalOuter);
        c.drawCircle(cx, cy, 5.2f, focalRing);
        c.drawCircle(cx, cy, 2.4f, focalCenter);
    }

    void drawMuscleZone(Canvas c, float cx, float cy, float rx, float ry, float angleDeg,
                        float p, boolean isConcentric) {
        float intensity = clamp01(p * (isConcentric ? 1.0f : 0.78f));
        float pulseScale = 0.92f + 0.28f * intensity;
        float hRx = rx * 1.48f * pulseScale;
        float hRy = ry * 1.48f * pulseScale;
        float cRx = rx * pulseScale;
        float cRy = ry * pulseScale;

        c.save();
        if (angleDeg != 0f) {
            c.rotate(angleDeg, cx, cy);
        }

        // Soft anatomical red/coral outer halo
        muscleHalo.setAlpha(Math.round(28 + 68 * intensity));
        buildFusiformMusclePath(musclePath, cx, cy, hRx, hRy);
        c.drawPath(musclePath, muscleHalo);

        // Volumetric coral muscle belly with radial gradient
        shaderMatrix.reset();
        shaderMatrix.setScale(cRx, cRy);
        shaderMatrix.postTranslate(cx, cy);
        muscleCoralShader.setLocalMatrix(shaderMatrix);
        muscleCore.setAlpha(Math.round(135 + 115 * intensity));
        buildFusiformMusclePath(musclePath, cx, cy, cRx, cRy);
        c.drawPath(musclePath, muscleCore);

        // Subtle anatomical muscle fiber striations along the belly
        muscleFiberStroke.setAlpha(Math.round(55 + 75 * intensity));
        musclePath.reset();
        musclePath.moveTo(cx - cRx * 0.65f, cy - cRy * 0.28f);
        musclePath.quadTo(cx, cy - cRy * 0.48f, cx + cRx * 0.65f, cy - cRy * 0.28f);
        musclePath.moveTo(cx - cRx * 0.72f, cy);
        musclePath.lineTo(cx + cRx * 0.72f, cy);
        musclePath.moveTo(cx - cRx * 0.65f, cy + cRy * 0.28f);
        musclePath.quadTo(cx, cy + cRy * 0.48f, cx + cRx * 0.65f, cy + cRy * 0.28f);
        c.drawPath(musclePath, muscleFiberStroke);

        c.restore();
    }

    private static void buildFusiformMusclePath(Path out, float cx, float cy, float rx, float ry) {
        out.reset();
        out.moveTo(cx - rx, cy);
        out.cubicTo(cx - rx * 0.6f, cy - ry * 1.15f, cx + rx * 0.6f, cy - ry * 1.15f, cx + rx, cy);
        out.cubicTo(cx + rx * 0.6f, cy + ry * 1.15f, cx - rx * 0.6f, cy + ry * 1.15f, cx - rx, cy);
        out.close();
    }

    void drawMotionLine(Canvas c, float x1, float y1, float x2, float y2, float p, boolean isConcentric) {
        if (motionCueDrawnThisFrame) {
            return;
        }
        float rawDx = x2 - x1;
        float rawDy = y2 - y1;
        float rawLen = (float) Math.hypot(rawDx, rawDy);
        if (rawLen < 0.5f) {
            return;
        }
        motionCueDrawnThisFrame = true;
        float ux = rawDx / rawLen;
        float uy = rawDy / rawLen;

        float sx1;
        float sy1;
        float sx2;
        float sy2;
        if (Math.abs(ux) >= Math.abs(uy)) {
            // Horizontal-dominant path -> clear top lane above the figure
            float cx = STAGE_WIDTH * 0.5f;
            float cy = -MOTION_LANE_TOP * 0.52f;
            float halfLen = 32f;
            float dirX = ux >= 0f ? 1f : -1f;
            sx1 = cx - dirX * halfLen;
            sx2 = cx + dirX * halfLen;
            sy1 = cy;
            sy2 = cy;
        } else {
            // Vertical or diagonal path -> clear right lateral lane beside the figure
            float cx = STAGE_WIDTH + MOTION_LANE_RIGHT * 0.52f;
            float cy = STAGE_HEIGHT * 0.54f;
            float halfLen = 30f;
            float clampedUx = Math.max(-0.34f, Math.min(0.34f, ux));
            float norm = (float) Math.hypot(clampedUx, uy);
            float dxUnit = norm > 0.001f ? clampedUx / norm : 0f;
            float dyUnit = norm > 0.001f ? uy / norm : (uy >= 0f ? 1f : -1f);
            sx1 = cx - dxUnit * halfLen;
            sy1 = cy - dyUnit * halfLen;
            sx2 = cx + dxUnit * halfLen;
            sy2 = cy + dyUnit * halfLen;
        }

        c.drawLine(sx1, sy1, sx2, sy2, guideDash);
        float angle = (float) Math.atan2(sy2 - sy1, sx2 - sx1);
        float dirAngle = isConcentric ? angle : angle + (float) Math.PI;
        float headT = clamp01(isConcentric ? (0.25f + 0.65f * p) : (0.10f + 0.65f * p));
        drawArrowhead(c, lerp(sx1, sx2, headT), lerp(sy1, sy2, headT), dirAngle, 7.2f);
        drawArrowhead(c, isConcentric ? sx2 : sx1, isConcentric ? sy2 : sy1, dirAngle, 5.4f);
    }

    void drawMotionArc(Canvas c, float cx, float cy, float r, float startDeg, float endDeg,
                       float p, boolean isConcentric) {
        if (motionCueDrawnThisFrame) {
            return;
        }
        motionCueDrawnThisFrame = true;

        // Place arc guide in the clear right lateral lane so it never overlaps body or apparatus
        float clearCx = STAGE_WIDTH + MOTION_LANE_RIGHT * 0.50f;
        float clearCy = STAGE_HEIGHT * 0.54f;
        float clearR = 13.5f;

        tempRect.set(clearCx - clearR, clearCy - clearR, clearCx + clearR, clearCy + clearR);
        c.drawArc(tempRect, startDeg, endDeg - startDeg, false, guideDash);

        float sweep = endDeg - startDeg;
        float sign = sweep >= 0f ? 1f : -1f;
        float t = clamp01(isConcentric ? (0.25f + 0.65f * p) : (0.10f + 0.65f * p));
        float deg = lerp(startDeg, endDeg, t);
        double rad = Math.toRadians(deg);
        float ax = clearCx + (float) Math.cos(rad) * clearR;
        float ay = clearCy + (float) Math.sin(rad) * clearR;
        float tangent = (float) (rad + (isConcentric ? sign : -sign) * Math.PI * 0.5);
        drawArrowhead(c, ax, ay, tangent, 6.8f);

        float tipDeg = isConcentric ? endDeg : startDeg;
        double tipRad = Math.toRadians(tipDeg);
        float tx = clearCx + (float) Math.cos(tipRad) * clearR;
        float ty = clearCy + (float) Math.sin(tipRad) * clearR;
        float tipTangent = (float) (tipRad + (isConcentric ? sign : -sign) * Math.PI * 0.5);
        drawArrowhead(c, tx, ty, tipTangent, 5.2f);
    }

    void drawArrowhead(Canvas c, float tipX, float tipY, float angleRad, float size) {
        float wing = size * 0.56f;
        float cos = (float) Math.cos(angleRad);
        float sin = (float) Math.sin(angleRad);
        float bx = tipX - cos * size;
        float by = tipY - sin * size;
        tempPath.reset();
        tempPath.moveTo(tipX, tipY);
        tempPath.lineTo(bx - sin * wing, by + cos * wing);
        tempPath.lineTo(bx + sin * wing, by - cos * wing);
        tempPath.close();
        c.drawPath(tempPath, arrowFill);
    }

    void drawPlate(Canvas c, float cx, float cy, float radius) {
        c.drawCircle(cx, cy, radius, weightFill);
        c.drawCircle(cx, cy, radius * 0.36f, hubFill);
    }

    static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }
}
