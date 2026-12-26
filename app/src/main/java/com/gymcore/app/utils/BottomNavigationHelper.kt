package com.gymcore.app.utils

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.PorterDuff
import android.graphics.drawable.Drawable
import android.graphics.drawable.StateListDrawable
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.DrawableCompat
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.gymcore.app.AnalyticsActivity
import com.gymcore.app.MainActivity
import com.gymcore.app.NutritionActivity
import com.gymcore.app.ProUpgradeActivity
import com.gymcore.app.R
import kotlin.math.abs
import kotlin.math.min

object BottomNavigationHelper {
    private val TAB_NAV_IDS = intArrayOf(
        R.id.nav_workout,
        R.id.nav_nutrition,
        R.id.nav_analytics,
        R.id.nav_pro
    )

    private val TAB_ICON_RES = intArrayOf(
        R.drawable.ic_nav_workout,
        R.drawable.ic_nav_nutrition,
        R.drawable.ic_nav_analytics,
        R.drawable.ic_account
    )

    private val LIGHT_ACTIVE_COLORS = intArrayOf(
        0xFF0070F3.toInt(),
        0xFF00B86B.toInt(),
        0xFF7C2AE8.toInt(),
        0xFFE6A800.toInt()
    )

    private val DARK_ACTIVE_COLORS = intArrayOf(
        0xFF00B4FF.toInt(),
        0xFF00F59B.toInt(),
        0xFFB55CFF.toInt(),
        0xFFFFD600.toInt()
    )

    private const val LIGHT_INACTIVE_COLOR = 0xFF52525B.toInt()
    private const val DARK_INACTIVE_COLOR = 0xFF8E8E9E.toInt()
    private const val PILL_ALPHA_14_PERCENT = 36
    private const val TAB_HAPTIC_DEBOUNCE_MS = 80L

    @Volatile
    private var lastTabHapticUptimeMs = 0L

    private fun disableNativeHaptics(view: View?) {
        if (view == null) return
        view.isHapticFeedbackEnabled = false
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                disableNativeHaptics(view.getChildAt(i))
            }
        }
    }

    private fun triggerSingleTabHaptic(context: Context) {
        val now = SystemClock.uptimeMillis()
        if (now - lastTabHapticUptimeMs < TAB_HAPTIC_DEBOUNCE_MS) return
        lastTabHapticUptimeMs = now
        HapticFeedbackHelper.markTouchHaptic()
        HapticFeedbackHelper.tabChanged(context)
    }

    @JvmStatic
    @JvmOverloads
    fun bindWithViewPager(
        navigation: BottomNavigationView?,
        viewPager: ViewPager2?,
        initialPosition: Int = 0
    ) {
        if (navigation == null || viewPager == null) return
        val safeInitial = if (initialPosition in TAB_NAV_IDS.indices) initialPosition else 0
        val context = navigation.context
        var isSyncing = false

        navigation.itemIconTintList = null
        navigation.isItemActiveIndicatorEnabled = true
        disableNativeHaptics(navigation)
        navigation.post { disableNativeHaptics(navigation) }
        viewPager.isHapticFeedbackEnabled = false
        viewPager.offscreenPageLimit = 3
        viewPager.setPageTransformer { page, position ->
            val absPos = abs(position)
            val scale = 0.965f + (1f - min(absPos, 1f)) * 0.035f
            page.scaleX = scale
            page.scaleY = scale
            page.alpha = 0.75f + (1f - min(absPos, 1f)) * 0.25f
        }

        viewPager.setCurrentItem(safeInitial, false)
        applyTabStyling(context, navigation, TAB_NAV_IDS[safeInitial])
        navigation.selectedItemId = TAB_NAV_IDS[safeInitial]

        navigation.setOnItemSelectedListener { item ->
            if (isSyncing) return@setOnItemSelectedListener true
            val targetIndex = indexForNavId(item.itemId)
            if (targetIndex < 0) return@setOnItemSelectedListener false
            if (viewPager.currentItem != targetIndex) {
                viewPager.setCurrentItem(targetIndex, true)
            }
            applyTabStyling(context, navigation, item.itemId)
            true
        }

        viewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            private var lastSelectedPosition = safeInitial

            override fun onPageScrolled(position: Int, positionOffset: Float, positionOffsetPixels: Int) {
                if (positionOffsetPixels == 0 && positionOffset == 0f) return
                if (position >= 0 && position + 1 < TAB_NAV_IDS.size) {
                    val activeColors = if (isNightMode(context)) DARK_ACTIVE_COLORS else LIGHT_ACTIVE_COLORS
                    val blendedAccent = ColorUtils.blendARGB(
                        activeColors[position], activeColors[position + 1], positionOffset
                    )
                    navigation.itemActiveIndicatorColor = ColorStateList.valueOf(
                        ColorUtils.setAlphaComponent(blendedAccent, PILL_ALPHA_14_PERCENT)
                    )
                }
            }

            override fun onPageSelected(position: Int) {
                if (position !in TAB_NAV_IDS.indices) return
                val navId = TAB_NAV_IDS[position]
                isSyncing = true
                navigation.selectedItemId = navId
                isSyncing = false
                applyTabStyling(context, navigation, navId)
                if (position != lastSelectedPosition) {
                    lastSelectedPosition = position
                    triggerSingleTabHaptic(context)
                }
            }
        })
    }

    @JvmStatic
    fun setup(activity: Activity, selectedItemId: Int) {
        val navigation = activity.findViewById<BottomNavigationView>(R.id.bottomNavigation) ?: return
        navigation.setOnItemSelectedListener(null)
        navigation.itemIconTintList = null
        navigation.isItemActiveIndicatorEnabled = true
        disableNativeHaptics(navigation)
        navigation.post { disableNativeHaptics(navigation) }
        navigation.selectedItemId = selectedItemId
        applyTabStyling(activity, navigation, selectedItemId)

        navigation.setOnItemSelectedListener { item ->
            val itemId = item.itemId
            if (itemId == selectedItemId) return@setOnItemSelectedListener true
            val destination: Class<*> = when (itemId) {
                R.id.nav_workout -> MainActivity::class.java
                R.id.nav_nutrition -> NutritionActivity::class.java
                R.id.nav_analytics -> AnalyticsActivity::class.java
                R.id.nav_pro -> ProUpgradeActivity::class.java
                else -> return@setOnItemSelectedListener false
            }
            triggerSingleTabHaptic(activity)
            val intent = Intent(activity, destination).apply {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            activity.startActivity(intent)
            false
        }
    }

    @JvmStatic
    fun syncSelection(activity: Activity, selectedItemId: Int) {
        setup(activity, selectedItemId)
    }

    @JvmStatic
    fun indexForNavId(navId: Int): Int = TAB_NAV_IDS.indexOf(navId)

    private fun isNightMode(context: Context): Boolean =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    private fun applyTabStyling(
        context: Context,
        navigation: BottomNavigationView,
        selectedItemId: Int
    ) {
        navigation.itemIconTintList = null
        val night = isNightMode(context)
        val inactiveColor = if (night) DARK_INACTIVE_COLOR else LIGHT_INACTIVE_COLOR
        val activeColors = if (night) DARK_ACTIVE_COLORS else LIGHT_ACTIVE_COLORS
        val selectedIdx = indexForNavId(selectedItemId)
        val activeTabColor = if (selectedIdx >= 0) activeColors[selectedIdx] else activeColors[0]

        navigation.itemTextColor = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(activeTabColor, inactiveColor)
        )
        navigation.itemActiveIndicatorColor = ColorStateList.valueOf(
            ColorUtils.setAlphaComponent(activeTabColor, PILL_ALPHA_14_PERCENT)
        )

        val menu = navigation.menu
        for (i in TAB_NAV_IDS.indices) {
            val item = menu.findItem(TAB_NAV_IDS[i]) ?: continue
            val isSelected = TAB_NAV_IDS[i] == selectedItemId
            buildTintedIcon(context, TAB_ICON_RES[i], activeColors[i], inactiveColor, isSelected)?.let {
                item.icon = it
            }
        }
    }

    private fun buildTintedIcon(
        context: Context,
        drawableRes: Int,
        activeColor: Int,
        inactiveColor: Int,
        isSelected: Boolean
    ): Drawable? {
        val activeDrawable = ContextCompat.getDrawable(context, drawableRes) ?: return null
        val inactiveDrawable = ContextCompat.getDrawable(context, drawableRes) ?: return null
        val activeWrapped = DrawableCompat.wrap(activeDrawable.mutate()).also {
            DrawableCompat.setTintMode(it, PorterDuff.Mode.SRC_IN)
            DrawableCompat.setTint(it, activeColor)
        }
        val inactiveWrapped = DrawableCompat.wrap(inactiveDrawable.mutate()).also {
            DrawableCompat.setTintMode(it, PorterDuff.Mode.SRC_IN)
            DrawableCompat.setTint(it, inactiveColor)
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_checked), activeWrapped)
            addState(intArrayOf(android.R.attr.state_selected), activeWrapped)
            addState(intArrayOf(), if (isSelected) activeWrapped else inactiveWrapped)
        }
    }
}
