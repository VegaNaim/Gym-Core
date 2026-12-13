package com.gymcore.app.ui.view;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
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

    // Preallocated paints & reusable geometry (zero allocations in onDraw)
    final Paint bodyStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint bodySecondaryStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint headFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint jointFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint equipmentStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint equipmentThinStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint equipmentFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint cableStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint floorStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint barStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint weightStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint weightFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint hubFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint guideDash = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint arrowFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint muscleHalo = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint muscleCore = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint focalOuter = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint focalRing = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint focalCenter = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint legendBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint legendBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint legendTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint legendDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint legendArrowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final DashPathEffect[] dashFrames = new DashPathEffect[DASH_FRAME_COUNT];
    final Path tempPath = new Path();
    final RectF tempRect = new RectF();
    final float[] ikOut = new float[2];

    private String legendActiveMuscle = "Músculo activo";
    private String legendMotionPath = "Dirección del movimiento";
    private float density = 1f;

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

        // Adaptive palette:
        // Light: #3F3F46 apparatus, #09090B silhouette, #10B981 muscle, #2563EB arrows
        // Dark : #52525B apparatus, #FAFAFA silhouette, #34D399 muscle, #38BDF8 arrows
        int silhouetteColor = night ? 0xFFFAFAFA : 0xFF09090B;
        int apparatusColor = night ? 0xFF52525B : 0xFF3F3F46;
        int muscleGreen = night ? 0xFF34D399 : 0xFF10B981;
        int motionBlue = night ? 0xFF38BDF8 : 0xFF2563EB;

        bodyStroke.setStyle(Paint.Style.STROKE);
        bodyStroke.setColor(silhouetteColor);
        bodyStroke.setStrokeWidth(5.8f);
        bodyStroke.setStrokeCap(Paint.Cap.ROUND);
        bodyStroke.setStrokeJoin(Paint.Join.ROUND);

        bodySecondaryStroke.setStyle(Paint.Style.STROKE);
        bodySecondaryStroke.setColor(ColorUtils.setAlphaComponent(silhouetteColor, night ? 128 : 138));
        bodySecondaryStroke.setStrokeWidth(4.8f);
        bodySecondaryStroke.setStrokeCap(Paint.Cap.ROUND);
        bodySecondaryStroke.setStrokeJoin(Paint.Join.ROUND);

        headFill.setStyle(Paint.Style.FILL);
        headFill.setColor(ColorUtils.setAlphaComponent(silhouetteColor, night ? 26 : 20));

        jointFill.setStyle(Paint.Style.FILL);
        jointFill.setColor(silhouetteColor);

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
        barStroke.setStrokeWidth(3.8f);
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

        muscleHalo.setStyle(Paint.Style.FILL);
        muscleHalo.setColor(muscleGreen);

        muscleCore.setStyle(Paint.Style.FILL);
        muscleCore.setColor(muscleGreen);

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
        legendDotPaint.setColor(muscleGreen);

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
        float scale = Math.min(w / STAGE_WIDTH, stageAvailH / STAGE_HEIGHT);
        float dx = (w - STAGE_WIDTH * scale) * 0.5f;
        float dy = (stageAvailH - STAGE_HEIGHT * scale) * 0.5f;

        int frameIdx = Math.abs((int) (rawCycle * DASH_FRAME_COUNT * 2f)) % DASH_FRAME_COUNT;
        if (concentric) {
            frameIdx = (DASH_FRAME_COUNT - frameIdx) % DASH_FRAME_COUNT;
        }
        guideDash.setPathEffect(dashFrames[frameIdx]);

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
            // Side profile view: outer bumper plate, metallic sleeve & collar ring
            c.drawCircle(x1, y1, plateRadius, weightFill);
            c.drawCircle(x1, y1, plateRadius * 0.72f, equipmentThinStroke);
            c.drawCircle(x1, y1, plateRadius * 0.34f, hubFill);
            c.drawCircle(x1, y1, 2.2f, jointFill);
        } else {
            // Front view full Olympic bar with twin stacked plates on each sleeve
            c.drawLine(x1, y1, x2, y2, barStroke);
            drawBarbellSleevePlates(c, x1 + 8f, y1, plateRadius);
            drawBarbellSleevePlates(c, x2 - 8f, y2, plateRadius);
        }
    }

    private void drawBarbellSleevePlates(Canvas c, float cx, float cy, float h) {
        tempRect.set(cx - 4.5f, cy - h, cx + 1.5f, cy + h);
        c.drawRoundRect(tempRect, 2f, 2f, weightFill);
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
        c.drawLine(cx - 8f, cy, cx + 8f, cy, barStroke);
        tempRect.set(cx - 12f, cy - 6.5f, cx - 6.5f, cy + 6.5f);
        c.drawRoundRect(tempRect, 2.2f, 2.2f, weightFill);
        tempRect.set(cx + 6.5f, cy - 6.5f, cx + 12f, cy + 6.5f);
        c.drawRoundRect(tempRect, 2.2f, 2.2f, weightFill);
        c.restore();
    }

    void drawPad(Canvas c, float left, float top, float right, float bottom, float radius) {
        tempRect.set(left, top, right, bottom);
        c.drawRoundRect(tempRect, radius, radius, equipmentFill);
        c.drawRoundRect(tempRect, radius, radius, equipmentStroke);
    }

    void drawPulleyWheel(Canvas c, float cx, float cy, float r) {
        c.drawCircle(cx, cy, r, equipmentFill);
        c.drawCircle(cx, cy, r, equipmentStroke);
        c.drawCircle(cx, cy, r * 0.30f, jointFill);
    }

    // ================= ANATOMICAL SILHOUETTE & BIOMECHANICAL MARKERS =================

    void drawHead(Canvas c, float cx, float cy, float radius) {
        c.drawCircle(cx, cy, radius, headFill);
        c.drawCircle(cx, cy, radius, bodyStroke);
    }

    void drawLimb(Canvas c, float x1, float y1, float x2, float y2) {
        c.drawLine(x1, y1, x2, y2, bodyStroke);
    }

    void drawSecondaryLimb(Canvas c, float x1, float y1, float x2, float y2) {
        c.drawLine(x1, y1, x2, y2, bodySecondaryStroke);
    }

    void drawPolyline(Canvas c, float... coords) {
        if (coords.length < 4) {
            return;
        }
        tempPath.reset();
        tempPath.moveTo(coords[0], coords[1]);
        for (int i = 2; i + 1 < coords.length; i += 2) {
            tempPath.lineTo(coords[i], coords[i + 1]);
        }
        c.drawPath(tempPath, bodyStroke);
    }

    void drawJoint(Canvas c, float cx, float cy) {
        c.drawCircle(cx, cy, 3.4f, jointFill);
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
        float pulseScale = 0.90f + 0.30f * intensity;

        c.save();
        if (angleDeg != 0f) {
            c.rotate(angleDeg, cx, cy);
        }
        muscleHalo.setAlpha(Math.round(30 + 70 * intensity));
        tempRect.set(cx - rx * 1.45f * pulseScale, cy - ry * 1.45f * pulseScale,
                cx + rx * 1.45f * pulseScale, cy + ry * 1.45f * pulseScale);
        c.drawOval(tempRect, muscleHalo);

        muscleCore.setAlpha(Math.round(82 + 128 * intensity));
        tempRect.set(cx - rx * pulseScale, cy - ry * pulseScale,
                cx + rx * pulseScale, cy + ry * pulseScale);
        c.drawOval(tempRect, muscleCore);
        c.restore();
    }

    void drawMotionLine(Canvas c, float x1, float y1, float x2, float y2, float p, boolean isConcentric) {
        c.drawLine(x1, y1, x2, y2, guideDash);
        float angle = (float) Math.atan2(y2 - y1, x2 - x1);
        float dirAngle = isConcentric ? angle : angle + (float) Math.PI;
        float headT = clamp01(isConcentric ? (0.25f + 0.65f * p) : (0.10f + 0.65f * p));
        drawArrowhead(c, lerp(x1, x2, headT), lerp(y1, y2, headT), dirAngle, 7.2f);
        drawArrowhead(c, isConcentric ? x2 : x1, isConcentric ? y2 : y1, dirAngle, 5.4f);
    }

    void drawMotionArc(Canvas c, float cx, float cy, float r, float startDeg, float endDeg,
                       float p, boolean isConcentric) {
        tempRect.set(cx - r, cy - r, cx + r, cy + r);
        c.drawArc(tempRect, startDeg, endDeg - startDeg, false, guideDash);

        float sweep = endDeg - startDeg;
        float sign = sweep >= 0f ? 1f : -1f;
        float t = clamp01(isConcentric ? (0.25f + 0.65f * p) : (0.10f + 0.65f * p));
        float deg = lerp(startDeg, endDeg, t);
        double rad = Math.toRadians(deg);
        float ax = cx + (float) Math.cos(rad) * r;
        float ay = cy + (float) Math.sin(rad) * r;
        float tangent = (float) (rad + (isConcentric ? sign : -sign) * Math.PI * 0.5);
        drawArrowhead(c, ax, ay, tangent, 6.8f);

        float tipDeg = isConcentric ? endDeg : startDeg;
        double tipRad = Math.toRadians(tipDeg);
        float tx = cx + (float) Math.cos(tipRad) * r;
        float ty = cy + (float) Math.sin(tipRad) * r;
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
