package com.gymcore.app.util

import android.content.Context
import java.util.Locale
import kotlin.math.floor
import kotlin.math.max

/**
 * Local anthropometric profile (height in cm, age in years, biological sex for body-fat equations)
 * editable directly inside the Body Measurements modal.
 */
object AnthropometricProfileStore {

    private const val PREFS_NAME = "anthropometric_profile_v1"
    private const val KEY_HEIGHT_CM = "height_cm"
    private const val KEY_AGE_YEARS = "age_years"
    private const val KEY_GENDER = "gender"

    enum class Gender(@JvmField val key: String) {
        MALE("MALE"),
        FEMALE("FEMALE");

        companion object {
            @JvmStatic
            fun fromKey(raw: String?): Gender =
                if (raw != null && "FEMALE".equals(raw.trim(), ignoreCase = true)) FEMALE else MALE
        }
    }

    class Profile(
        heightCm: Double,
        ageYears: Int,
        @JvmField val gender: Gender
    ) {
        @JvmField
        val heightCm: Double = if (heightCm.isFinite() && heightCm > 0.0) heightCm else 0.0

        @JvmField
        val ageYears: Int = max(0, ageYears)

        fun hasValidHeight(): Boolean = heightCm in 100.0..250.0

        fun hasValidAge(): Boolean = ageYears in 12..110
    }

    @JvmStatic
    fun load(context: Context): Profile {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val height = prefs.getFloat(KEY_HEIGHT_CM, 0f).toDouble()
        val age = prefs.getInt(KEY_AGE_YEARS, 0)
        val gender = Gender.fromKey(prefs.getString(KEY_GENDER, Gender.MALE.key))
        return Profile(height, age, gender)
    }

    @JvmStatic
    fun save(context: Context, profile: Profile) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_HEIGHT_CM, profile.heightCm.toFloat())
            .putInt(KEY_AGE_YEARS, profile.ageYears)
            .putString(KEY_GENDER, profile.gender.key)
            .apply()
    }

    @JvmStatic
    fun feetInchesToCm(feet: Int, inches: Double): Double {
        val totalInches = (max(0, feet) * 12.0) + max(0.0, inches)
        return totalInches * 2.54
    }

    @JvmStatic
    fun cmToWholeFeet(cm: Double): Int {
        if (!cm.isFinite() || cm <= 0.0) return 0
        return floor((cm / 2.54) / 12.0).toInt()
    }

    @JvmStatic
    fun cmToRemainingInches(cm: Double): Double {
        if (!cm.isFinite() || cm <= 0.0) return 0.0
        val totalInches = cm / 2.54
        val feet = floor(totalInches / 12.0).toInt()
        return max(0.0, totalInches - (feet * 12.0))
    }

    @JvmStatic
    fun formatHeightDisplay(heightCm: Double, imperial: Boolean): String {
        if (!heightCm.isFinite() || heightCm <= 0.0) return "—"
        return if (imperial) {
            val ft = cmToWholeFeet(heightCm)
            val inches = cmToRemainingInches(heightCm)
            String.format(Locale.US, "%d' %.1f\"", ft, inches)
        } else {
            String.format(Locale.US, "%.1f cm", heightCm)
        }
    }
}
