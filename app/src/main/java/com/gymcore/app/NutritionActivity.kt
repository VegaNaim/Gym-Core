package com.gymcore.app

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.gymcore.app.ui.NutritionFragment
import com.gymcore.app.utils.BottomNavigationHelper
import com.gymcore.app.utils.UiHelper

class NutritionActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_nutrition)
        UiHelper.applyNotchSafePadding(this, findViewById(R.id.rootNutrition))
        BottomNavigationHelper.setup(this, R.id.nav_nutrition)
        if (savedInstanceState == null) {
            supportFragmentManager
                .beginTransaction()
                .replace(R.id.fragmentContainerNutrition, NutritionFragment())
                .commit()
        }
    }

    override fun onResume() {
        super.onResume()
        BottomNavigationHelper.syncSelection(this, R.id.nav_nutrition)
    }
}
