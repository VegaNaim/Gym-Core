package com.gymcore.app.data.local;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.gymcore.app.R;

import java.util.Locale;

public enum RoutineCategory {
    NONE("", R.string.routine_cat_none),
    FUERZA("Fuerza", R.string.routine_cat_strength),
    HIPERTROFIA("Hipertrofia", R.string.routine_cat_hypertrophy),
    PUSH_PULL_LEGS("Push/Pull/Legs", R.string.routine_cat_ppl),
    FULL_BODY("Full Body", R.string.routine_cat_full_body),
    CARDIO("Cardio", R.string.routine_cat_cardio),
    CASA("Casa", R.string.routine_cat_home);

    private final String storageValue;
    @StringRes
    private final int labelRes;

    RoutineCategory(String storageValue, @StringRes int labelRes) {
        this.storageValue = storageValue;
        this.labelRes = labelRes;
    }

    @NonNull
    public String getStorageValue() {
        return storageValue;
    }

    @StringRes
    public int getLabelRes() {
        return labelRes;
    }

    @NonNull
    public static RoutineCategory fromRaw(@Nullable String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return NONE;
        }
        String clean = raw.trim();
        for (RoutineCategory cat : values()) {
            if (cat.storageValue.equalsIgnoreCase(clean) || cat.name().equalsIgnoreCase(clean)) {
                return cat;
            }
        }
        String lower = clean.toLowerCase(Locale.US);
        if (lower.contains("fuerza") || lower.contains("strength") || lower.contains("power")) {
            return FUERZA;
        }
        if (lower.contains("hipertrof") || lower.contains("hypertroph") || lower.contains("muscle")
                || lower.contains("upper") || lower.contains("torso") || lower.contains("pierna")) {
            return HIPERTROFIA;
        }
        if (lower.contains("ppl") || lower.contains("push") || lower.contains("pull")) {
            return PUSH_PULL_LEGS;
        }
        if (lower.contains("full") || lower.contains("cuerpo completo")) {
            return FULL_BODY;
        }
        if (lower.contains("cardio") || lower.contains("hiit") || lower.contains("acondicion")
                || lower.contains("condit")) {
            return CARDIO;
        }
        if (lower.contains("casa") || lower.contains("home") || lower.contains("calisten")
                || lower.contains("bodyweight")) {
            return CASA;
        }
        return NONE;
    }

    @NonNull
    public static RoutineCategory[] selectableCategories() {
        return new RoutineCategory[]{FUERZA, HIPERTROFIA, PUSH_PULL_LEGS, FULL_BODY, CARDIO, CASA};
    }
}
