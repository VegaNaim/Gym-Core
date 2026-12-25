package com.gymcore.app

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityOptionsCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.google.firebase.auth.FirebaseAuth
import com.gymcore.app.utils.UiHelper

class SplashActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_splash)
        UiHelper.applyNotchSafePadding(this, findViewById(android.R.id.content))

        Handler(Looper.getMainLooper()).postDelayed({
            val destination: Class<*> = if (FirebaseAuth.getInstance().currentUser == null) {
                AuthActivity::class.java
            } else {
                MainActivity::class.java
            }
            val intent = Intent(this@SplashActivity, destination)
            val options = ActivityOptionsCompat.makeCustomAnimation(
                this@SplashActivity, R.anim.fade_in, R.anim.fade_out
            )
            startActivity(intent, options.toBundle())
            finish()
        }, 1300L)
    }
}
