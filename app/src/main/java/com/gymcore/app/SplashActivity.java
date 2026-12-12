package com.gymcore.app;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.auth.FirebaseAuth;
import com.gymcore.app.utils.UiHelper;

public class SplashActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);
        UiHelper.applyNotchSafePadding(this, findViewById(android.R.id.content));

        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            Class<?> destination = FirebaseAuth.getInstance().getCurrentUser() == null
                    ? AuthActivity.class
                    : MainActivity.class;
            Intent intent = new Intent(SplashActivity.this, destination);
            startActivity(intent);
            finish();
        }, 1300);
    }
}