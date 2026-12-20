package com.gymcore.app.ui.view;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ExerciseVectorMotionViewTest {

    @Test
    public void solvesTwoBoneIkPreservingExactSegmentLengths() {
        float[] out = new float[2];
        float len1 = 36f;
        float len2 = 36f;
        ExerciseVectorMotionView.solveTwoBoneIK(98f, 115f, 118f, 98f, len1, len2, +1f, out);

        double d1 = Math.hypot(out[0] - 98f, out[1] - 115f);
        double d2 = Math.hypot(118f - out[0], 98f - out[1]);
        assertEquals(len1, d1, 0.25);
        assertEquals(len2, d2, 0.25);
        // Elbow bendSign=+1 on flat bench keeps elbow BELOW shoulder (greater Y in Canvas)
        assertTrue("Bench press elbow must bend downward, not toward head", out[1] > 115f);
    }

    @Test
    public void mapsAllDedicatedMotionTypesWithoutFallingBackToGeneric() {
        for (ExerciseVectorMotionView.MovementType type : ExerciseVectorMotionView.MovementType.values()) {
            if (type == ExerciseVectorMotionView.MovementType.GENERIC_DUMBBELL) {
                continue;
            }
            ExerciseVectorMotionView.MovementType resolved =
                    ExerciseVectorMotionView.MovementType.fromMotionTypeOrFallback(type.name(), "");
            assertEquals(type, resolved);
            assertNotEquals(ExerciseVectorMotionView.MovementType.GENERIC_DUMBBELL, resolved);
        }
    }
}
