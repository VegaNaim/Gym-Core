package com.gymcore.app.data.local;

public enum MealType {
    DESAYUNO("Desayuno"),
    COMIDA("Comida"),
    CENA("Cena"),
    SNACK("Snack");

    private final String label;

    MealType(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
