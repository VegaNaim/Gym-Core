package com.gymcore.app.ui.view

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class ExerciseVectorMotionViewTest {

    @Test
    fun solvesTwoBoneIkPreservingExactSegmentLengths() {
        val out = FloatArray(2)
        val len1 = 36f
        val len2 = 36f
        ExerciseVectorMotionView.solveTwoBoneIK(98f, 115f, 118f, 98f, len1, len2, +1f, out)

        val d1 = hypot((out[0] - 98f).toDouble(), (out[1] - 115f).toDouble())
        val d2 = hypot((118f - out[0]).toDouble(), (98f - out[1]).toDouble())
        assertEquals(len1.toDouble(), d1, 0.25)
        assertEquals(len2.toDouble(), d2, 0.25)
        // Elbow bendSign=+1 on flat bench keeps elbow BELOW shoulder (greater Y in Canvas)
        assertTrue("Bench press elbow must bend downward, not toward head", out[1] > 115f)
    }

    @Test
    fun mapsAllDedicatedMotionTypesWithoutFallingBackToGeneric() {
        for (type in ExerciseVectorMotionView.MovementType.values()) {
            if (type == ExerciseVectorMotionView.MovementType.GENERIC_DUMBBELL) {
                continue
            }
            val resolved = ExerciseVectorMotionView.MovementType.fromMotionTypeOrFallback(type.name, "")
            assertEquals(type, resolved)
            assertNotEquals(ExerciseVectorMotionView.MovementType.GENERIC_DUMBBELL, resolved)
        }
    }
}
