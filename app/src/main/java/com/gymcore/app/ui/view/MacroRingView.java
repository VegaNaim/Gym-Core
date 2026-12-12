package com.gymcore.app.ui.view;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.interpolator.view.animation.FastOutSlowInInterpolator;

import com.gymcore.app.R;

public class MacroRingView extends View {

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint proteinPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint carbsPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fatPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint centerValuePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint centerUnitPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF arcBounds = new RectF();

    private float targetProteinFrac = 0f;
    private float targetCarbsFrac = 0f;
    private float targetFatFrac = 0f;
    private float targetCalories = 0f;

    private float currentProteinFrac = 0f;
    private float currentCarbsFrac = 0f;
    private float currentFatFrac = 0f;
    private float currentCalories = 0f;

    private ValueAnimator animator;

    public MacroRingView(Context context) {
        super(context);
        init(context);
    }

    public MacroRingView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public MacroRingView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        setLayerType(LAYER_TYPE_HARDWARE, null);

        float strokePx = dp(10f);
        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setStrokeWidth(strokePx);
        trackPaint.setColor(ContextCompat.getColor(context, R.color.border_subtle));
        trackPaint.setStrokeCap(Paint.Cap.ROUND);

        proteinPaint.setStyle(Paint.Style.STROKE);
        proteinPaint.setStrokeWidth(strokePx);
        proteinPaint.setColor(ContextCompat.getColor(context, R.color.accent_workout));
        proteinPaint.setStrokeCap(Paint.Cap.ROUND);

        carbsPaint.setStyle(Paint.Style.STROKE);
        carbsPaint.setStrokeWidth(strokePx);
        carbsPaint.setColor(ContextCompat.getColor(context, R.color.accent_nutrition));
        carbsPaint.setStrokeCap(Paint.Cap.ROUND);

        fatPaint.setStyle(Paint.Style.STROKE);
        fatPaint.setStrokeWidth(strokePx);
        fatPaint.setColor(ContextCompat.getColor(context, R.color.accent_pro));
        fatPaint.setStrokeCap(Paint.Cap.ROUND);

        centerValuePaint.setTextAlign(Paint.Align.CENTER);
        centerValuePaint.setColor(ContextCompat.getColor(context, R.color.text_primary));
        centerValuePaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));

        centerUnitPaint.setTextAlign(Paint.Align.CENTER);
        centerUnitPaint.setColor(ContextCompat.getColor(context, R.color.text_muted));
        centerUnitPaint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
    }

    public void setMacros(double proteinGrams, double carbsGrams, double fatGrams,
                          double totalCalories, boolean animate) {
        double pCal = Math.max(0.0, proteinGrams) * 4.0;
        double cCal = Math.max(0.0, carbsGrams) * 4.0;
        double fCal = Math.max(0.0, fatGrams) * 9.0;
        double sumCal = pCal + cCal + fCal;

        float nextP = sumCal > 0.0 ? (float) (pCal / sumCal) : 0f;
        float nextC = sumCal > 0.0 ? (float) (cCal / sumCal) : 0f;
        float nextF = sumCal > 0.0 ? (float) (fCal / sumCal) : 0f;
        float nextKcal = (float) Math.max(0.0, totalCalories);

        if (animator != null) {
            animator.cancel();
            animator = null;
        }

        targetProteinFrac = nextP;
        targetCarbsFrac = nextC;
        targetFatFrac = nextF;
        targetCalories = nextKcal;

        if (!animate) {
            currentProteinFrac = nextP;
            currentCarbsFrac = nextC;
            currentFatFrac = nextF;
            currentCalories = nextKcal;
            invalidate();
            return;
        }

        final float startP = currentProteinFrac;
        final float startC = currentCarbsFrac;
        final float startF = currentFatFrac;
        final float startKcal = currentCalories;

        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(480L);
        animator.setInterpolator(new FastOutSlowInInterpolator());
        animator.addUpdateListener(anim -> {
            float t = (float) anim.getAnimatedValue();
            currentProteinFrac = startP + (targetProteinFrac - startP) * t;
            currentCarbsFrac = startC + (targetCarbsFrac - startC) * t;
            currentFatFrac = startF + (targetFatFrac - startF) * t;
            currentCalories = startKcal + (targetCalories - startKcal) * t;
            invalidate();
        });
        animator.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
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
        float strokePx = Math.max(dp(7f), size * 0.115f);
        trackPaint.setStrokeWidth(strokePx);
        proteinPaint.setStrokeWidth(strokePx);
        carbsPaint.setStrokeWidth(strokePx);
        fatPaint.setStrokeWidth(strokePx);

        float pad = strokePx * 0.65f + dp(2f);
        float left = (w - size) * 0.5f + pad;
        float top = (h - size) * 0.5f + pad;
        float right = left + size - pad * 2f;
        float bottom = top + size - pad * 2f;
        arcBounds.set(left, top, right, bottom);

        // Background track circle
        canvas.drawArc(arcBounds, 0f, 360f, false, trackPaint);

        float totalFrac = currentProteinFrac + currentCarbsFrac + currentFatFrac;
        if (totalFrac > 0.001f) {
            float[] fracs = {currentProteinFrac, currentCarbsFrac, currentFatFrac};
            Paint[] paints = {proteinPaint, carbsPaint, fatPaint};

            int activeSegments = 0;
            for (float f : fracs) {
                if (f > 0.01f) {
                    activeSegments++;
                }
            }
            float gapDeg = activeSegments > 1 ? 10f : 0f;
            float startAngle = -90f;

            for (int i = 0; i < fracs.length; i++) {
                float frac = fracs[i];
                if (frac <= 0.01f) {
                    continue;
                }
                float rawSweep = 360f * (frac / totalFrac);
                float drawSweep = activeSegments > 1
                        ? Math.max(4f, rawSweep - gapDeg)
                        : rawSweep;
                canvas.drawArc(arcBounds, startAngle + (gapDeg * 0.5f), drawSweep, false, paints[i]);
                startAngle += rawSweep;
            }
        }

        // Center kcal text
        float cx = w * 0.5f;
        float cy = h * 0.5f;
        float valueTextSize = Math.max(dp(13f), size * 0.21f);
        float unitTextSize = Math.max(dp(9.5f), size * 0.115f);
        centerValuePaint.setTextSize(valueTextSize);
        centerUnitPaint.setTextSize(unitTextSize);

        String kcalText = String.valueOf(Math.max(0, Math.round(currentCalories)));
        canvas.drawText(kcalText, cx, cy + valueTextSize * 0.14f, centerValuePaint);
        canvas.drawText("kcal", cx, cy + valueTextSize * 0.14f + unitTextSize * 1.25f, centerUnitPaint);
    }

    @NonNull
    public static MacroPercentages computePercentages(
            double proteinGrams, double carbsGrams, double fatGrams) {
        double pCal = Math.max(0.0, proteinGrams) * 4.0;
        double cCal = Math.max(0.0, carbsGrams) * 4.0;
        double fCal = Math.max(0.0, fatGrams) * 9.0;
        double total = pCal + cCal + fCal;
        if (total <= 0.0) {
            return new MacroPercentages(0, 0, 0);
        }
        int pPct = Math.min(100, (int) Math.round((pCal / total) * 100.0));
        int cPct = Math.min(100 - pPct, (int) Math.round((cCal / total) * 100.0));
        int fPct = Math.max(0, 100 - pPct - cPct);
        return new MacroPercentages(pPct, cPct, fPct);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    public static final class MacroPercentages {
        public final int proteinPercent;
        public final int carbsPercent;
        public final int fatPercent;

        public MacroPercentages(int proteinPercent, int carbsPercent, int fatPercent) {
            this.proteinPercent = proteinPercent;
            this.carbsPercent = carbsPercent;
            this.fatPercent = fatPercent;
        }
    }
}
