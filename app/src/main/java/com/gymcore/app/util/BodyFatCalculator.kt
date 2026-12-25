package com.gymcore.app.util

import com.gymcore.app.util.AnthropometricProfileStore.Gender
import kotlin.math.log10
import kotlin.math.roundToLong

/**
 * Pure JVM-testable body fat percentage calculator supporting two explicit peer-reviewed methods:
 *
 * 1) U.S. Navy / Navy SEAL Circumference Method (Hodgdon & Beckett, 1984 — base-10 logarithm, cm)
 * 2) Classical BMI Method (Deurenberg et al., 1991)
 */
object BodyFatCalculator {

    const val MIN_VALID_BF_PERCENT = 2.0
    const val MAX_VALID_BF_PERCENT = 70.0

    class Estimate(
        @JvmField val navySealPercent: Double?,
        @JvmField val classicDeurenbergPercent: Double?,
        @JvmField val bmi: Double?
    )

    @JvmStatic
    fun calculateBmi(weightKg: Double?, heightCm: Double): Double? {
        if (weightKg == null || !weightKg.isFinite() || weightKg < 20.0 || weightKg > 400.0) return null
        if (!heightCm.isFinite() || heightCm < 100.0 || heightCm > 250.0) return null
        val heightM = heightCm / 100.0
        val bmi = weightKg / (heightM * heightM)
        return if (bmi.isFinite()) roundOneDecimal(bmi) else null
    }

    @JvmStatic
    fun calculateUsNavyPercent(
        gender: Gender,
        heightCm: Double,
        neckCm: Double?,
        waistCm: Double?,
        hipCm: Double?
    ): Double? {
        if (!heightCm.isFinite() || heightCm < 100.0 || heightCm > 250.0) return null
        if (neckCm == null || waistCm == null || !neckCm.isFinite() || !waistCm.isFinite() ||
            neckCm < 15.0 || waistCm < 35.0
        ) {
            return null
        }

        val denom = if (gender == Gender.MALE) {
            val diff = waistCm - neckCm
            if (diff <= 1.0) return null
            1.0324 - (0.19077 * log10(diff)) + (0.15456 * log10(heightCm))
        } else {
            if (hipCm == null || !hipCm.isFinite() || hipCm < 45.0) return null
            val sumDiff = waistCm + hipCm - neckCm
            if (sumDiff <= 1.0) return null
            1.29579 - (0.35004 * log10(sumDiff)) + (0.22100 * log10(heightCm))
        }

        if (!denom.isFinite() || denom <= 0.1) return null
        val bf = (495.0 / denom) - 450.0
        if (!bf.isFinite() || bf < MIN_VALID_BF_PERCENT || bf > MAX_VALID_BF_PERCENT) return null
        return roundOneDecimal(bf)
    }

    @JvmStatic
    fun calculateClassicDeurenbergPercent(
        gender: Gender,
        weightKg: Double?,
        heightCm: Double,
        ageYears: Int
    ): Double? {
        if (ageYears < 12 || ageYears > 110) return null
        val rawBmi = calculateRawBmi(weightKg, heightCm) ?: return null
        val sexFactor = if (gender == Gender.MALE) 1.0 else 0.0
        val bf = (1.20 * rawBmi) + (0.23 * ageYears) - (10.8 * sexFactor) - 5.4
        if (!bf.isFinite() || bf < MIN_VALID_BF_PERCENT || bf > MAX_VALID_BF_PERCENT) return null
        return roundOneDecimal(bf)
    }

    @JvmStatic
    fun computeBoth(
        profile: AnthropometricProfileStore.Profile,
        weightKg: Double?,
        neckCm: Double?,
        waistCm: Double?,
        hipCm: Double?
    ): Estimate {
        val navy = calculateUsNavyPercent(profile.gender, profile.heightCm, neckCm, waistCm, hipCm)
        val classic = calculateClassicDeurenbergPercent(
            profile.gender, weightKg, profile.heightCm, profile.ageYears
        )
        val bmi = calculateBmi(weightKg, profile.heightCm)
        return Estimate(navy, classic, bmi)
    }

    private fun calculateRawBmi(weightKg: Double?, heightCm: Double): Double? {
        if (weightKg == null || !weightKg.isFinite() || weightKg < 20.0 || weightKg > 400.0) return null
        if (!heightCm.isFinite() || heightCm < 100.0 || heightCm > 250.0) return null
        val heightM = heightCm / 100.0
        val bmi = weightKg / (heightM * heightM)
        return if (bmi.isFinite()) bmi else null
    }

    private fun roundOneDecimal(value: Double): Double = (value * 10.0).roundToLong() / 10.0
}
