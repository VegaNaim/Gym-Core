package com.gymcore.app;

import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

import com.gymcore.app.ui.AnalyticsFragment;
import com.gymcore.app.utils.BottomNavigationHelper;
import com.gymcore.app.utils.UiHelper;

public class AnalyticsActivity extends AppCompatActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_analytics);
        UiHelper.applyNotchSafePadding(this, findViewById(R.id.rootAnalytics));
        BottomNavigationHelper.setup(this, R.id.nav_analytics);
        if (savedInstanceState == null) {
            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(R.id.fragmentContainerAnalytics, new AnalyticsFragment())
                    .commit();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        BottomNavigationHelper.syncSelection(this, R.id.nav_analytics);
    }
}
