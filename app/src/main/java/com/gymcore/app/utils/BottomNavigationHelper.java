package com.gymcore.app.utils;

import android.app.Activity;
import android.content.Intent;
import android.view.View;

import com.gymcore.app.AnalyticsActivity;
import com.gymcore.app.MainActivity;
import com.gymcore.app.NutritionActivity;
import com.gymcore.app.ProUpgradeActivity;
import com.gymcore.app.R;
import com.google.android.material.bottomnavigation.BottomNavigationView;

public final class BottomNavigationHelper {
    private BottomNavigationHelper() {}

    public static void setup(Activity activity, int selectedItemId) {
        View navigationView = activity.findViewById(R.id.bottomNavigation);
        if (!(navigationView instanceof BottomNavigationView)) {
            return;
        }
        BottomNavigationView navigation = (BottomNavigationView) navigationView;
        navigation.setSelectedItemId(selectedItemId);
        navigation.setOnItemSelectedListener(item -> {
            if (item.getItemId() == selectedItemId) {
                return true;
            }
            Class<?> destination;
            if (item.getItemId() == R.id.nav_workout) {
                destination = MainActivity.class;
            } else if (item.getItemId() == R.id.nav_nutrition) {
                destination = NutritionActivity.class;
            } else if (item.getItemId() == R.id.nav_analytics) {
                destination = AnalyticsActivity.class;
            } else if (item.getItemId() == R.id.nav_pro) {
                destination = ProUpgradeActivity.class;
            } else {
                return false;
            }
            HapticFeedbackHelper.tabChanged(activity);
            Intent intent = new Intent(activity, destination);
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            activity.startActivity(intent);
            return true;
        });
    }
}
