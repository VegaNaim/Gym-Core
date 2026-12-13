package com.gymcore.app.nutrition;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.json.JSONObject;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

public class FoodPhotoAnalyzerParserTest {

    @Test
    public void parsesCompactFourItemMixedPlateWithin256TokenBudget() throws Exception {
        String compactJson = "{"
                + "\"isFood\":true,"
                + "\"items\":["
                + "{\"name\":\"Grilled chicken breast\",\"searchTerms\":[\"grilled chicken breast\",\"pechuga de pollo a la plancha\"],\"estimatedGrams\":180,\"confidence\":0.92},"
                + "{\"name\":\"White rice\",\"searchTerms\":[\"white rice\",\"arroz blanco\"],\"estimatedGrams\":150,\"confidence\":0.88},"
                + "{\"name\":\"Avocado\",\"searchTerms\":[\"avocado\",\"aguacate\"],\"estimatedGrams\":60,\"confidence\":0.85},"
                + "{\"name\":\"Black beans\",\"searchTerms\":[\"black beans\",\"frijoles negros\"],\"estimatedGrams\":100,\"confidence\":0.81}"
                + "]}";

        // Conservative estimate (~3.5 chars/token) must stay comfortably under 256 output tokens
        assertTrue("Compact 4-item JSON should fit comfortably within 256 tokens, actual chars="
                + compactJson.length(), compactJson.length() < 650);
        assertEquals(256, FoodVisionJsonValidator.MAX_OUTPUT_TOKENS);

        FoodVisionEngine.ParsedVisionResponse parsed =
                FoodVisionJsonValidator.validateAndParse(compactJson);

        assertTrue(parsed.isFood);
        assertEquals(4, parsed.items.size());
        assertEquals("Grilled chicken breast", parsed.items.get(0).name);
        assertEquals(180, parsed.items.get(0).estimatedGrams);
        assertEquals(0.92, parsed.items.get(0).confidence, 0.001);
        assertEquals("Black beans", parsed.items.get(3).name);
        assertEquals(100, parsed.items.get(3).estimatedGrams);
    }

    @Test
    public void parsesNotFoodCompactJsonCleanly() throws Exception {
        FoodVisionEngine.ParsedVisionResponse parsed =
                FoodVisionJsonValidator.validateAndParse("{\"isFood\":false,\"items\":[]}");
        assertFalse(parsed.isFood);
        assertTrue(parsed.items.isEmpty());
    }

    @Test
    public void rejectsMarkdownFencesLeadingOrTrailingProse() {
        String fenced = "```json\n{\"isFood\":false,\"items\":[]}\n```";
        assertRejected(fenced);

        String leadingProse = "Here is the JSON: {\"isFood\":false,\"items\":[]}";
        assertRejected(leadingProse);

        String trailingProse = "{\"isFood\":false,\"items\":[]} Hope this helps!";
        assertRejected(trailingProse);
    }

    @Test
    public void rejectsForbiddenCalorieAndMacroKeysFromModel() {
        String withCalories = "{\"isFood\":true,\"items\":[{\"name\":\"Rice\","
                + "\"searchTerms\":[\"rice\"],\"estimatedGrams\":150,\"confidence\":0.8,"
                + "\"calories\":200}]}";
        assertRejected(withCalories);

        String withRootProtein = "{\"isFood\":true,\"proteinGrams\":30,\"items\":[]}";
        assertRejected(withRootProtein);

        String withMacrosObj = "{\"isFood\":true,\"items\":[{\"name\":\"Egg\","
                + "\"searchTerms\":[\"egg\"],\"estimatedGrams\":50,\"confidence\":0.9,"
                + "\"macros\":{}}]}";
        assertRejected(withMacrosObj);
    }

    @Test
    public void rejectsWrongTypesOutOfRangeValuesAndMoreThanFourItems() {
        // String boolean instead of strict boolean
        assertRejected("{\"isFood\":\"true\",\"items\":[]}");
        // Float grams instead of strict integer
        assertRejected("{\"isFood\":true,\"items\":[{\"name\":\"Egg\",\"searchTerms\":[\"egg\"],"
                + "\"estimatedGrams\":55.5,\"confidence\":0.8}]}");
        // Grams out of range
        assertRejected("{\"isFood\":true,\"items\":[{\"name\":\"Egg\",\"searchTerms\":[\"egg\"],"
                + "\"estimatedGrams\":0,\"confidence\":0.8}]}");
        assertRejected("{\"isFood\":true,\"items\":[{\"name\":\"Egg\",\"searchTerms\":[\"egg\"],"
                + "\"estimatedGrams\":5000,\"confidence\":0.8}]}");
        // Confidence out of range
        assertRejected("{\"isFood\":true,\"items\":[{\"name\":\"Egg\",\"searchTerms\":[\"egg\"],"
                + "\"estimatedGrams\":60,\"confidence\":1.5}]}");
        // Empty searchTerms
        assertRejected("{\"isFood\":true,\"items\":[{\"name\":\"Egg\",\"searchTerms\":[],"
                + "\"estimatedGrams\":60,\"confidence\":0.8}]}");
        // 5 items (> MAX_ITEMS = 4)
        String fiveItems = "{\"isFood\":true,\"items\":["
                + "{\"name\":\"A\",\"searchTerms\":[\"a\"],\"estimatedGrams\":50,\"confidence\":0.8},"
                + "{\"name\":\"B\",\"searchTerms\":[\"b\"],\"estimatedGrams\":50,\"confidence\":0.8},"
                + "{\"name\":\"C\",\"searchTerms\":[\"c\"],\"estimatedGrams\":50,\"confidence\":0.8},"
                + "{\"name\":\"D\",\"searchTerms\":[\"d\"],\"estimatedGrams\":50,\"confidence\":0.8},"
                + "{\"name\":\"E\",\"searchTerms\":[\"e\"],\"estimatedGrams\":50,\"confidence\":0.8}"
                + "]}";
        assertRejected(fiveItems);
    }

    @Test
    public void calculatesSampleSizeAndValidatesFoodScanLottieAsset() throws Exception {
        assertEquals(2, FoodPhotoAnalyzer.calculateInSampleSize(4000, 3000, 1024));
        assertEquals(1, FoodPhotoAnalyzer.calculateInSampleSize(1024, 768, 1024));

        Path animPath = Paths.get("src", "main", "assets", "animations", "anim_food_scan.json");
        if (!Files.exists(animPath)) {
            animPath = Paths.get("app", "src", "main", "assets", "animations", "anim_food_scan.json");
        }
        assertTrue("Missing anim_food_scan.json", Files.exists(animPath));
        JSONObject lottie = new JSONObject(new String(Files.readAllBytes(animPath), StandardCharsets.UTF_8));
        assertEquals("5.7.4", lottie.getString("v"));
        assertEquals(3, lottie.getJSONArray("layers").length());
    }

    private static void assertRejected(String raw) {
        try {
            FoodVisionJsonValidator.validateAndParse(raw);
            fail("Expected ValidationException for payload: " + raw);
        } catch (FoodVisionJsonValidator.ValidationException expected) {
            // Expected
        }
    }
}
