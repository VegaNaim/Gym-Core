package com.gymcore.app.models

import androidx.annotation.StringRes
import com.gymcore.app.R
import java.util.Locale

/**
 * Canonical normalized muscle groups shared across exercises_catalog.json,
 * custom exercise assignments, effective-set analytics (1.0 primary / 0.5 secondary / 0 warmup),
 * and the interactive Front & Back BodyMuscleMapView.
 */
enum class MuscleGroup(
    @JvmField val key: String,
    @JvmField @StringRes val labelRes: Int,
    @JvmField val visibleOnFront: Boolean,
    @JvmField val visibleOnBack: Boolean
) {
    CHEST("CHEST", R.string.muscle_group_chest, true, false),
    FRONT_DELTS("FRONT_DELTS", R.string.muscle_group_front_delts, true, false),
    SIDE_DELTS("SIDE_DELTS", R.string.muscle_group_side_delts, true, true),
    REAR_DELTS("REAR_DELTS", R.string.muscle_group_rear_delts, false, true),
    TRAPS("TRAPS", R.string.muscle_group_traps, true, true),
    NECK("NECK", R.string.muscle_group_neck, true, true),
    LATS("LATS", R.string.muscle_group_lats, true, true),
    UPPER_BACK("UPPER_BACK", R.string.muscle_group_upper_back, false, true),
    LOWER_BACK("LOWER_BACK", R.string.muscle_group_lower_back, false, true),
    BICEPS("BICEPS", R.string.muscle_group_biceps, true, false),
    TRICEPS("TRICEPS", R.string.muscle_group_triceps, false, true),
    FOREARMS("FOREARMS", R.string.muscle_group_forearms, true, true),
    ABS_CORE("ABS_CORE", R.string.muscle_group_abs_core, true, false),
    OBLIQUES("OBLIQUES", R.string.muscle_group_obliques, true, false),
    GLUTES("GLUTES", R.string.muscle_group_glutes, false, true),
    QUADS("QUADS", R.string.muscle_group_quads, true, false),
    HAMSTRINGS("HAMSTRINGS", R.string.muscle_group_hamstrings, false, true),
    ADDUCTORS("ADDUCTORS", R.string.muscle_group_adductors, true, false),
    ABDUCTORS("ABDUCTORS", R.string.muscle_group_abductors, true, true),
    CALVES("CALVES", R.string.muscle_group_calves, true, true);

    companion object {
        @JvmStatic
        fun fromKey(raw: String?): MuscleGroup? {
            if (raw == null) return null
            val clean = raw.trim().uppercase(Locale.US)
            if (clean.isEmpty()) return null
            values().firstOrNull { it.key == clean || it.name == clean }?.let { return it }
            // Backward-compatible aliases for legacy saved preferences, backups, and catalogs
            return when (clean) {
                "UPPER_BACK_LATS", "BACK", "DORSALS" -> LATS
                "RHOMBOIDS", "MID_BACK" -> UPPER_BACK
                "TRAPEZIUS" -> TRAPS
                "SHOULDERS", "DELTS", "DELTOIDS" -> SIDE_DELTS
                "ABS", "CORE" -> ABS_CORE
                "HIP_ABDUCTORS", "GLUTE_MED", "GLUTEUS_MEDIUS" -> ABDUCTORS
                "HIP_ADDUCTORS" -> ADDUCTORS
                else -> null
            }
        }
    }
}
