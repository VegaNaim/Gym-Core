package com.gymcore.app.data.local

import androidx.annotation.StringRes
import com.gymcore.app.R
import java.util.Locale

enum class MealTag(
    val storageKey: String,
    @StringRes val labelRes: Int
) {
    NONE("", R.string.meal_tag_none),
    HIGH_PROTEIN("HIGH_PROTEIN", R.string.meal_tag_high_protein),
    PRE_WORKOUT("PRE_WORKOUT", R.string.meal_tag_pre_workout),
    POST_WORKOUT("POST_WORKOUT", R.string.meal_tag_post_workout),
    LIGHT("LIGHT", R.string.meal_tag_light),
    FREE("FREE", R.string.meal_tag_free);

    companion object {
        @JvmStatic
        fun fromRaw(raw: String?): MealTag {
            if (raw.isNullOrBlank()) return NONE
            val clean = raw.trim().uppercase(Locale.US)
            values().firstOrNull {
                it.storageKey.equals(clean, ignoreCase = true) ||
                    it.name.equals(clean, ignoreCase = true)
            }?.let { return it }

            val lower = raw.trim().lowercase(Locale.US)
            return when {
                lower.contains("prote") -> HIGH_PROTEIN
                lower.contains("pre") -> PRE_WORKOUT
                lower.contains("post") -> POST_WORKOUT
                lower.contains("liger") || lower.contains("light") -> LIGHT
                lower.contains("libre") || lower.contains("free") -> FREE
                else -> NONE
            }
        }

        @JvmStatic
        fun selectableTags(): Array<MealTag> =
            arrayOf(HIGH_PROTEIN, PRE_WORKOUT, POST_WORKOUT, LIGHT, FREE)
    }
}
