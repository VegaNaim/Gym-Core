package com.gymcore.app.data.local;

import androidx.annotation.StringRes;

import com.gymcore.app.R;

import java.util.Locale;

public enum SetType {
    NORMAL("Efectiva", R.string.set_type_normal),
    WARMUP("Calentamiento", R.string.set_type_warmup),
    FAILURE("Al fallo", R.string.set_type_failure),
    DROPSET("Drop set", R.string.set_type_dropset);

    private final String label;
    @StringRes
    private final int labelRes;

    SetType(String label, @StringRes int labelRes) {
        this.label = label;
        this.labelRes = labelRes;
    }

    public String displayName() {
        return label;
    }

    @StringRes
    public int getLabelRes() {
        return labelRes;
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
