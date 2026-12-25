package com.gymcore.app.utils;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.gymcore.app.R;

/**
 * Centralized edge-to-edge WindowInsets helper for BottomSheets and AlertDialogs:
 * - Prevents BottomSheets from sliding under the status bar, clock, or display cutout (MIUI/HyperOS & Android 14-16).
 * - Caps BottomSheet height at 90% of usable screen height and pads scrollable content for nav bars + IME.
 * - Keeps AlertDialogs vertically centered with top/bottom safe breathing room.
 */
public final class DialogInsetsHelper {

    private DialogInsetsHelper() {
    }

    public static void configureBottomSheet(@Nullable Dialog dialog,
                                            @Nullable View scrollableContent) {
        if (!(dialog instanceof BottomSheetDialog)) {
            return;
        }
        BottomSheetDialog bottomSheetDialog = (BottomSheetDialog) dialog;
        Window window = bottomSheetDialog.getWindow();
        if (window != null) {
            WindowCompat.setDecorFitsSystemWindows(window, false);
            window.setDimAmount(0.72f);
        }

        View sheet = bottomSheetDialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet == null) {
            return;
        }
        ViewGroup.LayoutParams sheetLp = sheet.getLayoutParams();
        if (sheetLp != null && sheetLp.width != ViewGroup.LayoutParams.MATCH_PARENT) {
            sheetLp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            sheet.setLayoutParams(sheetLp);
        }

        final Context context = sheet.getContext();
        final int windowHeight = resolveWindowHeightPx(context, window);
        final BottomSheetBehavior<View> behavior = BottomSheetBehavior.from(sheet);
        behavior.setFitToContents(true);
        behavior.setSkipCollapsed(true);
        behavior.setHideable(true);
        behavior.setDraggable(true);
        behavior.setPeekHeight(0);

        // Initial conservative cap before the first inset pass arrives.
        int initialTopMargin = dp(context, 40);
        int initialMaxHeight = Math.max(dp(context, 240),
                Math.min((int) (windowHeight * 0.90f), windowHeight - initialTopMargin));
        behavior.setMaxHeight(initialMaxHeight);
        behavior.setExpandedOffset(initialTopMargin);
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);

        if (scrollableContent != null && scrollableContent.getTag(R.id.tag_dialog_base_bottom) == null) {
            scrollableContent.setTag(R.id.tag_dialog_base_bottom, scrollableContent.getPaddingBottom());
        }

        View insetTarget = sheet.getParent() instanceof View ? (View) sheet.getParent() : sheet;
        if (insetTarget instanceof ViewGroup) {
            ((ViewGroup) insetTarget).setClipToPadding(false);
        }

        ViewCompat.setOnApplyWindowInsetsListener(insetTarget, (v, windowInsets) -> {
            Insets topInsets = windowInsets.getInsets(
                    WindowInsetsCompat.Type.statusBars() | WindowInsetsCompat.Type.displayCutout());
            Insets bottomInsets = windowInsets.getInsets(
                    WindowInsetsCompat.Type.navigationBars() | WindowInsetsCompat.Type.ime());

            int safeTopClearance = Math.max(dp(context, 24), topInsets.top + dp(context, 16));
            int maxAllowedHeight = Math.max(dp(context, 240),
                    Math.min((int) (windowHeight * 0.90f), windowHeight - safeTopClearance));

            behavior.setMaxHeight(maxAllowedHeight);
            behavior.setExpandedOffset(safeTopClearance);

            if (insetTarget != sheet) {
                insetTarget.setPadding(
                        topInsets.left,
                        safeTopClearance,
                        topInsets.right,
                        0
                );
            } else if (sheet.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) sheet.getLayoutParams();
                if (lp.topMargin != safeTopClearance) {
                    lp.topMargin = safeTopClearance;
                    sheet.setLayoutParams(lp);
                }
            }

            if (scrollableContent != null) {
                Object tag = scrollableContent.getTag(R.id.tag_dialog_base_bottom);
                int baseBottom = tag instanceof Integer ? (Integer) tag : scrollableContent.getPaddingBottom();
                scrollableContent.setPadding(
                        scrollableContent.getPaddingLeft(),
                        scrollableContent.getPaddingTop(),
                        scrollableContent.getPaddingRight(),
                        baseBottom + bottomInsets.bottom
                );
            }

            return windowInsets;
        });

        sheet.post(() -> {
            ViewCompat.requestApplyInsets(insetTarget);
            behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        });
    }

    public static void configureCenteredAlertDialog(@Nullable AlertDialog dialog) {
        if (dialog == null) {
            return;
        }
        Window window = dialog.getWindow();
        if (window == null) {
            return;
        }
        window.setGravity(Gravity.CENTER);
        View decor = window.getDecorView();
        final Context context = dialog.getContext();
        final int minVerticalMargin = dp(context, 16);

        ViewCompat.setOnApplyWindowInsetsListener(decor, (v, windowInsets) -> {
            Insets topInsets = windowInsets.getInsets(
                    WindowInsetsCompat.Type.statusBars() | WindowInsetsCompat.Type.displayCutout());
            Insets bottomInsets = windowInsets.getInsets(
                    WindowInsetsCompat.Type.navigationBars() | WindowInsetsCompat.Type.ime());

            int safeTop = topInsets.top + minVerticalMargin;
            int safeBottom = bottomInsets.bottom + minVerticalMargin;
            int windowHeight = resolveWindowHeightPx(context, window);
            int maxDialogHeight = Math.max(dp(context, 220), windowHeight - safeTop - safeBottom);

            WindowManager.LayoutParams lp = window.getAttributes();
            lp.gravity = Gravity.CENTER;
            if (lp.y != 0) {
                lp.y = 0;
            }
            window.setAttributes(lp);

            View contentPanel = dialog.findViewById(android.R.id.content);
            if (contentPanel != null && contentPanel.getHeight() > maxDialogHeight) {
                ViewGroup.LayoutParams contentLp = contentPanel.getLayoutParams();
                if (contentLp != null) {
                    contentLp.height = maxDialogHeight;
                    contentPanel.setLayoutParams(contentLp);
                }
            }
            return windowInsets;
        });
        decor.post(() -> ViewCompat.requestApplyInsets(decor));
    }

    private static int resolveWindowHeightPx(@NonNull Context context, @Nullable Window window) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && window != null) {
            WindowManager wm = window.getWindowManager();
            if (wm != null) {
                return wm.getCurrentWindowMetrics().getBounds().height();
            }
        }
        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        return dm != null && dm.heightPixels > 0 ? dm.heightPixels : 1920;
    }

    private static int dp(@NonNull Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
