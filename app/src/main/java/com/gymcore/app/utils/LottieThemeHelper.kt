package com.gymcore.app.utils

import android.content.Context
import android.graphics.ColorFilter
import androidx.annotation.ColorRes
import androidx.core.content.ContextCompat
import com.airbnb.lottie.LottieAnimationView
import com.airbnb.lottie.LottieProperty
import com.airbnb.lottie.SimpleColorFilter
import com.airbnb.lottie.model.KeyPath
import com.airbnb.lottie.value.LottieValueCallback
import com.gymcore.app.R

object LottieThemeHelper {

    @JvmStatic
    fun applyMonochromeAccentTint(
        context: Context?,
        lottieView: LottieAnimationView?,
        @ColorRes accentColorRes: Int
    ) {
        if (context == null || lottieView == null) return
        val primaryColor = ContextCompat.getColor(context, R.color.text_primary)
        val accentColor = ContextCompat.getColor(context, accentColorRes)
        val surfaceColor = ContextCompat.getColor(context, R.color.surface_card)

        val primaryCallback = LottieValueCallback<ColorFilter>(SimpleColorFilter(primaryColor))
        val accentCallback = LottieValueCallback<ColorFilter>(SimpleColorFilter(accentColor))
        val surfaceCallback = LottieValueCallback<ColorFilter>(SimpleColorFilter(surfaceColor))

        lottieView.addValueCallback(KeyPath("primary", "**"), LottieProperty.COLOR_FILTER, primaryCallback)
        lottieView.addValueCallback(KeyPath("accent", "**"), LottieProperty.COLOR_FILTER, accentCallback)
        lottieView.addValueCallback(KeyPath("accent", "hub", "**"), LottieProperty.COLOR_FILTER, surfaceCallback)
        lottieView.addValueCallback(KeyPath("accent", "stem", "**"), LottieProperty.COLOR_FILTER, surfaceCallback)
    }
}
