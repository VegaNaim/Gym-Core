package com.gymcore.app.nutrition

import java.util.Locale

enum class FoodColorProfile {
    RED_SAUCE,
    GREEN_SAUCE,
    BROWN_BEAN_MEAT,
    GOLDEN_BAKED,
    WHITE_DAIRY,
    FRESH_GREEN,
    NEUTRAL;

    companion object {
        @JvmStatic
        fun fromRaw(raw: String?): FoodColorProfile {
            if (raw.isNullOrBlank()) return NEUTRAL
            val normalized = raw.trim().uppercase(Locale.US)
            return values().firstOrNull { it.name == normalized } ?: NEUTRAL
        }
    }
}
