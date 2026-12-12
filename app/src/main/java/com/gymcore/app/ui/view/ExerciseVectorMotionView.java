package com.gymcore.app.ui.view;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.gymcore.app.R;

public class ExerciseVectorMotionView extends View {

    public enum MovementType {
        PRESS_HORIZONTAL,
        PRESS_VERTICAL,
        PULL_VERTICAL,
        ROW_PULL,
        CURL_ARM,
        SQUAT,
        HINGE_DEADLIFT,
        CORE_PLANK,
        GENERIC_DUMBBELL;

        public static MovementType fromAnimationAsset(@Nullable String asset) {
            if (asset == null) {
                return GENERIC_DUMBBELL;
            }
            if (asset.contains("press_horizontal")) return PRESS_HORIZONTAL;
            if (asset.contains("press_vertical")) return PRESS_VERTICAL;
            if (asset.contains("pull_vertical")) return PULL_VERTICAL;
            if (asset.contains("row_pull")) return ROW_PULL;
            if (asset.contains("curl_arm")) return CURL_ARM;
            if (asset.contains("squat")) return SQUAT;
            if (asset.contains("hinge_deadlift")) return HINGE_DEADLIFT;
            if (asset.contains("core_plank")) return CORE_PLANK;
            return GENERIC_DUMBBELL;
        }
    }

    private MovementType movementType = MovementType.GENERIC_DUMBBELL;
    private float phase = 0f; // 0..1 smooth sinusoidal concentric/eccentric cycle
    private ValueAnimator animator;

    private final Paint primaryStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint jointFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint floorStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint accentStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint accentFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint guideDash = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint muscleHalo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint muscleCore = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hubFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path tempPath = new Path();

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

        int textPrimary = ContextCompat.getColor(context, R.color.text_primary);
        int textMuted = ContextCompat.getColor(context, R.color.text_muted);
        int accentBlue = ContextCompat.getColor(context, R.color.accent_workout);
        int accentGreen = ContextCompat.getColor(context, R.color.accent_nutrition);
        int surfaceColor = ContextCompat.getColor(context, R.color.surface_elevated);

        primaryStroke.setStyle(Paint.Style.STROKE);
        primaryStroke.setColor(textPrimary);
        primaryStroke.setStrokeWidth(6.5f);
        primaryStroke.setStrokeCap(Paint.Cap.ROUND);
        primaryStroke.setStrokeJoin(Paint.Join.ROUND);

        jointFill.setStyle(Paint.Style.FILL);
        jointFill.setColor(textPrimary);

        floorStroke.setStyle(Paint.Style.STROKE);
        floorStroke.setColor(ColorUtils.setAlphaComponent(textMuted, 130));
        floorStroke.setStrokeWidth(4.5f);
        floorStroke.setStrokeCap(Paint.Cap.ROUND);

        accentStroke.setStyle(Paint.Style.STROKE);
        accentStroke.setColor(accentBlue);
        accentStroke.setStrokeWidth(6.0f);
        accentStroke.setStrokeCap(Paint.Cap.ROUND);
        accentStroke.setStrokeJoin(Paint.Join.ROUND);

        accentFill.setStyle(Paint.Style.FILL);
        accentFill.setColor(accentBlue);

        guideDash.setStyle(Paint.Style.STROKE);
        guideDash.setColor(ColorUtils.setAlphaComponent(accentBlue, 145));
        guideDash.setStrokeWidth(2.8f);
        guideDash.setStrokeCap(Paint.Cap.ROUND);
        guideDash.setPathEffect(new DashPathEffect(new float[]{6f, 6f}, 0f));

        muscleHalo.setStyle(Paint.Style.FILL);
        muscleHalo.setColor(accentGreen);

        muscleCore.setStyle(Paint.Style.FILL);
        muscleCore.setColor(accentGreen);

        hubFill.setStyle(Paint.Style.FILL);
        hubFill.setColor(surfaceColor);
    }

    public void setMovementType(@Nullable MovementType type) {
        this.movementType = type == null ? MovementType.GENERIC_DUMBBELL : type;
        invalidate();
    }

    public void startAnimation() {
        if (animator != null && animator.isRunning()) {
            return;
        }
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(2200L);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(anim -> {
            float raw = (float) anim.getAnimatedValue();
            phase = (float) (0.5 - 0.5 * Math.cos(raw * Math.PI * 2.0));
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

        float size = Math.min(w, h);
        float scale = size / 200f;
        float dx = (w - size) * 0.5f;
        float dy = (h - size) * 0.5f;

        canvas.save();
        canvas.translate(dx, dy);
        canvas.scale(scale, scale);

        switch (movementType) {
            case PRESS_HORIZONTAL:
                drawPressHorizontal(canvas, phase);
                break;
            case PRESS_VERTICAL:
                drawPressVertical(canvas, phase);
                break;
            case PULL_VERTICAL:
                drawPullVertical(canvas, phase);
                break;
            case ROW_PULL:
                drawRowPull(canvas, phase);
                break;
            case CURL_ARM:
                drawCurlArm(canvas, phase);
                break;
            case SQUAT:
                drawSquat(canvas, phase);
                break;
            case HINGE_DEADLIFT:
                drawHingeDeadlift(canvas, phase);
                break;
            case CORE_PLANK:
                drawCorePlank(canvas, phase);
                break;
            case GENERIC_DUMBBELL:
            default:
                drawGenericDumbbell(canvas, phase);
                break;
        }

        canvas.restore();
    }

    private void drawPressHorizontal(Canvas c, float p) {
        c.drawLine(22, 174, 178, 174, floorStroke);
        c.drawRoundRect(42, 134, 148, 144, 5, 5, floorStroke);
        c.drawLine(56, 144, 56, 174, floorStroke);
        c.drawLine(136, 144, 136, 174, floorStroke);

        c.drawLine(86, 46, 86, 110, guideDash);
        drawMusclePulse(c, 84, 124, 16, p);

        c.drawCircle(52, 120, 10, primaryStroke);
        drawPolyline(c, 64, 126, 122, 126, 148, 148, 154, 174);

        float barY = lerp(52, 106, p);
        float elbowX = lerp(82, 68, p);
        float elbowY = lerp(90, 134, p);
        drawPolyline(c, 78, 126, elbowX, elbowY, 86, barY);
        drawJoint(c, elbowX, elbowY);
        drawPlate(c, 86, barY, 15);
    }

    private void drawPressVertical(Canvas c, float p) {
        c.drawLine(34, 178, 166, 178, floorStroke);
        c.drawLine(68, 30, 68, 80, guideDash);
        c.drawLine(132, 30, 132, 80, guideDash);

        drawMusclePulse(c, 86, 86, 13, p);
        drawMusclePulse(c, 114, 86, 13, p);

        c.drawCircle(100, 64, 10, primaryStroke);
        c.drawLine(100, 76, 100, 128, primaryStroke);
        c.drawLine(100, 128, 84, 176, primaryStroke);
        c.drawLine(100, 128, 116, 176, primaryStroke);

        float barY = lerp(78, 32, p);
        float leftElbowX = lerp(70, 76, p);
        float leftElbowY = lerp(96, 58, p);
        float rightElbowX = lerp(130, 124, p);
        float rightElbowY = lerp(96, 58, p);

        drawPolyline(c, 100, 86, leftElbowX, leftElbowY, 68, barY);
        drawPolyline(c, 100, 86, rightElbowX, rightElbowY, 132, barY);
        drawJoint(c, leftElbowX, leftElbowY);
        drawJoint(c, rightElbowX, rightElbowY);

        c.drawLine(46, barY, 154, barY, accentStroke);
        drawPlate(c, 48, barY, 10);
        drawPlate(c, 152, barY, 10);
    }

    private void drawPullVertical(Canvas c, float p) {
        c.drawLine(32, 32, 168, 32, accentStroke);
        c.drawLine(42, 20, 42, 32, accentStroke);
        c.drawLine(158, 20, 158, 32, accentStroke);
        c.drawLine(100, 144, 100, 176, guideDash);

        float lift = lerp(0, -38, p);
        drawMusclePulse(c, 100, 110 + lift, 18, p);

        c.drawCircle(100, 84 + lift, 10, primaryStroke);
        c.drawLine(100, 96 + lift, 100, 146 + lift, primaryStroke);
        c.drawLine(100, 146 + lift, 90, 178 + lift, primaryStroke);
        c.drawLine(100, 146 + lift, 110, 178 + lift, primaryStroke);

        float leftElbowX = lerp(76, 62, p);
        float leftElbowY = lerp(68, 72, p);
        float rightElbowX = lerp(124, 138, p);
        float rightElbowY = lerp(68, 72, p);

        drawPolyline(c, 64, 32, leftElbowX, leftElbowY, 100, 102 + lift);
        drawPolyline(c, 136, 32, rightElbowX, rightElbowY, 100, 102 + lift);
        drawJoint(c, leftElbowX, leftElbowY);
        drawJoint(c, rightElbowX, rightElbowY);
    }

    private void drawRowPull(Canvas c, float p) {
        c.drawLine(24, 176, 176, 176, floorStroke);
        c.drawLine(126, 152, 102, 114, guideDash);

        drawMusclePulse(c, 98, 100, 17, p);

        c.drawCircle(138, 72, 10, primaryStroke);
        drawPolyline(c, 126, 84, 74, 114, 90, 146, 82, 174);
        drawPolyline(c, 74, 114, 64, 148, 60, 174);

        float elbowX = lerp(120, 86, p);
        float elbowY = lerp(122, 94, p);
        float handX = lerp(126, 102, p);
        float handY = lerp(152, 114, p);
        drawPolyline(c, 114, 90, elbowX, elbowY, handX, handY);
        drawJoint(c, elbowX, elbowY);
        drawPlate(c, handX, handY, 14);
    }

    private void drawCurlArm(Canvas c, float p) {
        c.drawLine(36, 178, 164, 178, floorStroke);

        double angle = lerp((float) (Math.PI * 0.42), (float) (-Math.PI * 0.34), p);
        float elbowX = 94f;
        float elbowY = 112f;
        float forearmLen = 40f;
        float handX = elbowX + (float) (Math.cos(angle) * forearmLen);
        float handY = elbowY + (float) (Math.sin(angle) * forearmLen);

        drawMusclePulse(c, 96, 94, 15, p);

        c.drawCircle(84, 52, 10, primaryStroke);
        drawPolyline(c, 84, 64, 84, 126, 80, 176);
        c.drawLine(84, 126, 96, 176, primaryStroke);

        drawPolyline(c, 84, 76, elbowX, elbowY, handX, handY);
        drawJoint(c, elbowX, elbowY);
        drawPlate(c, handX, handY, 12);
    }

    private void drawSquat(Canvas c, float p) {
        c.drawLine(26, 176, 174, 176, floorStroke);
        c.drawLine(98, 58, 98, 110, guideDash);

        float shoulderX = lerp(98, 104, p);
        float shoulderY = lerp(64, 104, p);
        float hipX = lerp(96, 70, p);
        float hipY = lerp(112, 134, p);
        float kneeX = lerp(100, 120, p);
        float kneeY = lerp(144, 136, p);
        float headX = lerp(102, 112, p);
        float headY = lerp(46, 86, p);

        drawMusclePulse(c, (hipX + kneeX) * 0.5f, (hipY + kneeY) * 0.5f, 17, p);

        c.drawCircle(headX, headY, 10, primaryStroke);
        drawPolyline(c, shoulderX, shoulderY, hipX, hipY, kneeX, kneeY, 98, 174);
        drawJoint(c, hipX, hipY);
        drawJoint(c, kneeX, kneeY);
        drawPlate(c, shoulderX, shoulderY, 14);
    }

    private void drawHingeDeadlift(Canvas c, float p) {
        c.drawLine(24, 176, 176, 176, floorStroke);
        c.drawLine(116, 158, 106, 114, guideDash);

        float shoulderX = lerp(120, 94, p);
        float shoulderY = lerp(100, 64, p);
        float hipX = lerp(70, 94, p);
        float hipY = lerp(116, 114, p);
        float kneeX = 96f;
        float kneeY = 146f;
        float headX = lerp(134, 96, p);
        float headY = lerp(88, 46, p);
        float barX = lerp(116, 106, p);
        float barY = lerp(158, 114, p);

        drawMusclePulse(c, hipX, hipY, 18, p);

        c.drawCircle(headX, headY, 10, primaryStroke);
        drawPolyline(c, shoulderX, shoulderY, hipX, hipY, kneeX, kneeY, 92, 174);
        c.drawLine(shoulderX, shoulderY, barX, barY, primaryStroke);
        drawJoint(c, hipX, hipY);
        drawJoint(c, kneeX, kneeY);
        drawPlate(c, barX, barY, 16);
    }

    private void drawCorePlank(Canvas c, float p) {
        c.drawLine(18, 154, 182, 154, floorStroke);
        c.drawLine(40, 100, 138, 100, guideDash);

        drawMusclePulse(c, 96, 122, 19, p);

        c.drawCircle(152, 110, 9, primaryStroke);
        drawPolyline(c, 144, 152, 132, 152, 134, 120, 88, 124, 36, 152);
        drawJoint(c, 134, 120);
        drawJoint(c, 88, 124);
    }

    private void drawGenericDumbbell(Canvas c, float p) {
        float y = lerp(108, 92, p);
        drawMusclePulse(c, 100, y, 36, p);
        c.drawLine(58, y, 142, y, primaryStroke);
        c.drawRoundRect(46, y - 24, 60, y + 24, 6, 6, accentFill);
        c.drawRoundRect(62, y - 16, 72, y + 16, 5, 5, primaryStroke);
        c.drawRoundRect(128, y - 16, 138, y + 16, 5, 5, primaryStroke);
        c.drawRoundRect(140, y - 24, 154, y + 24, 6, 6, accentFill);
    }

    private void drawPlate(Canvas c, float cx, float cy, float radius) {
        c.drawCircle(cx, cy, radius, accentFill);
        c.drawCircle(cx, cy, radius * 0.36f, hubFill);
    }

    private void drawJoint(Canvas c, float cx, float cy) {
        c.drawCircle(cx, cy, 4.2f, jointFill);
    }

    private void drawMusclePulse(Canvas c, float cx, float cy, float baseRadius, float p) {
        float outerRadius = baseRadius * (0.92f + 0.38f * p);
        muscleHalo.setAlpha(Math.round(30 + 55 * p));
        c.drawCircle(cx, cy, outerRadius, muscleHalo);

        float innerRadius = baseRadius * (0.58f + 0.18f * p);
        muscleCore.setAlpha(Math.round(55 + 75 * p));
        c.drawCircle(cx, cy, innerRadius, muscleCore);
    }

    private void drawPolyline(Canvas c, float... coords) {
        if (coords.length < 4) {
            return;
        }
        tempPath.reset();
        tempPath.moveTo(coords[0], coords[1]);
        for (int i = 2; i + 1 < coords.length; i += 2) {
            tempPath.lineTo(coords[i], coords[i + 1]);
        }
        c.drawPath(tempPath, primaryStroke);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }
}
