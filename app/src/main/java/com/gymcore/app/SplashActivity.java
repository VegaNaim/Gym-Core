package com.gymcore.app;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityOptionsCompat;
import androidx.core.splashscreen.SplashScreen;

import com.google.firebase.auth.FirebaseAuth;
import com.gymcore.app.utils.UiHelper;

public class SplashActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        SplashScreen.installSplashScreen(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);
        UiHelper.applyNotchSafePadding(this, findViewById(android.R.id.content));

        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            Class<?> destination = FirebaseAuth.getInstance().getCurrentUser() == null
                    ? AuthActivity.class
                    : MainActivity.class;
            Intent intent = new Intent(SplashActivity.this, destination);
            ActivityOptionsCompat options = ActivityOptionsCompat.makeCustomAnimation(
                    SplashActivity.this, R.anim.fade_in, R.anim.fade_out);
            startActivity(intent, options.toBundle());
            finish();
        }, 1300);
    }
}