package com.gymcore.app

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityOptionsCompat
import com.google.firebase.auth.FirebaseAuth
import com.gymcore.app.utils.LocaleHelper
import com.gymcore.app.utils.UiHelper

class AuthActivity : AppCompatActivity() {
    private lateinit var firebaseAuth: FirebaseAuth
    private lateinit var emailInput: EditText
    private lateinit var passwordInput: EditText
    private lateinit var signInButton: Button
    private lateinit var createAccountButton: Button
    private lateinit var statusMessage: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_auth)
        UiHelper.applyNotchSafePadding(this, findViewById(R.id.authRoot))

        firebaseAuth = FirebaseAuth.getInstance()
        if (firebaseAuth.currentUser != null) {
            openMain()
            return
        }

        emailInput = findViewById(R.id.etAuthEmail)
        passwordInput = findViewById(R.id.etAuthPassword)
        UiHelper.applyModuleEditTextTint(emailInput, R.color.accent_pro, R.drawable.cursor_pro)
        UiHelper.applyModuleEditTextTint(passwordInput, R.color.accent_pro, R.drawable.cursor_pro)
        signInButton = findViewById(R.id.btnSignIn)
        createAccountButton = findViewById(R.id.btnCreateAccount)
        statusMessage = findViewById(R.id.tvAuthStatus)
        val btnAuthLanguage = findViewById<Button?>(R.id.btnAuthLanguage)

        if (btnAuthLanguage != null) {
            btnAuthLanguage.text = LocaleHelper.getShortLabel(this)
            UiHelper.attachPressAnimation(btnAuthLanguage)
            btnAuthLanguage.setOnClickListener {
                UiHelper.vibrateClick(this)
                LocaleHelper.showLanguageSelectorDialog(this)
            }
        }

        UiHelper.attachPressAnimation(signInButton, createAccountButton)

        signInButton.setOnClickListener { authenticate(false) }
        createAccountButton.setOnClickListener { authenticate(true) }
    }

    private fun authenticate(createAccount: Boolean) {
        val email = emailInput.text.toString().trim()
        val password = passwordInput.text.toString()
        if (email.isEmpty() || password.isEmpty()) {
            showError(getString(R.string.auth_error_empty))
            return
        }

        setLoading(true)
        val task = if (createAccount) {
            firebaseAuth.createUserWithEmailAndPassword(email, password)
        } else {
            firebaseAuth.signInWithEmailAndPassword(email, password)
        }
        task.addOnCompleteListener(this) { result ->
            finishAuthentication(result.isSuccessful, result.exception)
        }
    }

    private fun finishAuthentication(successful: Boolean, error: Exception?) {
        setLoading(false)
        if (successful) {
            openMain()
            return
        }
        showError(error?.localizedMessage ?: getString(R.string.auth_error_generic))
    }

    private fun setLoading(loading: Boolean) {
        signInButton.isEnabled = !loading
        createAccountButton.isEnabled = !loading
        statusMessage.visibility = if (loading) View.VISIBLE else View.GONE
        if (loading) {
            statusMessage.setText(R.string.auth_connecting)
        }
    }

    private fun showError(message: String) {
        statusMessage.text = message
        statusMessage.visibility = View.VISIBLE
    }

    private fun openMain() {
        val intent = Intent(this, MainActivity::class.java)
        val pendingLink = getIntent()?.getStringExtra(MainActivity.EXTRA_PENDING_SHARE_LINK)
        if (!pendingLink.isNullOrEmpty()) {
            intent.putExtra(MainActivity.EXTRA_PENDING_SHARE_LINK, pendingLink)
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val options = ActivityOptionsCompat.makeCustomAnimation(
            this, R.anim.fade_in, R.anim.fade_out
        )
        startActivity(intent, options.toBundle())
        finish()
    }
}
