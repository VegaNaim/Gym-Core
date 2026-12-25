package com.gymcore.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Paths

class PresetRoutineLoaderTest {

    @Test
    fun presetRoutinesAssetHasValidCategoriesBilingualFieldsAndNoCommasInExercises() {
        var assetPath = Paths.get("src", "main", "assets", PresetRoutineLoader.ASSET_FILE_NAME)
        if (!Files.exists(assetPath)) {
            assetPath = Paths.get("app", "src", "main", "assets", PresetRoutineLoader.ASSET_FILE_NAME)
        }
        val rawJson = String(Files.readAllBytes(assetPath), StandardCharsets.UTF_8)

        val catalog = PresetRoutineLoader.parseJson(rawJson)
        assertTrue("Expected at least 8 preset routines", catalog.routines.size >= 8)

        val expectedCategories = setOf(
            "strength_hypertrophy", "ppl", "upper_lower", "full_body", "home_dumbbells"
        )
        val foundCategoryIds = HashSet<String?>()
        for (category in catalog.categories) {
            foundCategoryIds.add(category.id)
            assertFalse(category.nameEs!!.isEmpty())
            assertFalse(category.nameEn!!.isEmpty())
        }
        assertEquals(expectedCategories, foundCategoryIds)

        val allowedLevels = setOf("beginner", "intermediate", "advanced")
        val routineIds = HashSet<String?>()
        for (routine in catalog.routines) {
            assertTrue("Duplicate routine id: ${routine.id}", routineIds.add(routine.id))
            assertTrue("Unknown category: ${routine.categoryId}", expectedCategories.contains(routine.categoryId))
            assertTrue("Invalid level: ${routine.level}", allowedLevels.contains(routine.level))
            assertTrue("daysPerWeek must be positive", routine.daysPerWeek in 1..7)
            assertFalse(routine.getLocalizedName(false)!!.isEmpty())
            assertFalse(routine.getLocalizedName(true)!!.isEmpty())
            assertFalse(routine.getLocalizedDescription(false)!!.isEmpty())
            assertFalse(routine.getLocalizedDescription(true)!!.isEmpty())
            assertTrue("Routine must have exercises: ${routine.id}", routine.exercises.size >= 4)

            val esNames = routine.getLocalizedExerciseNames(false)
            val enNames = routine.getLocalizedExerciseNames(true)
            assertEquals(routine.exercises.size, esNames.size)
            assertEquals(routine.exercises.size, enNames.size)

            for (ex in routine.exercises) {
                assertFalse("Spanish exercise name must not contain commas: ${ex.nameEs}", ex.nameEs!!.contains(","))
                assertFalse("English exercise name must not contain commas: ${ex.nameEn}", ex.nameEn!!.contains(","))
                assertFalse(ex.sets!!.isEmpty())
                assertTrue("Rest seconds must be positive", ex.restSeconds in 15..600)
            }
        }

        val first = catalog.routines[0]
        assertNotEquals(first.getLocalizedName(false), first.getLocalizedName(true))
    }
}
