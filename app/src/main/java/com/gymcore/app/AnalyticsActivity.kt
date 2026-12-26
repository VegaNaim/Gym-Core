package com.gymcore.app

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.gymcore.app.ui.AnalyticsFragment
import com.gymcore.app.utils.BottomNavigationHelper
import com.gymcore.app.utils.UiHelper

class AnalyticsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_analytics)
        UiHelper.applyNotchSafePadding(this, findViewById(R.id.rootAnalytics))
        BottomNavigationHelper.setup(this, R.id.nav_analytics)
        if (savedInstanceState == null) {
            supportFragmentManager
                .beginTransaction()
                .replace(R.id.fragmentContainerAnalytics, AnalyticsFragment())
                .commit()
        }
    }

    override fun onResume() {
        super.onResume()
        BottomNavigationHelper.syncSelection(this, R.id.nav_analytics)
    }
}
