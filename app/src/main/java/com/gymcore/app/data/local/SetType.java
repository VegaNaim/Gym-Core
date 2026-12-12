package com.gymcore.app.data.local;

import java.util.Locale;

public enum SetType {
    NORMAL("Efectiva"),
    WARMUP("Calentamiento"),
    FAILURE("Al fallo"),
    DROPSET("Drop Set");

    private final String label;

    SetType(String label) {
        this.label = label;
    }

    public String displayName() {
        return name() + " / " + label;
    }

    public SetType next() {
        SetType[] types = values();
        return types[(ordinal() + 1) % types.length];
    }

    public static SetType fromValue(String value) {
        if (value == null) {
            return NORMAL;
        }
        try {
            return valueOf(value.trim().toUpperCase(Locale.US));
        } catch (IllegalArgumentException exception) {
            return NORMAL;
        }
    }
}
