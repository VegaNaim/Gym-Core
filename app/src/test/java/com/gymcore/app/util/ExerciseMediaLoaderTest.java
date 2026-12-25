package com.gymcore.app.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class ExerciseMediaLoaderTest {

    @Test
    public void buildsExpectedUniversalPriorityWebpThenGifThenLottie() {
        List<String> candidates = ExerciseMediaLoader.buildCandidateFileNames(
                "bench_press", "BENCH_PRESS_FLAT");

        assertEquals(Arrays.asList(
                "bench_press_flat.webp",
                "bench_press.webp",
                "bench_press_flat.gif",
                "bench_press.gif",
                "bench_press_flat.json",
                "bench_press.json"
        ), candidates);
    }

    @Test
    public void detectsLottieWebpAndGifFormatsAccurately() {
        assertEquals(ExerciseMediaLoader.MediaFormat.LOTTIE_JSON,
                ExerciseMediaLoader.detectFormat("BENCH_PRESS_FLAT.JSON"));
        assertEquals(ExerciseMediaLoader.MediaFormat.ANIMATED_WEBP,
                ExerciseMediaLoader.detectFormat("bench_press_flat.webp"));
        assertEquals(ExerciseMediaLoader.MediaFormat.ANIMATED_GIF,
                ExerciseMediaLoader.detectFormat("bench_press_flat.gif"));
    }

    @Test
    public void handlesNullAndEmptyInputsWithoutDuplicates() {
        assertTrue(ExerciseMediaLoader.buildCandidateFileNames(null, "").isEmpty());
        assertEquals(Arrays.asList("dips.webp", "dips.gif", "dips.json"),
                ExerciseMediaLoader.buildCandidateFileNames("DIPS", "dips"));
    }
}
