package com.gymcore.app

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.gymcore.app.ui.ProFragment
import com.gymcore.app.utils.BottomNavigationHelper
import com.gymcore.app.utils.UiHelper

class ProUpgradeActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_pro_upgrade)
        UiHelper.applyNotchSafePadding(this, findViewById(R.id.rootProUpgrade))
        BottomNavigationHelper.setup(this, R.id.nav_pro)
        if (savedInstanceState == null) {
            supportFragmentManager
                .beginTransaction()
                .replace(R.id.fragmentContainerPro, ProFragment())
                .commit()
        }
    }

    override fun onResume() {
        super.onResume()
        BottomNavigationHelper.syncSelection(this, R.id.nav_pro)
    }
}
