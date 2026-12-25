package com.gymcore.app;

import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

import com.gymcore.app.ui.ProFragment;
import com.gymcore.app.utils.BottomNavigationHelper;
import com.gymcore.app.utils.UiHelper;

public class ProUpgradeActivity extends AppCompatActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_pro_upgrade);
        UiHelper.applyNotchSafePadding(this, findViewById(R.id.rootProUpgrade));
        BottomNavigationHelper.setup(this, R.id.nav_pro);
        if (savedInstanceState == null) {
            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(R.id.fragmentContainerPro, new ProFragment())
                    .commit();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        BottomNavigationHelper.syncSelection(this, R.id.nav_pro);
    }
}
