package com.gymcore.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExerciseMediaLoaderTest {

    @Test
    fun noLongerProducesExternalWebpOrGifCandidates() {
        assertTrue(
            ExerciseMediaLoader.buildCandidateFileNames("bench_press", "BENCH_PRESS_FLAT").isEmpty()
        )
        assertTrue(ExerciseMediaLoader.buildCandidateFileNames(null, "").isEmpty())
    }

    @Test
    fun detectsFormatsCleanlyForCompatibility() {
        assertEquals(
            ExerciseMediaLoader.MediaFormat.LOTTIE_JSON,
            ExerciseMediaLoader.detectFormat("BENCH_PRESS_FLAT.JSON")
        )
        assertEquals(
            ExerciseMediaLoader.MediaFormat.ANIMATED_WEBP,
            ExerciseMediaLoader.detectFormat("bench_press_flat.webp")
        )
        assertEquals(
            ExerciseMediaLoader.MediaFormat.ANIMATED_GIF,
            ExerciseMediaLoader.detectFormat("bench_press_flat.gif")
        )
    }
}
