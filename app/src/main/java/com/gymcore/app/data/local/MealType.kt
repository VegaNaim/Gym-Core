package com.gymcore.app.data.local

import androidx.annotation.StringRes
import com.gymcore.app.R

enum class MealType(
    val label: String,
    @StringRes val labelRes: Int
) {
    DESAYUNO("Desayuno", R.string.meal_type_breakfast),
    COMIDA("Comida", R.string.meal_type_lunch),
    CENA("Cena", R.string.meal_type_dinner),
    SNACK("Snack", R.string.meal_type_snack)
}
