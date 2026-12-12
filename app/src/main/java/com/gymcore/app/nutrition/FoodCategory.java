package com.gymcore.app.nutrition;

import androidx.annotation.ColorRes;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.gymcore.app.R;

import java.util.Locale;

public enum FoodCategory {
    PROTEIN(R.drawable.ic_food_protein, R.string.food_cat_protein, R.color.accent_workout),
    CARBS(R.drawable.ic_food_carbs, R.string.food_cat_carbs, R.color.accent_nutrition),
    VEGGIE_FRUIT(R.drawable.ic_food_veggie, R.string.food_cat_veggie, R.color.accent_nutrition),
    DAIRY(R.drawable.ic_food_dairy, R.string.food_cat_dairy, R.color.accent_analytics),
    MEAL(R.drawable.ic_food_meal, R.string.food_cat_meal, R.color.accent_nutrition),
    DRINK(R.drawable.ic_food_drink, R.string.food_cat_drink, R.color.accent_workout),
    SNACK(R.drawable.ic_food_snack, R.string.food_cat_snack, R.color.accent_pro);

    @DrawableRes
    private final int iconRes;
    @StringRes
    private final int labelRes;
    @ColorRes
    private final int accentColorRes;

    FoodCategory(@DrawableRes int iconRes, @StringRes int labelRes, @ColorRes int accentColorRes) {
        this.iconRes = iconRes;
        this.labelRes = labelRes;
        this.accentColorRes = accentColorRes;
    }

    @DrawableRes
    public int getIconRes() {
        return iconRes;
    }

    @StringRes
    public int getLabelRes() {
        return labelRes;
    }

    @ColorRes
    public int getAccentColorRes() {
        return accentColorRes;
    }

    @NonNull
    public static FoodCategory fromRaw(@Nullable String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return MEAL;
        }
        String normalized = raw.trim().toUpperCase(Locale.US);
        for (FoodCategory category : values()) {
            if (category.name().equals(normalized)) {
                return category;
            }
        }
        return MEAL;
    }
}
