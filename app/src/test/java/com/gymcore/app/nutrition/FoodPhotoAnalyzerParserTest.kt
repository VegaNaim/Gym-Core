package com.gymcore.app.nutrition

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Paths

class FoodPhotoAnalyzerParserTest {

    @Test
    fun parsesCompactFourItemMixedPlateWithin256TokenBudget() {
        val compactJson = "{" +
            "\"isFood\":true," +
            "\"items\":[" +
            "{\"name\":\"Grilled chicken breast\",\"searchTerms\":[\"grilled chicken breast\",\"pechuga de pollo a la plancha\"],\"estimatedGrams\":180,\"confidence\":0.92}," +
            "{\"name\":\"White rice\",\"searchTerms\":[\"white rice\",\"arroz blanco\"],\"estimatedGrams\":150,\"confidence\":0.88}," +
            "{\"name\":\"Avocado\",\"searchTerms\":[\"avocado\",\"aguacate\"],\"estimatedGrams\":60,\"confidence\":0.85}," +
            "{\"name\":\"Black beans\",\"searchTerms\":[\"black beans\",\"frijoles negros\"],\"estimatedGrams\":100,\"confidence\":0.81}" +
            "]}"

        assertTrue(
            "Compact 4-item JSON should fit comfortably within 256 tokens, actual chars=${compactJson.length}",
            compactJson.length < 650
        )
        assertEquals(256, FoodVisionJsonValidator.MAX_OUTPUT_TOKENS)

        val parsed = FoodVisionJsonValidator.validateAndParse(compactJson)

        assertTrue(parsed.isFood)
        assertEquals(4, parsed.items.size)
        assertEquals("Grilled chicken breast", parsed.items[0].name)
        assertEquals(180, parsed.items[0].estimatedGrams)
        assertEquals(0.92, parsed.items[0].confidence, 0.001)
        assertEquals("Black beans", parsed.items[3].name)
        assertEquals(100, parsed.items[3].estimatedGrams)
    }

    @Test
    fun parsesNotFoodCompactJsonCleanly() {
        val parsed = FoodVisionJsonValidator.validateAndParse("{\"isFood\":false,\"items\":[]}")
        assertFalse(parsed.isFood)
        assertTrue(parsed.items.isEmpty())
    }

    @Test
    fun rejectsMarkdownFencesLeadingOrTrailingProse() {
        assertRejected("```json\n{\"isFood\":false,\"items\":[]}\n```")
        assertRejected("Here is the JSON: {\"isFood\":false,\"items\":[]}")
        assertRejected("{\"isFood\":false,\"items\":[]} Hope this helps!")
    }

    @Test
    fun rejectsForbiddenCalorieAndMacroKeysFromModel() {
        assertRejected(
            "{\"isFood\":true,\"items\":[{\"name\":\"Rice\"," +
                "\"searchTerms\":[\"rice\"],\"estimatedGrams\":150,\"confidence\":0.8," +
                "\"calories\":200}]}"
        )
        assertRejected("{\"isFood\":true,\"proteinGrams\":30,\"items\":[]}")
        assertRejected(
            "{\"isFood\":true,\"items\":[{\"name\":\"Egg\"," +
                "\"searchTerms\":[\"egg\"],\"estimatedGrams\":50,\"confidence\":0.9," +
                "\"macros\":{}}]}"
        )
    }

    @Test
    fun rejectsWrongTypesOutOfRangeValuesAndMoreThanFourItems() {
        assertRejected("{\"isFood\":\"true\",\"items\":[]}")
        assertRejected("{\"isFood\":true,\"items\":[{\"name\":\"Egg\",\"searchTerms\":[\"egg\"],\"estimatedGrams\":55.5,\"confidence\":0.8}]}")
        assertRejected("{\"isFood\":true,\"items\":[{\"name\":\"Egg\",\"searchTerms\":[\"egg\"],\"estimatedGrams\":0,\"confidence\":0.8}]}")
        assertRejected("{\"isFood\":true,\"items\":[{\"name\":\"Egg\",\"searchTerms\":[\"egg\"],\"estimatedGrams\":5000,\"confidence\":0.8}]}")
        assertRejected("{\"isFood\":true,\"items\":[{\"name\":\"Egg\",\"searchTerms\":[\"egg\"],\"estimatedGrams\":60,\"confidence\":1.5}]}")
        assertRejected("{\"isFood\":true,\"items\":[{\"name\":\"Egg\",\"searchTerms\":[],\"estimatedGrams\":60,\"confidence\":0.8}]}")
        val fiveItems = "{\"isFood\":true,\"items\":[" +
            "{\"name\":\"A\",\"searchTerms\":[\"a\"],\"estimatedGrams\":50,\"confidence\":0.8}," +
            "{\"name\":\"B\",\"searchTerms\":[\"b\"],\"estimatedGrams\":50,\"confidence\":0.8}," +
            "{\"name\":\"C\",\"searchTerms\":[\"c\"],\"estimatedGrams\":50,\"confidence\":0.8}," +
            "{\"name\":\"D\",\"searchTerms\":[\"d\"],\"estimatedGrams\":50,\"confidence\":0.8}," +
            "{\"name\":\"E\",\"searchTerms\":[\"e\"],\"estimatedGrams\":50,\"confidence\":0.8}" +
            "]}"
        assertRejected(fiveItems)
    }

    @Test
    fun calculatesSampleSizeAndValidatesFoodScanLottieAsset() {
        assertEquals(2, FoodPhotoAnalyzer.calculateInSampleSize(4000, 3000, 1024))
        assertEquals(1, FoodPhotoAnalyzer.calculateInSampleSize(1024, 768, 1024))

        var animPath = Paths.get("src", "main", "assets", "animations", "anim_food_scan.json")
        if (!Files.exists(animPath)) {
            animPath = Paths.get("app", "src", "main", "assets", "animations", "anim_food_scan.json")
        }
        assertTrue("Missing anim_food_scan.json", Files.exists(animPath))
        val lottie = JSONObject(String(Files.readAllBytes(animPath), StandardCharsets.UTF_8))
        assertEquals("5.7.4", lottie.getString("v"))
        assertEquals(3, lottie.getJSONArray("layers").length())
    }

    private fun assertRejected(raw: String) {
        try {
            FoodVisionJsonValidator.validateAndParse(raw)
            fail("Expected ValidationException for payload: $raw")
        } catch (_: FoodVisionJsonValidator.ValidationException) {
            // Expected
        }
    }
}
