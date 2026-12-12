package com.gymcore.app.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import com.gymcore.app.models.PresetRoutine;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class PresetRoutineLoaderTest {

    @Test
    public void presetRoutinesAssetHasValidCategoriesBilingualFieldsAndNoCommasInExercises() throws Exception {
        Path assetPath = Paths.get("src", "main", "assets", PresetRoutineLoader.ASSET_FILE_NAME);
        if (!Files.exists(assetPath)) {
            assetPath = Paths.get("app", "src", "main", "assets", PresetRoutineLoader.ASSET_FILE_NAME);
        }
        String rawJson = new String(Files.readAllBytes(assetPath), StandardCharsets.UTF_8);

        PresetRoutine.Catalog catalog = PresetRoutineLoader.parseJson(rawJson);

        assertTrue("Expected at least 8 preset routines", catalog.routines.size() >= 8);

        Set<String> expectedCategories = new HashSet<>(Arrays.asList(
                "strength_hypertrophy",
                "ppl",
                "upper_lower",
                "full_body",
                "home_dumbbells"
        ));
        Set<String> foundCategoryIds = new HashSet<>();
        for (PresetRoutine.PresetCategory category : catalog.categories) {
            foundCategoryIds.add(category.id);
            assertFalse(category.nameEs.isEmpty());
            assertFalse(category.nameEn.isEmpty());
        }
        assertEquals(expectedCategories, foundCategoryIds);

        Set<String> allowedLevels = new HashSet<>(Arrays.asList("beginner", "intermediate", "advanced"));
        Set<String> routineIds = new HashSet<>();
        for (PresetRoutine routine : catalog.routines) {
            assertTrue("Duplicate routine id: " + routine.id, routineIds.add(routine.id));
            assertTrue("Unknown category: " + routine.categoryId, expectedCategories.contains(routine.categoryId));
            assertTrue("Invalid level: " + routine.level, allowedLevels.contains(routine.level));
            assertTrue("daysPerWeek must be positive", routine.daysPerWeek >= 1 && routine.daysPerWeek <= 7);
            assertFalse(routine.getLocalizedName(false).isEmpty());
            assertFalse(routine.getLocalizedName(true).isEmpty());
            assertFalse(routine.getLocalizedDescription(false).isEmpty());
            assertFalse(routine.getLocalizedDescription(true).isEmpty());
            assertTrue("Routine must have exercises: " + routine.id, routine.exercises.size() >= 4);

            List<String> esNames = routine.getLocalizedExerciseNames(false);
            List<String> enNames = routine.getLocalizedExerciseNames(true);
            assertEquals(routine.exercises.size(), esNames.size());
            assertEquals(routine.exercises.size(), enNames.size());

            for (PresetRoutine.PresetExercise ex : routine.exercises) {
                assertFalse("Spanish exercise name must not contain commas: " + ex.nameEs,
                        ex.nameEs.contains(","));
                assertFalse("English exercise name must not contain commas: " + ex.nameEn,
                        ex.nameEn.contains(","));
                assertFalse(ex.sets.isEmpty());
                assertTrue("Rest seconds must be positive", ex.restSeconds >= 15 && ex.restSeconds <= 600);
            }
        }

        PresetRoutine first = catalog.routines.get(0);
        assertNotEquals(first.getLocalizedName(false), first.getLocalizedName(true));
    }
}
