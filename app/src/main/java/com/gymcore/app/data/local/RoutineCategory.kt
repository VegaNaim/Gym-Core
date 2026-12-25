package com.gymcore.app.data.local

import androidx.annotation.StringRes
import com.gymcore.app.R
import java.util.Locale

enum class RoutineCategory(
    val storageValue: String,
    @StringRes val labelRes: Int
) {
    NONE("", R.string.routine_cat_none),
    FUERZA("Fuerza", R.string.routine_cat_strength),
    HIPERTROFIA("Hipertrofia", R.string.routine_cat_hypertrophy),
    PUSH_PULL_LEGS("Push/Pull/Legs", R.string.routine_cat_ppl),
    FULL_BODY("Full Body", R.string.routine_cat_full_body),
    CARDIO("Cardio", R.string.routine_cat_cardio),
    CASA("Casa", R.string.routine_cat_home);

    companion object {
        @JvmStatic
        fun fromRaw(raw: String?): RoutineCategory {
            if (raw.isNullOrBlank()) return NONE
            val clean = raw.trim()
            values().firstOrNull {
                it.storageValue.equals(clean, ignoreCase = true) ||
                    it.name.equals(clean, ignoreCase = true)
            }?.let { return it }

            val lower = clean.lowercase(Locale.US)
            return when {
                lower.contains("fuerza") || lower.contains("strength") || lower.contains("power") -> FUERZA
                lower.contains("hipertrof") || lower.contains("hypertroph") || lower.contains("muscle") ||
                    lower.contains("upper") || lower.contains("torso") || lower.contains("pierna") -> HIPERTROFIA
                lower.contains("ppl") || lower.contains("push") || lower.contains("pull") -> PUSH_PULL_LEGS
                lower.contains("full") || lower.contains("cuerpo completo") -> FULL_BODY
                lower.contains("cardio") || lower.contains("hiit") || lower.contains("acondicion") ||
                    lower.contains("condit") -> CARDIO
                lower.contains("casa") || lower.contains("home") || lower.contains("calisten") ||
                    lower.contains("bodyweight") -> CASA
                else -> NONE
            }
        }

        @JvmStatic
        fun selectableCategories(): Array<RoutineCategory> =
            arrayOf(FUERZA, HIPERTROFIA, PUSH_PULL_LEGS, FULL_BODY, CARDIO, CASA)
    }
}
