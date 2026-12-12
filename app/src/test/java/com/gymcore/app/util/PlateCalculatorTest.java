package com.gymcore.app.util;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PlateCalculatorTest {

    @Test
    public void calculatesMetricPlatesPerSide() {
        PlateCalculator.Result result = PlateCalculator.calculate(70.0, PlateCalculator.Unit.KG);

        assertEquals(70.0, result.getAchievedWeight(), 0.0001);
        assertFalse(result.hasResidual());
        assertEquals(1, result.getPlatesPerSide().size());
        assertEquals(25.0, result.getPlatesPerSide().get(0).getWeight(), 0.0001);
        assertEquals(1, result.getPlatesPerSide().get(0).getCount());
    }

    @Test
    public void calculatesImperialPlatesPerSide() {
        PlateCalculator.Result result = PlateCalculator.calculate(135.0, PlateCalculator.Unit.LB);

        assertEquals(135.0, result.getAchievedWeight(), 0.0001);
        assertFalse(result.hasResidual());
        assertEquals(45.0, result.getPlatesPerSide().get(0).getWeight(), 0.0001);
        assertEquals(1, result.getPlatesPerSide().get(0).getCount());
    }

    @Test
    public void reportsWhenTargetIsBelowTheBar() {
        PlateCalculator.Result result = PlateCalculator.calculate(10.0, 20.0, PlateCalculator.Unit.KG);

        assertTrue(result.getPlatesPerSide().isEmpty());
        assertEquals(20.0, result.getAchievedWeight(), 0.0001);
        assertEquals(-10.0, result.getResidualWeight(), 0.0001);
        assertTrue(result.hasResidual());
    }

    @Test
    public void reportsUnfillableRemainderAfterLoadingTheClosestWeight() {
        PlateCalculator.Result result = PlateCalculator.calculate(71.0, 20.0, PlateCalculator.Unit.KG);

        assertEquals(70.0, result.getAchievedWeight(), 0.0001);
        assertEquals(1.0, result.getResidualWeight(), 0.0001);
        assertTrue(result.hasResidual());
    }
}
