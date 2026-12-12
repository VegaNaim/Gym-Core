package com.gymcore.app;

import android.content.Intent;
import android.os.Bundle;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityOptionsCompat;
import androidx.viewpager2.widget.ViewPager2;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.gymcore.app.data.repository.FirebaseSyncManager;
import com.gymcore.app.ui.MainPagerAdapter;
import com.gymcore.app.utils.BottomNavigationHelper;
import com.gymcore.app.utils.UiHelper;

public class MainActivity extends AppCompatActivity {

    private static final String STATE_SELECTED_TAB = "selected_tab_index";

    private FirebaseSyncManager syncManager;
    private ViewPager2 viewPagerMain;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        UiHelper.applyNotchSafePadding(this, findViewById(R.id.rootMain));

        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            Intent intent = new Intent(this, AuthActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
            return;
        }
        syncManager = FirebaseSyncManager.getInstance(this, user.getUid());

        int initialTab = savedInstanceState != null
                ? savedInstanceState.getInt(STATE_SELECTED_TAB, 0)
                : 0;

        viewPagerMain = findViewById(R.id.viewPagerMain);
        BottomNavigationView bottomNavigation = findViewById(R.id.bottomNavigation);
        viewPagerMain.setAdapter(new MainPagerAdapter(this));
        BottomNavigationHelper.bindWithViewPager(bottomNavigation, viewPagerMain, initialTab);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (viewPagerMain != null && viewPagerMain.getCurrentItem() != 0) {
                    viewPagerMain.setCurrentItem(0, true);
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (viewPagerMain != null) {
            outState.putInt(STATE_SELECTED_TAB, viewPagerMain.getCurrentItem());
        }
    }

    public void navigateToTab(int tabIndex) {
        if (viewPagerMain != null && tabIndex >= 0 && tabIndex < 4) {
            viewPagerMain.setCurrentItem(tabIndex, true);
        }
    }

    public void signOut() {
        if (syncManager != null) {
            syncManager.pauseSync();
        }
        FirebaseAuth.getInstance().signOut();
        Intent intent = new Intent(this, AuthActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        ActivityOptionsCompat options = ActivityOptionsCompat.makeCustomAnimation(
                this, R.anim.fade_in, R.anim.fade_out);
        startActivity(intent, options.toBundle());
        finish();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (syncManager != null) {
            syncManager.resumeSync();
            syncManager.syncAll(error -> {
                if (error != null && !isFinishing()) {
                    UiHelper.showToast(this,
                            getString(R.string.sync_error_toast),
                            android.widget.Toast.LENGTH_LONG);
                }
            });
        }
    }
}
