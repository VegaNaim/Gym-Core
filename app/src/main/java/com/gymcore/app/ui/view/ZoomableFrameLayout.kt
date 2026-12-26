package com.gymcore.app.ui.view

import android.content.Context
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Pinch-to-zoom, double-tap (1x <-> 2.5x), and pan container for fullscreen exercise anatomy
 * inspection across Lottie, high-res WebP/GIF, or [ExerciseVectorMotionView].
 */
class ZoomableFrameLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private var currentScale = MIN_SCALE
    private var translateX = 0f
    private var translateY = 0f
    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var isDragging = false

    private val scaleDetector: ScaleGestureDetector
    private val gestureDetector: GestureDetector

    init {
        clipChildren = true
        clipToPadding = true

        scaleDetector = ScaleGestureDetector(
            context,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    val prevScale = currentScale
                    currentScale = max(MIN_SCALE, min(MAX_SCALE, currentScale * detector.scaleFactor))
                    if (abs(currentScale - prevScale) > 0.001f) {
                        clampTranslation()
                        applyTransformsImmediate()
                    }
                    return true
                }
            }
        )

        gestureDetector = GestureDetector(
            context,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onDoubleTap(e: MotionEvent): Boolean {
                    if (currentScale > 1.15f) {
                        animateTo(MIN_SCALE, 0f, 0f)
                    } else {
                        val targetScale = DOUBLE_TAP_SCALE
                        val cx = width * 0.5f
                        val cy = height * 0.5f
                        currentScale = targetScale
                        translateX = (cx - e.x) * (targetScale - 1f)
                        translateY = (cy - e.y) * (targetScale - 1f)
                        clampTranslation()
                        animateTo(currentScale, translateX, translateY)
                    }
                    return true
                }
            }
        )
    }

    fun resetZoom() {
        animateTo(MIN_SCALE, 0f, 0f)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = true

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        gestureDetector.onTouchEvent(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastTouchX = event.x
                lastTouchY = event.y
                isDragging = true
            }
            MotionEvent.ACTION_MOVE -> {
                if (isDragging && !scaleDetector.isInProgress && currentScale > 1.02f) {
                    translateX += event.x - lastTouchX
                    translateY += event.y - lastTouchY
                    clampTranslation()
                    applyTransformsImmediate()
                }
                lastTouchX = event.x
                lastTouchY = event.y
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isDragging = false
                if (currentScale <= 1.02f) {
                    animateTo(MIN_SCALE, 0f, 0f)
                }
            }
        }
        return true
    }

    private fun clampTranslation() {
        val maxTx = max(0f, (width * (currentScale - 1f)) * 0.5f)
        val maxTy = max(0f, (height * (currentScale - 1f)) * 0.5f)
        translateX = max(-maxTx, min(maxTx, translateX))
        translateY = max(-maxTy, min(maxTy, translateY))
    }

    private fun applyTransformsImmediate() {
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            child.scaleX = currentScale
            child.scaleY = currentScale
            child.translationX = translateX
            child.translationY = translateY
        }
    }

    private fun animateTo(targetScale: Float, targetTx: Float, targetTy: Float) {
        currentScale = targetScale
        translateX = targetTx
        translateY = targetTy
        for (i in 0 until childCount) {
            getChildAt(i).animate()
                .scaleX(targetScale)
                .scaleY(targetScale)
                .translationX(targetTx)
                .translationY(targetTy)
                .setDuration(180L)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
    }

    companion object {
        private const val MIN_SCALE = 1.0f
        private const val DOUBLE_TAP_SCALE = 2.5f
        private const val MAX_SCALE = 4.0f
    }
}
