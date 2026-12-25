package com.gymcore.app;

import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

import com.gymcore.app.ui.NutritionFragment;
import com.gymcore.app.utils.BottomNavigationHelper;
import com.gymcore.app.utils.UiHelper;

public class NutritionActivity extends AppCompatActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_nutrition);
        UiHelper.applyNotchSafePadding(this, findViewById(R.id.rootNutrition));
        BottomNavigationHelper.setup(this, R.id.nav_nutrition);
        if (savedInstanceState == null) {
            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(R.id.fragmentContainerNutrition, new NutritionFragment())
                    .commit();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        BottomNavigationHelper.syncSelection(this, R.id.nav_nutrition);
    }
}
