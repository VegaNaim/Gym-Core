package com.gymcore.app.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.gymcore.app.util.AnthropometricProfileStore.Gender;

/**
 * Pure JVM-testable body fat percentage calculator supporting two explicit peer-reviewed methods:
 *
 * 1) U.S. Navy / Navy SEAL Circumference Method (Hodgdon &amp; Beckett, 1984 — base-10 logarithm, cm):
 *    - Male:   495 / (1.0324  - 0.19077 * log10(waist - neck) + 0.15456 * log10(height)) - 450
 *    - Female: 495 / (1.29579 - 0.35004 * log10(waist + hip - neck) + 0.22100 * log10(height)) - 450
 *
 * 2) Classical BMI Method (Deurenberg et al., 1991):
 *    - BMI = weightKg / (heightM^2)
 *    - BF% = 1.20 * BMI + 0.23 * ageYears - 10.8 * (male ? 1 : 0) - 5.4
 *
 * Returns {@code null} whenever required inputs are missing or violate equation domains
 * (never emits NaN, Infinity, or out-of-range guesses).
 */
public final class BodyFatCalculator {

    public static final double MIN_VALID_BF_PERCENT = 2.0;
    public static final double MAX_VALID_BF_PERCENT = 70.0;

    private BodyFatCalculator() {
    }

    public static final class Estimate {
        @Nullable
        public final Double navySealPercent;
        @Nullable
        public final Double classicDeurenbergPercent;
        @Nullable
        public final Double bmi;

        public Estimate(@Nullable Double navySealPercent,
                        @Nullable Double classicDeurenbergPercent,
                        @Nullable Double bmi) {
            this.navySealPercent = navySealPercent;
            this.classicDeurenbergPercent = classicDeurenbergPercent;
            this.bmi = bmi;
        }
    }

    @Nullable
    public static Double calculateBmi(@Nullable Double weightKg, double heightCm) {
        if (weightKg == null || !Double.isFinite(weightKg) || weightKg < 20.0 || weightKg > 400.0) {
            return null;
        }
        if (!Double.isFinite(heightCm) || heightCm < 100.0 || heightCm > 250.0) {
            return null;
        }
        double heightM = heightCm / 100.0;
        double bmi = weightKg / (heightM * heightM);
        return Double.isFinite(bmi) ? roundOneDecimal(bmi) : null;
    }

    @Nullable
    public static Double calculateUsNavyPercent(@NonNull Gender gender,
                                                double heightCm,
                                                @Nullable Double neckCm,
                                                @Nullable Double waistCm,
                                                @Nullable Double hipCm) {
        if (!Double.isFinite(heightCm) || heightCm < 100.0 || heightCm > 250.0) {
            return null;
        }
        if (neckCm == null || waistCm == null
                || !Double.isFinite(neckCm) || !Double.isFinite(waistCm)
                || neckCm < 15.0 || waistCm < 35.0) {
            return null;
        }

        double denom;
        if (gender == Gender.MALE) {
            double diff = waistCm - neckCm;
            if (diff <= 1.0) {
                return null;
            }
            denom = 1.0324 - (0.19077 * Math.log10(diff)) + (0.15456 * Math.log10(heightCm));
        } else {
            if (hipCm == null || !Double.isFinite(hipCm) || hipCm < 45.0) {
                return null;
            }
            double sumDiff = waistCm + hipCm - neckCm;
            if (sumDiff <= 1.0) {
                return null;
            }
            denom = 1.29579 - (0.35004 * Math.log10(sumDiff)) + (0.22100 * Math.log10(heightCm));
        }

        if (!Double.isFinite(denom) || denom <= 0.1) {
            return null;
        }
        double bf = (495.0 / denom) - 450.0;
        if (!Double.isFinite(bf) || bf < MIN_VALID_BF_PERCENT || bf > MAX_VALID_BF_PERCENT) {
            return null;
        }
        return roundOneDecimal(bf);
    }

    @Nullable
    public static Double calculateClassicDeurenbergPercent(@NonNull Gender gender,
                                                           @Nullable Double weightKg,
                                                           double heightCm,
                                                           int ageYears) {
        if (ageYears < 12 || ageYears > 110) {
            return null;
        }
        Double rawBmi = calculateRawBmi(weightKg, heightCm);
        if (rawBmi == null) {
            return null;
        }
        double sexFactor = (gender == Gender.MALE) ? 1.0 : 0.0;
        double bf = (1.20 * rawBmi) + (0.23 * ageYears) - (10.8 * sexFactor) - 5.4;
        if (!Double.isFinite(bf) || bf < MIN_VALID_BF_PERCENT || bf > MAX_VALID_BF_PERCENT) {
            return null;
        }
        return roundOneDecimal(bf);
    }

    @NonNull
    public static Estimate computeBoth(@NonNull AnthropometricProfileStore.Profile profile,
                                       @Nullable Double weightKg,
                                       @Nullable Double neckCm,
                                       @Nullable Double waistCm,
                                       @Nullable Double hipCm) {
        Double navy = calculateUsNavyPercent(
                profile.gender, profile.heightCm, neckCm, waistCm, hipCm);
        Double classic = calculateClassicDeurenbergPercent(
                profile.gender, weightKg, profile.heightCm, profile.ageYears);
        Double bmi = calculateBmi(weightKg, profile.heightCm);
        return new Estimate(navy, classic, bmi);
    }

    @Nullable
    private static Double calculateRawBmi(@Nullable Double weightKg, double heightCm) {
        if (weightKg == null || !Double.isFinite(weightKg) || weightKg < 20.0 || weightKg > 400.0) {
            return null;
        }
        if (!Double.isFinite(heightCm) || heightCm < 100.0 || heightCm > 250.0) {
            return null;
        }
        double heightM = heightCm / 100.0;
        double bmi = weightKg / (heightM * heightM);
        return Double.isFinite(bmi) ? bmi : null;
    }

    private static double roundOneDecimal(double value) {
        return Math.round(value * 10.0) / 10.0;
    }
}
