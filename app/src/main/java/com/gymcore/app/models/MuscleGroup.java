package com.gymcore.app.models;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.gymcore.app.R;

import java.util.Locale;

/**
 * Canonical normalized muscle groups shared across exercises_catalog.json (v5),
 * custom exercise assignments, effective-set analytics (1.0 primary / 0.5 secondary / 0 warmup),
 * and the interactive Front &amp; Back BodyMuscleMapView.
 */
public enum MuscleGroup {
    CHEST("CHEST", R.string.muscle_group_chest, true, false),
    UPPER_BACK_LATS("UPPER_BACK_LATS", R.string.muscle_group_upper_back_lats, false, true),
    LOWER_BACK("LOWER_BACK", R.string.muscle_group_lower_back, false, true),
    FRONT_DELTS("FRONT_DELTS", R.string.muscle_group_front_delts, true, false),
    SIDE_DELTS("SIDE_DELTS", R.string.muscle_group_side_delts, true, true),
    REAR_DELTS("REAR_DELTS", R.string.muscle_group_rear_delts, false, true),
    BICEPS("BICEPS", R.string.muscle_group_biceps, true, false),
    TRICEPS("TRICEPS", R.string.muscle_group_triceps, false, true),
    FOREARMS("FOREARMS", R.string.muscle_group_forearms, true, true),
    ABS_CORE("ABS_CORE", R.string.muscle_group_abs_core, true, false),
    GLUTES("GLUTES", R.string.muscle_group_glutes, false, true),
    QUADS("QUADS", R.string.muscle_group_quads, true, false),
    HAMSTRINGS("HAMSTRINGS", R.string.muscle_group_hamstrings, false, true),
    ADDUCTORS("ADDUCTORS", R.string.muscle_group_adductors, true, false),
    CALVES("CALVES", R.string.muscle_group_calves, true, true);

    @NonNull
    public final String key;
    @StringRes
    public final int labelRes;
    public final boolean visibleOnFront;
    public final boolean visibleOnBack;

    MuscleGroup(@NonNull String key, @StringRes int labelRes,
                boolean visibleOnFront, boolean visibleOnBack) {
        this.key = key;
        this.labelRes = labelRes;
        this.visibleOnFront = visibleOnFront;
        this.visibleOnBack = visibleOnBack;
    }

    @Nullable
    public static MuscleGroup fromKey(@Nullable String raw) {
        if (raw == null) {
            return null;
        }
        String clean = raw.trim().toUpperCase(Locale.US);
        if (clean.isEmpty()) {
            return null;
        }
        for (MuscleGroup group : values()) {
            if (group.key.equals(clean) || group.name().equals(clean)) {
                return group;
            }
        }
        return null;
    }
}
