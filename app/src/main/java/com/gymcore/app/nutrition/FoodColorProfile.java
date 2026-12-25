package com.gymcore.app.nutrition;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

public enum FoodColorProfile {
    RED_SAUCE,
    GREEN_SAUCE,
    BROWN_BEAN_MEAT,
    GOLDEN_BAKED,
    WHITE_DAIRY,
    FRESH_GREEN,
    NEUTRAL;

    @NonNull
    public static FoodColorProfile fromRaw(@Nullable String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return NEUTRAL;
        }
        String normalized = raw.trim().toUpperCase(Locale.US);
        for (FoodColorProfile profile : values()) {
            if (profile.name().equals(normalized)) {
                return profile;
            }
        }
        return NEUTRAL;
    }
}
