package com.gymcore.app.data.local;

import androidx.annotation.StringRes;

import com.gymcore.app.R;

public enum MealType {
    DESAYUNO("Desayuno", R.string.meal_type_breakfast),
    COMIDA("Comida", R.string.meal_type_lunch),
    CENA("Cena", R.string.meal_type_dinner),
    SNACK("Snack", R.string.meal_type_snack);

    private final String label;
    @StringRes
    private final int labelRes;

    MealType(String label, @StringRes int labelRes) {
        this.label = label;
        this.labelRes = labelRes;
    }

    public String getLabel() {
        return label;
    }

    @StringRes
    public int getLabelRes() {
        return labelRes;
    }
}
