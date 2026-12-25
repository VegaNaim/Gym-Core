package com.gymcore.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlateCalculatorTest {

    @Test
    fun calculatesMetricPlatesPerSide() {
        val result = PlateCalculator.calculate(70.0, PlateCalculator.Unit.KG)

        assertEquals(70.0, result.achievedWeight, 0.0001)
        assertFalse(result.hasResidual())
        assertEquals(1, result.platesPerSide.size)
        assertEquals(25.0, result.platesPerSide[0].weight, 0.0001)
        assertEquals(1, result.platesPerSide[0].count)
    }

    @Test
    fun calculatesImperialPlatesPerSide() {
        val result = PlateCalculator.calculate(135.0, PlateCalculator.Unit.LB)

        assertEquals(135.0, result.achievedWeight, 0.0001)
        assertFalse(result.hasResidual())
        assertEquals(45.0, result.platesPerSide[0].weight, 0.0001)
        assertEquals(1, result.platesPerSide[0].count)
    }

    @Test
    fun reportsWhenTargetIsBelowTheBar() {
        val result = PlateCalculator.calculate(10.0, 20.0, PlateCalculator.Unit.KG)

        assertTrue(result.platesPerSide.isEmpty())
        assertEquals(20.0, result.achievedWeight, 0.0001)
        assertEquals(-10.0, result.residualWeight, 0.0001)
        assertTrue(result.hasResidual())
    }

    @Test
    fun reportsUnfillableRemainderAfterLoadingTheClosestWeight() {
        val result = PlateCalculator.calculate(71.0, 20.0, PlateCalculator.Unit.KG)

        assertEquals(70.0, result.achievedWeight, 0.0001)
        assertEquals(1.0, result.residualWeight, 0.0001)
        assertTrue(result.hasResidual())
    }
}
