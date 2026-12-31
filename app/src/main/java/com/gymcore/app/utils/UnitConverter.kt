package com.gymcore.app.utils

import android.content.Context
import java.util.Locale

object UnitConverter {

    const val UNIT_KG = "KG"
    const val UNIT_LB = "LB"
    const val UNIT_CM = "CM"
    const val UNIT_IN = "IN"

    private const val KG_TO_LB = 2.20462262185
    private const val LB_TO_KG = 0.45359237
    private const val CM_TO_IN = 1.0 / 2.54
    private const val IN_TO_CM = 2.54

    private const val PREFS_NAME = "gym_core_prefs"
    private const val KEY_UNIT = "unit_system"
    private const val KEY_LENGTH_UNIT = "length_unit_system"

    @JvmStatic
    fun getPreferredUnit(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_UNIT, UNIT_KG) ?: UNIT_KG
    }

    @JvmStatic
    fun setPreferredUnit(context: Context, unit: String?) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_UNIT, if (UNIT_LB == unit) UNIT_LB else UNIT_KG).apply()
    }

    @JvmStatic
    fun getPreferredLengthUnit(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_LENGTH_UNIT, null)
        if (UNIT_CM == saved || UNIT_IN == saved) return saved
        return if (UNIT_LB == getPreferredUnit(context)) UNIT_IN else UNIT_CM
    }

    @JvmStatic
    fun setPreferredLengthUnit(context: Context, unit: String?) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_LENGTH_UNIT, if (UNIT_IN == unit) UNIT_IN else UNIT_CM).apply()
    }

    @JvmStatic
    fun fromStorageKg(weightKg: Double, unit: String?): Double =
        if (UNIT_LB.equals(unit, ignoreCase = true)) weightKg * KG_TO_LB else weightKg

    @JvmStatic
    fun toStorageKg(userInputWeight: Double, unit: String?): Double =
        if (UNIT_LB.equals(unit, ignoreCase = true)) userInputWeight * LB_TO_KG else userInputWeight

    @JvmStatic
    fun fromStorageCm(lengthCm: Double, lengthUnit: String?): Double =
        if (UNIT_IN.equals(lengthUnit, ignoreCase = true)) lengthCm * CM_TO_IN else lengthCm

    @JvmStatic
    fun toStorageCm(userInputLength: Double, lengthUnit: String?): Double =
        if (UNIT_IN.equals(lengthUnit, ignoreCase = true)) userInputLength * IN_TO_CM else userInputLength

    @JvmStatic
    fun formatWeight(weightKg: Double, unit: String?): String {
        val isLb = UNIT_LB.equals(unit, ignoreCase = true)
        val value = fromStorageKg(weightKg, unit)
        val suffix = if (isLb) "lb" else "kg"
        return String.format(Locale.US, "%.1f %s", value, suffix)
    }

    @JvmStatic
    fun formatLength(lengthCm: Double, lengthUnit: String?): String {
        val isIn = UNIT_IN.equals(lengthUnit, ignoreCase = true)
        val value = fromStorageCm(lengthCm, lengthUnit)
        val suffix = if (isIn) "in" else "cm"
        return String.format(Locale.US, "%.1f %s", value, suffix)
    }

    @JvmStatic
    fun calculateVolumeKg(weightKg: Double, reps: Int): Double =
        if (weightKg <= 0.0 || reps <= 0) 0.0 else weightKg * reps

    @JvmStatic
    fun calculateEpley1RMKg(weightKg: Double, reps: Int): Double = when {
        weightKg <= 0.0 || reps <= 0 -> 0.0
        reps == 1 -> weightKg
        else -> weightKg * (1.0 + (reps / 30.0))
    }

    @JvmStatic
    fun formatDuration(totalSeconds: Long): String {
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
    }
}
