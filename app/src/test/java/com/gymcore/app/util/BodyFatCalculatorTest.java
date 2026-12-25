package com.gymcore.app.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import com.gymcore.app.util.AnthropometricProfileStore.Gender;
import com.gymcore.app.util.AnthropometricProfileStore.Profile;

import org.junit.Test;

public class BodyFatCalculatorTest {

    @Test
    public void calculatesUsNavySealFormulaAccuratelyForMaleAndFemale() {
        // Male: height = 180 cm, neck = 39 cm, waist = 86 cm
        // Expected: 495 / (1.0324 - 0.19077 * log10(47) + 0.15456 * log10(180)) - 450
        double expectedMale = (495.0 / (1.0324
                - 0.19077 * Math.log10(86.0 - 39.0)
                + 0.15456 * Math.log10(180.0))) - 450.0;
        Double maleNavy = BodyFatCalculator.calculateUsNavyPercent(
                Gender.MALE, 180.0, 39.0, 86.0, null);
        assertNotNull(maleNavy);
        assertEquals(Math.round(expectedMale * 10.0) / 10.0, maleNavy, 0.001);

        // Female: height = 165 cm, neck = 33 cm, waist = 74 cm, hip = 98 cm
        // Expected: 495 / (1.29579 - 0.35004 * log10(74 + 98 - 33) + 0.22100 * log10(165)) - 450
        double expectedFemale = (495.0 / (1.29579
                - 0.35004 * Math.log10(74.0 + 98.0 - 33.0)
                + 0.22100 * Math.log10(165.0))) - 450.0;
        Double femaleNavy = BodyFatCalculator.calculateUsNavyPercent(
                Gender.FEMALE, 165.0, 33.0, 74.0, 98.0);
        assertNotNull(femaleNavy);
        assertEquals(Math.round(expectedFemale * 10.0) / 10.0, femaleNavy, 0.001);
    }

    @Test
    public void calculatesClassicalDeurenbergFormulaAndBmiForMaleAndFemale() {
        // Male: 80 kg, 180 cm -> BMI = 80 / 3.24 = 24.691358..., age = 30
        // BF% = 1.20 * BMI + 0.23 * 30 - 10.8 * 1 - 5.4 = 20.3296 -> 20.3
        Double maleClassic = BodyFatCalculator.calculateClassicDeurenbergPercent(
                Gender.MALE, 80.0, 180.0, 30);
        assertNotNull(maleClassic);
        assertEquals(20.3, maleClassic, 0.001);

        // Female: 60 kg, 165 cm -> BMI = 60 / 2.7225 = 22.038567..., age = 28
        // BF% = 1.20 * BMI + 0.23 * 28 - 0 - 5.4 = 27.486 -> 27.5
        Double femaleClassic = BodyFatCalculator.calculateClassicDeurenbergPercent(
                Gender.FEMALE, 60.0, 165.0, 28);
        assertNotNull(femaleClassic);
        assertEquals(27.5, femaleClassic, 0.001);

        Profile p = new Profile(180.0, 30, Gender.MALE);
        BodyFatCalculator.Estimate both = BodyFatCalculator.computeBoth(p, 80.0, 39.0, 86.0, null);
        assertNotNull(both.navySealPercent);
        assertNotNull(both.classicDeurenbergPercent);
        assertNotNull(both.bmi);
        assertEquals(24.7, both.bmi, 0.001);
    }

    @Test
    public void returnsNullInsteadOfNaNWhenInputsMissingOrOutOfDomain() {
        // Waist <= neck would make log10(<=0) = NaN/Infinity -> MUST return null
        assertNull(BodyFatCalculator.calculateUsNavyPercent(Gender.MALE, 180.0, 40.0, 40.0, null));
        assertNull(BodyFatCalculator.calculateUsNavyPercent(Gender.MALE, 180.0, 42.0, 38.0, null));

        // Female missing hip -> MUST return null
        assertNull(BodyFatCalculator.calculateUsNavyPercent(Gender.FEMALE, 165.0, 33.0, 74.0, null));

        // Invalid height / age / weight -> MUST return null
        assertNull(BodyFatCalculator.calculateUsNavyPercent(Gender.MALE, 0.0, 39.0, 86.0, null));
        assertNull(BodyFatCalculator.calculateClassicDeurenbergPercent(Gender.MALE, 80.0, 180.0, 0));
        assertNull(BodyFatCalculator.calculateClassicDeurenbergPercent(Gender.MALE, null, 180.0, 30));
    }

    @Test
    public void convertsHeightBetweenMetricAndImperialAccurately() {
        double cm = AnthropometricProfileStore.feetInchesToCm(5, 11.0);
        assertEquals(180.34, cm, 0.01);
        assertEquals(5, AnthropometricProfileStore.cmToWholeFeet(cm));
        assertEquals(11.0, AnthropometricProfileStore.cmToRemainingInches(cm), 0.05);
    }
}
