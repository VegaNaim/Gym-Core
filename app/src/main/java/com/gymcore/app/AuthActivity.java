package com.gymcore.app;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityOptionsCompat;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.gymcore.app.utils.LocaleHelper;
import com.gymcore.app.utils.UiHelper;

public class AuthActivity extends AppCompatActivity {
    private FirebaseAuth firebaseAuth;
    private EditText emailInput;
    private EditText passwordInput;
    private Button signInButton;
    private Button createAccountButton;
    private TextView statusMessage;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_auth);
        UiHelper.applyNotchSafePadding(this, findViewById(R.id.authRoot));

        firebaseAuth = FirebaseAuth.getInstance();
        FirebaseUser currentUser = firebaseAuth.getCurrentUser();
        if (currentUser != null) {
            openMain();
            return;
        }

        emailInput = findViewById(R.id.etAuthEmail);
        passwordInput = findViewById(R.id.etAuthPassword);
        signInButton = findViewById(R.id.btnSignIn);
        createAccountButton = findViewById(R.id.btnCreateAccount);
        statusMessage = findViewById(R.id.tvAuthStatus);
        Button btnAuthLanguage = findViewById(R.id.btnAuthLanguage);

        if (btnAuthLanguage != null) {
            btnAuthLanguage.setText(LocaleHelper.getShortLabel(this));
            UiHelper.attachPressAnimation(btnAuthLanguage);
            btnAuthLanguage.setOnClickListener(v -> {
                UiHelper.vibrateClick(this);
                LocaleHelper.showLanguageSelectorDialog(this);
            });
        }

        UiHelper.attachPressAnimation(signInButton, createAccountButton);

        signInButton.setOnClickListener(view -> authenticate(false));
        createAccountButton.setOnClickListener(view -> authenticate(true));
    }

    private void authenticate(boolean createAccount) {
        String email = emailInput.getText().toString().trim();
        String password = passwordInput.getText().toString();
        if (email.isEmpty() || password.isEmpty()) {
            showError(getString(R.string.auth_error_empty));
            return;
        }

        setLoading(true);
        if (createAccount) {
            firebaseAuth.createUserWithEmailAndPassword(email, password)
                    .addOnCompleteListener(this, task -> finishAuthentication(task.isSuccessful(),
                            task.getException()));
        } else {
            firebaseAuth.signInWithEmailAndPassword(email, password)
                    .addOnCompleteListener(this, task -> finishAuthentication(task.isSuccessful(),
                            task.getException()));
        }
    }

    private void finishAuthentication(boolean successful, Exception error) {
        setLoading(false);
        if (successful) {
            openMain();
            return;
        }
        showError(error == null ? getString(R.string.auth_error_generic) : error.getLocalizedMessage());
    }

    private void setLoading(boolean loading) {
        signInButton.setEnabled(!loading);
        createAccountButton.setEnabled(!loading);
        statusMessage.setVisibility(loading ? View.VISIBLE : View.GONE);
        if (loading) {
            statusMessage.setText(R.string.auth_connecting);
        }
    }

    private void showError(String message) {
        statusMessage.setText(message);
        statusMessage.setVisibility(View.VISIBLE);
    }

    private void openMain() {
        Intent intent = new Intent(this, MainActivity.class);
        if (getIntent() != null) {
            String pendingLink = getIntent().getStringExtra(MainActivity.EXTRA_PENDING_SHARE_LINK);
            if (pendingLink != null && !pendingLink.isEmpty()) {
                intent.putExtra(MainActivity.EXTRA_PENDING_SHARE_LINK, pendingLink);
            }
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        ActivityOptionsCompat options = ActivityOptionsCompat.makeCustomAnimation(
                this, R.anim.fade_in, R.anim.fade_out);
        startActivity(intent, options.toBundle());
        finish();
    }
}
