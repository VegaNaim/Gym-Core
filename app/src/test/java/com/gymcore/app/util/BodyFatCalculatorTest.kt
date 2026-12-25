package com.gymcore.app.util

import com.gymcore.app.util.AnthropometricProfileStore.Gender
import com.gymcore.app.util.AnthropometricProfileStore.Profile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.log10
import kotlin.math.roundToLong

class BodyFatCalculatorTest {

    @Test
    fun calculatesUsNavySealFormulaAccuratelyForMaleAndFemale() {
        val expectedMale = (495.0 / (1.0324 -
            0.19077 * log10(86.0 - 39.0) +
            0.15456 * log10(180.0))) - 450.0
        val maleNavy = BodyFatCalculator.calculateUsNavyPercent(Gender.MALE, 180.0, 39.0, 86.0, null)
        assertNotNull(maleNavy)
        assertEquals((expectedMale * 10.0).roundToLong() / 10.0, maleNavy!!, 0.001)

        val expectedFemale = (495.0 / (1.29579 -
            0.35004 * log10(74.0 + 98.0 - 33.0) +
            0.22100 * log10(165.0))) - 450.0
        val femaleNavy = BodyFatCalculator.calculateUsNavyPercent(Gender.FEMALE, 165.0, 33.0, 74.0, 98.0)
        assertNotNull(femaleNavy)
        assertEquals((expectedFemale * 10.0).roundToLong() / 10.0, femaleNavy!!, 0.001)
    }

    @Test
    fun calculatesClassicalDeurenbergFormulaAndBmiForMaleAndFemale() {
        val maleClassic = BodyFatCalculator.calculateClassicDeurenbergPercent(Gender.MALE, 80.0, 180.0, 30)
        assertNotNull(maleClassic)
        assertEquals(20.3, maleClassic!!, 0.001)

        val femaleClassic = BodyFatCalculator.calculateClassicDeurenbergPercent(Gender.FEMALE, 60.0, 165.0, 28)
        assertNotNull(femaleClassic)
        assertEquals(27.5, femaleClassic!!, 0.001)

        val p = Profile(180.0, 30, Gender.MALE)
        val both = BodyFatCalculator.computeBoth(p, 80.0, 39.0, 86.0, null)
        assertNotNull(both.navySealPercent)
        assertNotNull(both.classicDeurenbergPercent)
        assertNotNull(both.bmi)
        assertEquals(24.7, both.bmi!!, 0.001)
    }

    @Test
    fun returnsNullInsteadOfNaNWhenInputsMissingOrOutOfDomain() {
        assertNull(BodyFatCalculator.calculateUsNavyPercent(Gender.MALE, 180.0, 40.0, 40.0, null))
        assertNull(BodyFatCalculator.calculateUsNavyPercent(Gender.MALE, 180.0, 42.0, 38.0, null))
        assertNull(BodyFatCalculator.calculateUsNavyPercent(Gender.FEMALE, 165.0, 33.0, 74.0, null))
        assertNull(BodyFatCalculator.calculateUsNavyPercent(Gender.MALE, 0.0, 39.0, 86.0, null))
        assertNull(BodyFatCalculator.calculateClassicDeurenbergPercent(Gender.MALE, 80.0, 180.0, 0))
        assertNull(BodyFatCalculator.calculateClassicDeurenbergPercent(Gender.MALE, null, 180.0, 30))
    }

    @Test
    fun convertsHeightBetweenMetricAndImperialAccurately() {
        val cm = AnthropometricProfileStore.feetInchesToCm(5, 11.0)
        assertEquals(180.34, cm, 0.01)
        assertEquals(5, AnthropometricProfileStore.cmToWholeFeet(cm))
        assertEquals(11.0, AnthropometricProfileStore.cmToRemainingInches(cm), 0.05)
    }
}
