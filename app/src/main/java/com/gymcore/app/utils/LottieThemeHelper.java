package com.gymcore.app.utils;

import android.content.Context;
import android.graphics.ColorFilter;

import androidx.annotation.ColorRes;
import androidx.core.content.ContextCompat;

import com.airbnb.lottie.LottieAnimationView;
import com.airbnb.lottie.LottieProperty;
import com.airbnb.lottie.SimpleColorFilter;
import com.airbnb.lottie.model.KeyPath;
import com.airbnb.lottie.value.LottieValueCallback;
import com.gymcore.app.R;

public final class LottieThemeHelper {
    private LottieThemeHelper() {
    }

    public static void applyMonochromeAccentTint(Context context, LottieAnimationView lottieView,
                                                 @ColorRes int accentColorRes) {
        if (context == null || lottieView == null) {
            return;
        }
        int primaryColor = ContextCompat.getColor(context, R.color.text_primary);
        int accentColor = ContextCompat.getColor(context, accentColorRes);
        int surfaceColor = ContextCompat.getColor(context, R.color.surface_card);

        LottieValueCallback<ColorFilter> primaryCallback =
                new LottieValueCallback<>(new SimpleColorFilter(primaryColor));
        LottieValueCallback<ColorFilter> accentCallback =
                new LottieValueCallback<>(new SimpleColorFilter(accentColor));
        LottieValueCallback<ColorFilter> surfaceCallback =
                new LottieValueCallback<>(new SimpleColorFilter(surfaceColor));

        lottieView.addValueCallback(new KeyPath("primary", "**"),
                LottieProperty.COLOR_FILTER, primaryCallback);
        lottieView.addValueCallback(new KeyPath("accent", "**"),
                LottieProperty.COLOR_FILTER, accentCallback);
        lottieView.addValueCallback(new KeyPath("accent", "hub", "**"),
                LottieProperty.COLOR_FILTER, surfaceCallback);
        lottieView.addValueCallback(new KeyPath("accent", "stem", "**"),
                LottieProperty.COLOR_FILTER, surfaceCallback);
    }
}
