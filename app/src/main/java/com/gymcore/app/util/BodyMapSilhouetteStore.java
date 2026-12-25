package com.gymcore.app.util;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Persists the user's preferred anatomical silhouette (Male / Female) for {@code BodyMuscleMapView}.
 * If the user has not chosen a silhouette explicitly, defaults to the biological sex configured
 * in {@link AnthropometricProfileStore}.
 */
public final class BodyMapSilhouetteStore {

    private static final String PREFS_NAME = "body_map_silhouette_prefs_v1";
    private static final String KEY_SILHOUETTE = "selected_silhouette";

    private BodyMapSilhouetteStore() {
    }

    public enum BodySilhouette {
        MALE("MALE"),
        FEMALE("FEMALE");

        @NonNull
        public final String key;

        BodySilhouette(@NonNull String key) {
            this.key = key;
        }

        @Nullable
        public static BodySilhouette fromKeyNullable(@Nullable String raw) {
            if (raw == null) {
                return null;
            }
            String clean = raw.trim();
            if ("FEMALE".equalsIgnoreCase(clean)) {
                return FEMALE;
            }
            if ("MALE".equalsIgnoreCase(clean)) {
                return MALE;
            }
            return null;
        }

        @NonNull
        public static BodySilhouette fromKey(@Nullable String raw) {
            BodySilhouette parsed = fromKeyNullable(raw);
            return parsed != null ? parsed : MALE;
        }
    }

    /**
     * Pure JVM-testable resolution rule: manual map preference wins; otherwise falls back to
     * anthropometric profile gender.
     */
    @NonNull
    public static BodySilhouette resolveInitial(
            @Nullable String savedMapPreference,
            @Nullable AnthropometricProfileStore.Gender anthropometricGender) {
        BodySilhouette manual = BodySilhouette.fromKeyNullable(savedMapPreference);
        if (manual != null) {
            return manual;
        }
        return anthropometricGender == AnthropometricProfileStore.Gender.FEMALE
                ? BodySilhouette.FEMALE
                : BodySilhouette.MALE;
    }

    @NonNull
    public static BodySilhouette load(@NonNull Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String saved = prefs.getString(KEY_SILHOUETTE, null);
        AnthropometricProfileStore.Profile profile = AnthropometricProfileStore.load(context);
        return resolveInitial(saved, profile.gender);
    }

    public static void save(@NonNull Context context, @NonNull BodySilhouette silhouette) {
        context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_SILHOUETTE, silhouette.key)
                .apply();
    }
}
