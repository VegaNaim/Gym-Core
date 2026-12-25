package com.gymcore.app.utils;

import android.app.Dialog;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.gymcore.app.R;

/**
 * Unified BottomSheet configurator for Gym Core:
 * 1. Enforces single-swipe dismissal (fitToContents=true, skipCollapsed=true, hideable=true,
 *    draggable=true, peekHeight=0, STATE_EXPANDED) with safe edge-to-edge WindowInsets.
 * 2. Wraps ComposeView sheets with a native non-clickable 36dp drag handle header above
 *    ComposeView so ViewDragHelper intercepts drag gestures on the pill from the first pixel.
 */
public final class GymBottomSheetHelper {

    private GymBottomSheetHelper() {
    }

    public static void configure(@Nullable Dialog dialog, @Nullable View scrollableContent) {
        DialogInsetsHelper.configureBottomSheet(dialog, scrollableContent);
        if (!(dialog instanceof BottomSheetDialog)) {
            return;
        }
        BottomSheetDialog bsd = (BottomSheetDialog) dialog;
        View sheet = bsd.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet == null) {
            return;
        }
        BottomSheetBehavior<View> behavior = BottomSheetBehavior.from(sheet);
        behavior.setFitToContents(true);
        behavior.setSkipCollapsed(true);
        behavior.setHideable(true);
        behavior.setDraggable(true);
        behavior.setPeekHeight(0);
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
    }

    /**
     * Wraps a ComposeView inside a solid opaque rounded container with a native 36dp
     * drag-handle header directly above it, ensuring instant 1-swipe drag dismissal.
     */
    @NonNull
    public static View wrapComposeWithDragHandle(@NonNull Context context,
                                                 @NonNull View composeView) {
        boolean isDark = ThemePreferences.isDarkActive(context);
        int bgColor = isDark ? 0xFF0C0C0E : 0xFFFFFFFF;
        float topRadiusPx = dp(context, 20);

        GradientDrawable roundedTopBg = new GradientDrawable();
        roundedTopBg.setColor(bgColor);
        roundedTopBg.setCornerRadii(new float[]{
                topRadiusPx, topRadiusPx,
                topRadiusPx, topRadiusPx,
                0f, 0f,
                0f, 0f
        });

        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setBackground(roundedTopBg);
        container.setClipToOutline(true);
        container.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        // Native 36dp drag-handle strip (non-clickable / non-focusable so ViewDragHelper owns touch)
        FrameLayout handleHeader = new FrameLayout(context);
        handleHeader.setClickable(false);
        handleHeader.setFocusable(false);
        handleHeader.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(context, 36)));

        View pill = new View(context);
        pill.setClickable(false);
        pill.setFocusable(false);
        pill.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_drag_handle));
        FrameLayout.LayoutParams pillLp = new FrameLayout.LayoutParams(
                dp(context, 40),
                dp(context, 4));
        pillLp.gravity = Gravity.CENTER;
        pill.setLayoutParams(pillLp);
        handleHeader.addView(pill);

        container.addView(handleHeader);
        container.addView(composeView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        return container;
    }

    private static int dp(@NonNull Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
