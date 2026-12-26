package com.gymcore.app.nutrition

import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.gymcore.app.R
import java.util.Locale

enum class FoodCategory(
    @DrawableRes val iconRes: Int,
    @StringRes val labelRes: Int,
    @ColorRes val accentColorRes: Int
) {
    PROTEIN(R.drawable.ic_food_protein, R.string.food_cat_protein, R.color.accent_workout),
    CARBS(R.drawable.ic_food_carbs, R.string.food_cat_carbs, R.color.accent_nutrition),
    VEGGIE_FRUIT(R.drawable.ic_food_veggie, R.string.food_cat_veggie, R.color.accent_nutrition),
    DAIRY(R.drawable.ic_food_dairy, R.string.food_cat_dairy, R.color.accent_analytics),
    MEAL(R.drawable.ic_food_meal, R.string.food_cat_meal, R.color.accent_nutrition),
    DRINK(R.drawable.ic_food_drink, R.string.food_cat_drink, R.color.accent_workout),
    SNACK(R.drawable.ic_food_snack, R.string.food_cat_snack, R.color.accent_pro);

    companion object {
        @JvmStatic
        fun fromRaw(raw: String?): FoodCategory {
            if (raw.isNullOrBlank()) return MEAL
            val normalized = raw.trim().uppercase(Locale.US)
            return values().firstOrNull { it.name == normalized } ?: MEAL
        }
    }
}
