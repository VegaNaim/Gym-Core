package com.gymcore.app.utils;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.StateListDrawable;
import android.view.HapticFeedbackConstants;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.viewpager2.widget.ViewPager2;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.gymcore.app.AnalyticsActivity;
import com.gymcore.app.MainActivity;
import com.gymcore.app.NutritionActivity;
import com.gymcore.app.ProUpgradeActivity;
import com.gymcore.app.R;

public final class BottomNavigationHelper {
    private static final int[] TAB_NAV_IDS = {
            R.id.nav_workout,
            R.id.nav_nutrition,
            R.id.nav_analytics,
            R.id.nav_pro
    };

    private static final int[] TAB_ICON_RES = {
            R.drawable.ic_nav_workout,
            R.drawable.ic_nav_nutrition,
            R.drawable.ic_nav_analytics,
            R.drawable.ic_account
    };

    private static final int[] LIGHT_ACTIVE_COLORS = {
            0xFF0070F3, // Entrenar (Azul vívido)
            0xFF00B86B, // Nutrición (Verde vívido)
            0xFF7C2AE8, // Análisis (Morado vívido)
            0xFFE6A800  // Pro (Dorado vívido)
    };

    private static final int[] DARK_ACTIVE_COLORS = {
            0xFF00B4FF, // Entrenar (Azul neón)
            0xFF00F59B, // Nutrición (Verde neón)
            0xFFB55CFF, // Análisis (Morado neón)
            0xFFFFD600  // Pro (Amarillo/Dorado neón)
    };

    private static final int LIGHT_INACTIVE_COLOR = 0xFF52525B;
    private static final int DARK_INACTIVE_COLOR = 0xFF8E8E9E;
    private static final int PILL_ALPHA_14_PERCENT = 36; // ~14% de 255

    private BottomNavigationHelper() {}

    public static void bindWithViewPager(BottomNavigationView navigation, ViewPager2 viewPager) {
        bindWithViewPager(navigation, viewPager, 0);
    }

    public static void bindWithViewPager(BottomNavigationView navigation, ViewPager2 viewPager,
                                         int initialPosition) {
        if (navigation == null || viewPager == null) {
            return;
        }
        int safeInitial = (initialPosition >= 0 && initialPosition < TAB_NAV_IDS.length)
                ? initialPosition : 0;
        Context context = navigation.getContext();
        final boolean[] isSyncing = {false};

        navigation.setItemIconTintList(null);
        navigation.setItemActiveIndicatorEnabled(true);
        viewPager.setOffscreenPageLimit(3);
        viewPager.setPageTransformer((page, position) -> {
            float abs = Math.abs(position);
            float scale = 0.965f + (1f - Math.min(abs, 1f)) * 0.035f;
            page.setScaleX(scale);
            page.setScaleY(scale);
            page.setAlpha(0.75f + (1f - Math.min(abs, 1f)) * 0.25f);
        });

        viewPager.setCurrentItem(safeInitial, false);
        applyTabStyling(context, navigation, TAB_NAV_IDS[safeInitial]);
        navigation.setSelectedItemId(TAB_NAV_IDS[safeInitial]);

        navigation.setOnItemSelectedListener(item -> {
            if (isSyncing[0]) {
                return true;
            }
            int targetIndex = indexForNavId(item.getItemId());
            if (targetIndex < 0) {
                return false;
            }
            if (viewPager.getCurrentItem() != targetIndex) {
                viewPager.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                viewPager.setCurrentItem(targetIndex, true);
            }
            applyTabStyling(context, navigation, item.getItemId());
            return true;
        });

        viewPager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            private int lastSelectedPosition = safeInitial;

            @Override
            public void onPageScrolled(int position, float positionOffset, int positionOffsetPixels) {
                if (positionOffsetPixels == 0 && positionOffset == 0f) {
                    return;
                }
                if (position >= 0 && position + 1 < TAB_NAV_IDS.length) {
                    boolean night = isNightMode(context);
                    int[] activeColors = night ? DARK_ACTIVE_COLORS : LIGHT_ACTIVE_COLORS;
                    int blendedAccent = ColorUtils.blendARGB(
                            activeColors[position], activeColors[position + 1], positionOffset);
                    navigation.setItemActiveIndicatorColor(ColorStateList.valueOf(
                            ColorUtils.setAlphaComponent(blendedAccent, PILL_ALPHA_14_PERCENT)));
                }
            }

            @Override
            public void onPageSelected(int position) {
                if (position < 0 || position >= TAB_NAV_IDS.length) {
                    return;
                }
                int navId = TAB_NAV_IDS[position];
                isSyncing[0] = true;
                navigation.setSelectedItemId(navId);
                isSyncing[0] = false;
                applyTabStyling(context, navigation, navId);
                if (position != lastSelectedPosition) {
                    lastSelectedPosition = position;
                    viewPager.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
            }
        });
    }

    public static void setup(Activity activity, int selectedItemId) {
        View navigationView = activity.findViewById(R.id.bottomNavigation);
        if (!(navigationView instanceof BottomNavigationView)) {
            return;
        }
        BottomNavigationView navigation = (BottomNavigationView) navigationView;
        navigation.setOnItemSelectedListener(null);
        navigation.setItemIconTintList(null);
        navigation.setItemActiveIndicatorEnabled(true);
        navigation.setSelectedItemId(selectedItemId);
        applyTabStyling(activity, navigation, selectedItemId);

        navigation.setOnItemSelectedListener(item -> {
            int itemId = item.getItemId();
            if (itemId == selectedItemId) {
                return true;
            }
            Class<?> destination;
            if (itemId == R.id.nav_workout) {
                destination = MainActivity.class;
            } else if (itemId == R.id.nav_nutrition) {
                destination = NutritionActivity.class;
            } else if (itemId == R.id.nav_analytics) {
                destination = AnalyticsActivity.class;
            } else if (itemId == R.id.nav_pro) {
                destination = ProUpgradeActivity.class;
            } else {
                return false;
            }
            HapticFeedbackHelper.tabChanged(activity);
            Intent intent = new Intent(activity, destination);
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            activity.startActivity(intent);
            return false;
        });
    }

    public static void syncSelection(Activity activity, int selectedItemId) {
        setup(activity, selectedItemId);
    }

    public static int indexForNavId(int navId) {
        for (int i = 0; i < TAB_NAV_IDS.length; i++) {
            if (TAB_NAV_IDS[i] == navId) {
                return i;
            }
        }
        return -1;
    }

    private static boolean isNightMode(Context context) {
        return (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    private static void applyTabStyling(Context context, BottomNavigationView navigation,
                                        int selectedItemId) {
        navigation.setItemIconTintList(null);
        boolean night = isNightMode(context);
        int inactiveColor = night ? DARK_INACTIVE_COLOR : LIGHT_INACTIVE_COLOR;
        int[] activeColors = night ? DARK_ACTIVE_COLORS : LIGHT_ACTIVE_COLORS;

        int selectedIdx = indexForNavId(selectedItemId);
        int activeTabColor = selectedIdx >= 0 ? activeColors[selectedIdx] : activeColors[0];

        // Etiqueta activa con el mismo color de acento que el ícono; inactivas en gris neutro
        ColorStateList textColors = new ColorStateList(
                new int[][]{
                        new int[]{android.R.attr.state_checked},
                        new int[]{}
                },
                new int[]{activeTabColor, inactiveColor}
        );
        navigation.setItemTextColor(textColors);

        // Píldora suave semitransparente (14% del color de acento activo)
        int pillColor = ColorUtils.setAlphaComponent(activeTabColor, PILL_ALPHA_14_PERCENT);
        navigation.setItemActiveIndicatorColor(ColorStateList.valueOf(pillColor));

        // Íconos tintados explícitamente por estado sin depender del tint global
        Menu menu = navigation.getMenu();
        for (int i = 0; i < TAB_NAV_IDS.length; i++) {
            MenuItem item = menu.findItem(TAB_NAV_IDS[i]);
            if (item == null) {
                continue;
            }
            boolean isSelected = TAB_NAV_IDS[i] == selectedItemId;
            Drawable icon = buildTintedIcon(context, TAB_ICON_RES[i],
                    activeColors[i], inactiveColor, isSelected);
            if (icon != null) {
                item.setIcon(icon);
            }
        }
    }

    private static Drawable buildTintedIcon(Context context, int drawableRes,
                                            int activeColor, int inactiveColor,
                                            boolean isSelected) {
        Drawable activeDrawable = ContextCompat.getDrawable(context, drawableRes);
        Drawable inactiveDrawable = ContextCompat.getDrawable(context, drawableRes);
        if (activeDrawable == null || inactiveDrawable == null) {
            return null;
        }
        Drawable activeWrapped = DrawableCompat.wrap(activeDrawable.mutate());
        DrawableCompat.setTintMode(activeWrapped, PorterDuff.Mode.SRC_IN);
        DrawableCompat.setTint(activeWrapped, activeColor);

        Drawable inactiveWrapped = DrawableCompat.wrap(inactiveDrawable.mutate());
        DrawableCompat.setTintMode(inactiveWrapped, PorterDuff.Mode.SRC_IN);
        DrawableCompat.setTint(inactiveWrapped, inactiveColor);

        StateListDrawable stateList = new StateListDrawable();
        stateList.addState(new int[]{android.R.attr.state_checked}, activeWrapped);
        stateList.addState(new int[]{android.R.attr.state_selected}, activeWrapped);
        stateList.addState(new int[]{}, isSelected ? activeWrapped : inactiveWrapped);
        return stateList;
    }
}
