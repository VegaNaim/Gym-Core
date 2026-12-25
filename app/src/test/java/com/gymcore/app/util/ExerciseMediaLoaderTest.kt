package com.gymcore.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExerciseMediaLoaderTest {

    @Test
    fun buildsExpectedUniversalPriorityWebpThenGifThenLottie() {
        val candidates = ExerciseMediaLoader.buildCandidateFileNames(
            "bench_press", "BENCH_PRESS_FLAT"
        )

        assertEquals(
            listOf(
                "bench_press_flat.webp",
                "bench_press.webp",
                "bench_press_flat.gif",
                "bench_press.gif",
                "bench_press_flat.json",
                "bench_press.json"
            ),
            candidates
        )
    }

    @Test
    fun detectsLottieWebpAndGifFormatsAccurately() {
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

    @Test
    fun handlesNullAndEmptyInputsWithoutDuplicates() {
        assertTrue(ExerciseMediaLoader.buildCandidateFileNames(null, "").isEmpty())
        assertEquals(
            listOf("dips.webp", "dips.gif", "dips.json"),
            ExerciseMediaLoader.buildCandidateFileNames("DIPS", "dips")
        )
    }
}
