package com.gymcore.app.utils

import android.app.Dialog
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.gymcore.app.R
import kotlin.math.roundToInt

/**
 * Unified BottomSheet configurator for Gym Core:
 * 1. Enforces single-swipe dismissal (fitToContents=true, skipCollapsed=true, hideable=true,
 *    draggable=true, peekHeight=0, STATE_EXPANDED) with safe edge-to-edge WindowInsets.
 * 2. Wraps ComposeView sheets with a native non-clickable 36dp drag handle header above
 *    ComposeView so ViewDragHelper intercepts drag gestures on the pill from the first pixel.
 */
object GymBottomSheetHelper {

    @JvmStatic
    fun configure(dialog: Dialog?, scrollableContent: View?) {
        DialogInsetsHelper.configureBottomSheet(dialog, scrollableContent)
        val bsd = dialog as? BottomSheetDialog ?: return
        val sheet = bsd.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet) ?: return
        val behavior = BottomSheetBehavior.from(sheet)
        behavior.isFitToContents = true
        behavior.skipCollapsed = true
        behavior.isHideable = true
        behavior.isDraggable = true
        behavior.peekHeight = 0
        behavior.state = BottomSheetBehavior.STATE_EXPANDED

        // Clear text-field focus immediately on drag/slide/hide so Compose CursorHandle popups
        // never remain orphaned floating above the sheet.
        if (sheet.getTag(R.id.tag_dialog_base_bottom) == null) {
            sheet.setTag(R.id.tag_dialog_base_bottom, true)
            behavior.addBottomSheetCallback(object : BottomSheetBehavior.BottomSheetCallback() {
                override fun onStateChanged(bottomSheet: View, newState: Int) {
                    if (newState == BottomSheetBehavior.STATE_DRAGGING ||
                        newState == BottomSheetBehavior.STATE_SETTLING ||
                        newState == BottomSheetBehavior.STATE_HIDDEN
                    ) {
                        bsd.currentFocus?.clearFocus()
                        bottomSheet.clearFocus()
                    }
                }

                override fun onSlide(bottomSheet: View, slideOffset: Float) {
                    if (slideOffset < 0.98f) {
                        bsd.currentFocus?.clearFocus()
                        bottomSheet.clearFocus()
                    }
                }
            })
        }
    }

    /**
     * Wraps a ComposeView inside a solid opaque rounded container with a native 36dp
     * drag-handle header directly above it, ensuring instant 1-swipe drag dismissal.
     */
    @JvmStatic
    fun wrapComposeWithDragHandle(context: Context, composeView: View): View {
        val isDark = ThemePreferences.isDarkActive(context)
        val bgColor = if (isDark) 0xFF0C0C0E.toInt() else 0xFFFFFFFF.toInt()
        val topRadiusPx = dp(context, 20).toFloat()

        val roundedTopBg = GradientDrawable().apply {
            setColor(bgColor)
            cornerRadii = floatArrayOf(
                topRadiusPx, topRadiusPx,
                topRadiusPx, topRadiusPx,
                0f, 0f,
                0f, 0f
            )
        }

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedTopBg
            clipToOutline = true
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        // Native 36dp drag-handle strip (non-clickable / non-focusable so ViewDragHelper owns touch)
        val handleHeader = FrameLayout(context).apply {
            isClickable = false
            isFocusable = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(context, 36)
            )
        }

        val pill = View(context).apply {
            isClickable = false
            isFocusable = false
            background = ContextCompat.getDrawable(context, R.drawable.bg_drag_handle)
            layoutParams = FrameLayout.LayoutParams(dp(context, 40), dp(context, 4)).apply {
                gravity = Gravity.CENTER
            }
        }
        handleHeader.addView(pill)

        container.addView(handleHeader)
        container.addView(
            composeView,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        return container
    }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).roundToInt()
}
