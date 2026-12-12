package com.gymcore.app.nutrition;

import static org.junit.Assert.assertEquals;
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
    public void parsesCompleteGeminiMultimodalResponseWithDetectedItemsAndDecimals() throws Exception {
        String innerJson = "{"
                + "\"isFood\": true,"
                + "\"foodName\": \"Pechuga de pollo con arroz y aguacate\","
                + "\"portionDescription\": \"1 plato grande (~420 g)\","
                + "\"calories\": 642,"
                + "\"proteinGrams\": 48.64,"
                + "\"carbsGrams\": 56.23,"
                + "\"fatGrams\": 21.85,"
                + "\"detectedItems\": ["
                + "  {\"name\": \"Pechuga de pollo a la plancha\", \"portion\": \"180 g\", \"calories\": 297, \"proteinGrams\": 42.3, \"carbsGrams\": 0.0, \"fatGrams\": 6.4},"
                + "  {\"name\": \"Arroz blanco cocido\", \"portion\": \"180 g\", \"calories\": 234, \"proteinGrams\": 4.8, \"carbsGrams\": 51.0, \"fatGrams\": 0.5},"
                + "  {\"name\": \"Aguacate fresco\", \"portion\": \"60 g\", \"calories\": 111, \"proteinGrams\": 1.5, \"carbsGrams\": 5.2, \"fatGrams\": 14.95}"
                + "]"
                + "}";

        JSONObject apiEnvelope = new JSONObject();
        apiEnvelope.put("candidates", new org.json.JSONArray()
                .put(new JSONObject().put("content",
                        new JSONObject().put("parts", new org.json.JSONArray()
                                .put(new JSONObject().put("text", innerJson))))));

        FoodAnalysisResult result = FoodAnalysisResult.fromGeminiResponse(apiEnvelope.toString());

        assertTrue(result.isFood);
        assertEquals("Pechuga de pollo con arroz y aguacate", result.foodName);
        assertEquals("1 plato grande (~420 g)", result.portionDescription);
        assertEquals(642, result.calories);
        assertEquals(48.6, result.proteinGrams, 0.01);
        assertEquals(56.2, result.carbsGrams, 0.01);
        assertEquals(21.9, result.fatGrams, 0.01);
        assertEquals(3, result.detectedItems.size());
        assertEquals("Pechuga de pollo a la plancha", result.detectedItems.get(0).name);
        assertEquals(15.0, result.detectedItems.get(2).fatGrams, 0.01);
    }

    @Test
    public void parsesMarkdownFencedJsonAndRoundsFloatCalories() throws Exception {
        String fenced = "```json\n"
                + "{\"isFood\":true,\"foodName\":\"Greek yogurt bowl\","
                + "\"portionDescription\":\"1 bowl\",\"calories\":319.6,"
                + "\"proteinGrams\":24.5,\"carbsGrams\":34.1,\"fatGrams\":9.2,"
                + "\"detectedItems\":[]}\n"
                + "```";

        FoodAnalysisResult result = FoodAnalysisResult.fromJson(fenced);
        assertEquals("Greek yogurt bowl", result.foodName);
        assertEquals(320, result.calories);
        assertEquals(24.5, result.proteinGrams, 0.01);
        assertTrue(result.detectedItems.isEmpty());
    }

    @Test
    public void throwsNotFoodErrorWhenImageIsNotFood() {
        String notFoodJson = "{\"isFood\":false,\"foodName\":\"\",\"portionDescription\":\"\","
                + "\"calories\":0,\"proteinGrams\":0,\"carbsGrams\":0,\"fatGrams\":0,\"detectedItems\":[]}";
        try {
            FoodAnalysisResult.fromJson(notFoodJson);
            fail("Expected NOT_FOOD FoodAnalysisException");
        } catch (FoodAnalysisResult.FoodAnalysisException expected) {
            assertEquals(FoodAnalysisResult.ErrorType.NOT_FOOD, expected.errorType);
        }
    }

    @Test
    public void classifiesInvalidApiKeyAndRateLimitErrorsFromGeminiEnvelope() {
        String badKeyEnvelope = "{\"error\":{\"code\":400,\"message\":\"API key not valid. Please pass a valid API key.\"}}";
        try {
            FoodAnalysisResult.fromGeminiResponse(badKeyEnvelope);
            fail("Expected INVALID_API_KEY FoodAnalysisException");
        } catch (FoodAnalysisResult.FoodAnalysisException expected) {
            assertEquals(FoodAnalysisResult.ErrorType.INVALID_API_KEY, expected.errorType);
        }

        String rateLimitEnvelope = "{\"error\":{\"code\":429,\"message\":\"Resource has been exhausted.\"}}";
        try {
            FoodAnalysisResult.fromGeminiResponse(rateLimitEnvelope);
            fail("Expected RATE_LIMIT FoodAnalysisException");
        } catch (FoodAnalysisResult.FoodAnalysisException expected) {
            assertEquals(FoodAnalysisResult.ErrorType.RATE_LIMIT, expected.errorType);
        }
    }

    @Test
    public void rejectsNegativeMacrosAndMalformedJson() {
        String negativeMacros = "{\"isFood\":true,\"foodName\":\"Test\",\"portionDescription\":\"1\","
                + "\"calories\":200,\"proteinGrams\":-5.0,\"carbsGrams\":10,\"fatGrams\":5,\"detectedItems\":[]}";
        try {
            FoodAnalysisResult.fromJson(negativeMacros);
            fail("Expected PARSE_ERROR on negative macros");
        } catch (FoodAnalysisResult.FoodAnalysisException expected) {
            assertEquals(FoodAnalysisResult.ErrorType.PARSE_ERROR, expected.errorType);
        }

        try {
            FoodAnalysisResult.fromJson("{broken-json");
            fail("Expected PARSE_ERROR on malformed JSON");
        } catch (FoodAnalysisResult.FoodAnalysisException expected) {
            assertEquals(FoodAnalysisResult.ErrorType.PARSE_ERROR, expected.errorType);
        }
    }

    @Test
    public void buildsValidMultimodalRequestSchemaAndValidFoodScanLottieAsset() throws Exception {
        String requestJson = FoodPhotoAnalyzer.buildRequestBody("BASE64_SAMPLE", true);
        JSONObject req = new JSONObject(requestJson);
        JSONObject genConfig = req.getJSONObject("generationConfig");
        assertEquals("application/json", genConfig.getString("responseMimeType"));
        JSONObject schemaProps = genConfig.getJSONObject("responseSchema").getJSONObject("properties");
        assertTrue(schemaProps.has("foodName"));
        assertTrue(schemaProps.has("calories"));
        assertTrue(schemaProps.has("proteinGrams"));
        assertTrue(schemaProps.has("carbsGrams"));
        assertTrue(schemaProps.has("fatGrams"));
        assertTrue(schemaProps.has("detectedItems"));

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
}
