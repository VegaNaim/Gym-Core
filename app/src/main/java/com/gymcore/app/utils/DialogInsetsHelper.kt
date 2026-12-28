package com.gymcore.app.utils

import android.app.AlertDialog
import android.app.Dialog
import android.content.Context
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.gymcore.app.R
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Centralized edge-to-edge WindowInsets helper for BottomSheets and AlertDialogs:
 * - Prevents BottomSheets from sliding under the status bar, clock, or display cutout (MIUI/HyperOS & Android 14-16).
 * - Caps BottomSheet height at 90% of usable screen height and pads scrollable content for nav bars + IME.
 * - Keeps AlertDialogs vertically centered with top/bottom safe breathing room.
 */
object DialogInsetsHelper {

    @JvmStatic
    fun configureBottomSheet(dialog: Dialog?, scrollableContent: View?) {
        val bottomSheetDialog = dialog as? BottomSheetDialog ?: return
        val window = bottomSheetDialog.window
        if (window != null) {
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.setLayout(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            @Suppress("DEPRECATION")
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            window.setDimAmount(0.72f)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val attrs = window.attributes
                attrs.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                window.attributes = attrs
            }
        }

        val sheet = bottomSheetDialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            ?: return
        // Reset any residual translation and prevent Material's container from double-applying fitsSystemWindows
        sheet.translationY = 0f
        bottomSheetDialog.findViewById<View>(com.google.android.material.R.id.container)?.let { container ->
            container.fitsSystemWindows = false
        }
        val sheetLp = sheet.layoutParams
        if (sheetLp != null && sheetLp.width != ViewGroup.LayoutParams.MATCH_PARENT) {
            sheetLp.width = ViewGroup.LayoutParams.MATCH_PARENT
            sheet.layoutParams = sheetLp
        }

        val context = sheet.context
        val windowHeight = resolveWindowHeightPx(context, window)
        val behavior = BottomSheetBehavior.from(sheet)
        behavior.isFitToContents = true
        behavior.skipCollapsed = true
        behavior.isHideable = true
        behavior.isDraggable = true
        behavior.peekHeight = 0

        val initialTopMargin = dp(context, 40)
        val initialMaxHeight = max(
            dp(context, 240),
            min((windowHeight * 0.90f).toInt(), windowHeight - initialTopMargin)
        )
        behavior.maxHeight = initialMaxHeight
        behavior.expandedOffset = initialTopMargin
        behavior.state = BottomSheetBehavior.STATE_EXPANDED

        if (scrollableContent != null && scrollableContent.getTag(R.id.tag_dialog_base_bottom) == null) {
            scrollableContent.setTag(R.id.tag_dialog_base_bottom, scrollableContent.paddingBottom)
        }

        val insetTarget = (sheet.parent as? View) ?: sheet
        if (insetTarget is ViewGroup) {
            insetTarget.clipToPadding = false
        }

        ViewCompat.setOnApplyWindowInsetsListener(insetTarget) { _, windowInsets ->
            val topInsets = windowInsets.getInsets(
                WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val bottomInsets = windowInsets.getInsets(
                WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.ime()
            )

            val safeTopClearance = max(dp(context, 24), topInsets.top + dp(context, 16))
            val maxAllowedHeight = max(
                dp(context, 240),
                min((windowHeight * 0.90f).toInt(), windowHeight - safeTopClearance)
            )

            behavior.maxHeight = maxAllowedHeight
            behavior.expandedOffset = safeTopClearance

            if (insetTarget !== sheet) {
                insetTarget.setPadding(topInsets.left, safeTopClearance, topInsets.right, 0)
            } else {
                val lp = sheet.layoutParams as? ViewGroup.MarginLayoutParams
                if (lp != null && lp.topMargin != safeTopClearance) {
                    lp.topMargin = safeTopClearance
                    sheet.layoutParams = lp
                }
            }

            if (scrollableContent != null) {
                val baseBottom = (scrollableContent.getTag(R.id.tag_dialog_base_bottom) as? Int)
                    ?: scrollableContent.paddingBottom
                scrollableContent.setPadding(
                    scrollableContent.paddingLeft,
                    scrollableContent.paddingTop,
                    scrollableContent.paddingRight,
                    baseBottom + bottomInsets.bottom
                )
            }

            windowInsets
        }

        sheet.post {
            ViewCompat.requestApplyInsets(insetTarget)
            behavior.state = BottomSheetBehavior.STATE_EXPANDED
        }
    }

    @JvmStatic
    fun configureCenteredAlertDialog(dialog: AlertDialog?) {
        val window = dialog?.window ?: return
        window.setGravity(Gravity.CENTER)
        val decor = window.decorView
        val context = dialog.context
        val minVerticalMargin = dp(context, 16)

        ViewCompat.setOnApplyWindowInsetsListener(decor) { _, windowInsets ->
            val topInsets = windowInsets.getInsets(
                WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val bottomInsets = windowInsets.getInsets(
                WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.ime()
            )

            val safeTop = topInsets.top + minVerticalMargin
            val safeBottom = bottomInsets.bottom + minVerticalMargin
            val windowHeight = resolveWindowHeightPx(context, window)
            val maxDialogHeight = max(dp(context, 220), windowHeight - safeTop - safeBottom)

            val lp = window.attributes
            lp.gravity = Gravity.CENTER
            if (lp.y != 0) lp.y = 0
            window.attributes = lp

            val contentPanel = dialog.findViewById<View>(android.R.id.content)
            if (contentPanel != null && contentPanel.height > maxDialogHeight) {
                contentPanel.layoutParams?.let { contentLp ->
                    contentLp.height = maxDialogHeight
                    contentPanel.layoutParams = contentLp
                }
            }
            windowInsets
        }
        decor.post { ViewCompat.requestApplyInsets(decor) }
    }

    private fun resolveWindowHeightPx(context: Context, window: Window?): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && window != null) {
            window.windowManager?.let { return it.currentWindowMetrics.bounds.height() }
        }
        val dm = context.resources.displayMetrics
        return if (dm != null && dm.heightPixels > 0) dm.heightPixels else 1920
    }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).roundToInt()
}
