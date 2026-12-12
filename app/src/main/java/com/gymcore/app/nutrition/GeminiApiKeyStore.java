package com.gymcore.app.nutrition;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.security.crypto.EncryptedSharedPreferences;
import androidx.security.crypto.MasterKey;

import com.gymcore.app.BuildConfig;

import java.io.IOException;
import java.security.GeneralSecurityException;

public final class GeminiApiKeyStore {
    private static final String PREFERENCES_NAME = "gymcore_ai_secure";
    private static final String KEY_GEMINI_API = "gemini_api_key";

    private GeminiApiKeyStore() {
    }

    @NonNull
    public static String getApiKey(@NonNull Context context) {
        String stored = getPreferences(context).getString(KEY_GEMINI_API, "");
        if (stored != null && !stored.trim().isEmpty()) {
            return stored.trim();
        }
        return BuildConfig.GEMINI_API_KEY == null ? "" : BuildConfig.GEMINI_API_KEY.trim();
    }

    public static boolean hasUserStoredKey(@NonNull Context context) {
        String stored = getPreferences(context).getString(KEY_GEMINI_API, "");
        return stored != null && !stored.trim().isEmpty();
    }

    public static boolean hasApiKey(@NonNull Context context) {
        return !getApiKey(context).isEmpty();
    }

    public static void saveApiKey(@NonNull Context context, @NonNull String apiKey) {
        getPreferences(context).edit()
                .putString(KEY_GEMINI_API, apiKey.trim())
                .apply();
    }

    public static void clearApiKey(@NonNull Context context) {
        getPreferences(context).edit()
                .remove(KEY_GEMINI_API)
                .apply();
    }

    private static SharedPreferences getPreferences(@NonNull Context context) {
        Context appContext = context.getApplicationContext();
        try {
            MasterKey masterKey = new MasterKey.Builder(appContext)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build();
            return EncryptedSharedPreferences.create(
                    appContext,
                    PREFERENCES_NAME,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            );
        } catch (GeneralSecurityException | IOException exception) {
            return appContext.getSharedPreferences(PREFERENCES_NAME + "_fallback", Context.MODE_PRIVATE);
        }
    }
}
