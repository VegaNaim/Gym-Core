package com.gymcore.app.ui.view;

import android.content.Context;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Pinch-to-zoom, double-tap (1x <-> 2.5x), and pan container for fullscreen exercise anatomy
 * inspection across Lottie, high-res WebP/GIF, or {@link ExerciseVectorMotionView}.
 */
public class ZoomableFrameLayout extends FrameLayout {

    private static final float MIN_SCALE = 1.0f;
    private static final float DOUBLE_TAP_SCALE = 2.5f;
    private static final float MAX_SCALE = 4.0f;

    private float currentScale = MIN_SCALE;
    private float translateX = 0f;
    private float translateY = 0f;
    private float lastTouchX = 0f;
    private float lastTouchY = 0f;
    private boolean isDragging = false;

    private ScaleGestureDetector scaleDetector;
    private GestureDetector gestureDetector;

    public ZoomableFrameLayout(@NonNull Context context) {
        super(context);
        init(context);
    }

    public ZoomableFrameLayout(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public ZoomableFrameLayout(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(@NonNull Context context) {
        setClipChildren(true);
        setClipToPadding(true);

        scaleDetector = new ScaleGestureDetector(context,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(@NonNull ScaleGestureDetector detector) {
                        float prevScale = currentScale;
                        currentScale = Math.max(MIN_SCALE,
                                Math.min(MAX_SCALE, currentScale * detector.getScaleFactor()));
                        if (Math.abs(currentScale - prevScale) > 0.001f) {
                            clampTranslation();
                            applyTransformsImmediate();
                        }
                        return true;
                    }
                });

        gestureDetector = new GestureDetector(context,
                new GestureDetector.SimpleOnGestureListener() {
                    @Override
                    public boolean onDoubleTap(@NonNull MotionEvent e) {
                        if (currentScale > 1.15f) {
                            animateTo(MIN_SCALE, 0f, 0f);
                        } else {
                            float targetScale = DOUBLE_TAP_SCALE;
                            float cx = getWidth() * 0.5f;
                            float cy = getHeight() * 0.5f;
                            float targetTx = (cx - e.getX()) * (targetScale - 1f);
                            float targetTy = (cy - e.getY()) * (targetScale - 1f);
                            currentScale = targetScale;
                            translateX = targetTx;
                            translateY = targetTy;
                            clampTranslation();
                            animateTo(currentScale, translateX, translateY);
                        }
                        return true;
                    }
                });
    }

    public void resetZoom() {
        animateTo(MIN_SCALE, 0f, 0f);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        return true;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        scaleDetector.onTouchEvent(event);
        gestureDetector.onTouchEvent(event);

        int action = event.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                lastTouchX = event.getX();
                lastTouchY = event.getY();
                isDragging = true;
                break;
            case MotionEvent.ACTION_MOVE:
                if (isDragging && !scaleDetector.isInProgress() && currentScale > 1.02f) {
                    float dx = event.getX() - lastTouchX;
                    float dy = event.getY() - lastTouchY;
                    translateX += dx;
                    translateY += dy;
                    clampTranslation();
                    applyTransformsImmediate();
                }
                lastTouchX = event.getX();
                lastTouchY = event.getY();
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                isDragging = false;
                if (currentScale <= 1.02f) {
                    animateTo(MIN_SCALE, 0f, 0f);
                }
                break;
        }
        return true;
    }

    private void clampTranslation() {
        float maxTx = Math.max(0f, (getWidth() * (currentScale - 1f)) * 0.5f);
        float maxTy = Math.max(0f, (getHeight() * (currentScale - 1f)) * 0.5f);
        translateX = Math.max(-maxTx, Math.min(maxTx, translateX));
        translateY = Math.max(-maxTy, Math.min(maxTy, translateY));
    }

    private void applyTransformsImmediate() {
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            child.setScaleX(currentScale);
            child.setScaleY(currentScale);
            child.setTranslationX(translateX);
            child.setTranslationY(translateY);
        }
    }

    private void animateTo(float targetScale, float targetTx, float targetTy) {
        currentScale = targetScale;
        translateX = targetTx;
        translateY = targetTy;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            child.animate()
                    .scaleX(targetScale)
                    .scaleY(targetScale)
                    .translationX(targetTx)
                    .translationY(targetTy)
                    .setDuration(180L)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
        }
    }
}
