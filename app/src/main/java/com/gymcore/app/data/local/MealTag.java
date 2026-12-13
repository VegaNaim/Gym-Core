package com.gymcore.app.data.local;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.gymcore.app.R;

import java.util.Locale;

public enum MealTag {
    NONE("", R.string.meal_tag_none),
    HIGH_PROTEIN("HIGH_PROTEIN", R.string.meal_tag_high_protein),
    PRE_WORKOUT("PRE_WORKOUT", R.string.meal_tag_pre_workout),
    POST_WORKOUT("POST_WORKOUT", R.string.meal_tag_post_workout),
    LIGHT("LIGHT", R.string.meal_tag_light),
    FREE("FREE", R.string.meal_tag_free);

    private final String storageKey;
    @StringRes
    private final int labelRes;

    MealTag(String storageKey, @StringRes int labelRes) {
        this.storageKey = storageKey;
        this.labelRes = labelRes;
    }

    @NonNull
    public String getStorageKey() {
        return storageKey;
    }

    @StringRes
    public int getLabelRes() {
        return labelRes;
    }

    @NonNull
    public static MealTag fromRaw(@Nullable String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return NONE;
        }
        String clean = raw.trim().toUpperCase(Locale.US);
        for (MealTag tag : values()) {
            if (tag.storageKey.equalsIgnoreCase(clean) || tag.name().equalsIgnoreCase(clean)) {
                return tag;
            }
        }
        String lower = raw.trim().toLowerCase(Locale.US);
        if (lower.contains("prote")) return HIGH_PROTEIN;
        if (lower.contains("pre")) return PRE_WORKOUT;
        if (lower.contains("post")) return POST_WORKOUT;
        if (lower.contains("liger") || lower.contains("light")) return LIGHT;
        if (lower.contains("libre") || lower.contains("free")) return FREE;
        return NONE;
    }

    @NonNull
    public static MealTag[] selectableTags() {
        return new MealTag[]{HIGH_PROTEIN, PRE_WORKOUT, POST_WORKOUT, LIGHT, FREE};
    }
}
