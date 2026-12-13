package com.gymcore.app.nutrition;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class FoodAnalysisResult {
    public final boolean isFood;
    public final String foodName;
    public final String portionDescription;
    public final int calories;
    public final double proteinGrams;
    public final double carbsGrams;
    public final double fatGrams;
    public final List<DetectedItem> detectedItems;
    public final FoodCategory category;
    public final int baseServingGrams;
    public final boolean cloudEnriched;
    public final List<FoodCatalogItem> topMatches;
    public final List<String> visualLabels;
    /** True when the offline scanner could not confidently recognize a dish (no invented macros). */
    public final boolean isUncertain;

    public FoodAnalysisResult(boolean isFood, String foodName, String portionDescription,
                              int calories, double proteinGrams, double carbsGrams, double fatGrams,
                              List<DetectedItem> detectedItems) {
        this(isFood, foodName, portionDescription, calories, proteinGrams, carbsGrams, fatGrams,
                detectedItems, FoodCategory.MEAL, 200, false,
                Collections.emptyList(), Collections.emptyList());
    }

    public FoodAnalysisResult(boolean isFood, String foodName, String portionDescription,
                              int calories, double proteinGrams, double carbsGrams, double fatGrams,
                              List<DetectedItem> detectedItems,
                              FoodCategory category, int baseServingGrams, boolean cloudEnriched,
                              List<FoodCatalogItem> topMatches, List<String> visualLabels) {
        this(isFood, foodName, portionDescription, calories, proteinGrams, carbsGrams, fatGrams,
                detectedItems, category, baseServingGrams, cloudEnriched, topMatches, visualLabels,
                false);
    }

    public FoodAnalysisResult(boolean isFood, String foodName, String portionDescription,
                              int calories, double proteinGrams, double carbsGrams, double fatGrams,
                              List<DetectedItem> detectedItems,
                              FoodCategory category, int baseServingGrams, boolean cloudEnriched,
                              List<FoodCatalogItem> topMatches, List<String> visualLabels,
                              boolean isUncertain) {
        this.isUncertain = isUncertain;
        this.isFood = isFood;
        this.foodName = foodName;
        this.portionDescription = portionDescription;
        this.calories = calories;
        this.proteinGrams = proteinGrams;
        this.carbsGrams = carbsGrams;
        this.fatGrams = fatGrams;
        this.detectedItems = Collections.unmodifiableList(new ArrayList<>(detectedItems));
        this.category = category == null ? FoodCategory.MEAL : category;
        this.baseServingGrams = Math.max(1, baseServingGrams);
        this.cloudEnriched = cloudEnriched;
        this.topMatches = Collections.unmodifiableList(new ArrayList<>(topMatches));
        this.visualLabels = Collections.unmodifiableList(new ArrayList<>(visualLabels));
    }

    public FoodAnalysisResult withLocalContext(List<FoodCatalogItem> localTopMatches,
                                               List<String> localVisualLabels,
                                               FoodCategory fallbackCategory,
                                               int fallbackServingGrams,
                                               boolean enriched) {
        return new FoodAnalysisResult(
                isFood, foodName, portionDescription, calories, proteinGrams, carbsGrams, fatGrams,
                detectedItems,
                fallbackCategory == null ? category : fallbackCategory,
                fallbackServingGrams > 0 ? fallbackServingGrams : baseServingGrams,
                enriched,
                localTopMatches,
                localVisualLabels
        );
    }

    public static FoodAnalysisResult fromGeminiResponse(String rawApiResponse)
            throws FoodAnalysisException {
        if (rawApiResponse == null || rawApiResponse.trim().isEmpty()) {
            throw new FoodAnalysisException(ErrorType.PARSE_ERROR, "Empty API response.");
        }
        try {
            JSONObject root = new JSONObject(rawApiResponse);
            if (root.has("error") && !root.isNull("error")) {
                JSONObject error = root.getJSONObject("error");
                String message = error.optString("message", "API error");
                int code = error.optInt("code", 0);
                if (code == 400 || code == 401 || code == 403
                        || message.toLowerCase(java.util.Locale.US).contains("api key")) {
                    throw new FoodAnalysisException(ErrorType.INVALID_API_KEY, message);
                }
                if (code == 429) {
                    throw new FoodAnalysisException(ErrorType.RATE_LIMIT, message);
                }
                throw new FoodAnalysisException(ErrorType.SERVER_ERROR, message);
            }

            JSONArray candidates = root.optJSONArray("candidates");
            if (candidates == null || candidates.length() == 0) {
                throw new FoodAnalysisException(ErrorType.PARSE_ERROR, "No candidates in response.");
            }
            JSONObject firstCandidate = candidates.getJSONObject(0);
            JSONObject content = firstCandidate.optJSONObject("content");
            if (content == null) {
                throw new FoodAnalysisException(ErrorType.PARSE_ERROR, "Missing candidate content.");
            }
            JSONArray parts = content.optJSONArray("parts");
            if (parts == null || parts.length() == 0) {
                throw new FoodAnalysisException(ErrorType.PARSE_ERROR, "Missing content parts.");
            }

            String textPayload = null;
            for (int i = 0; i < parts.length(); i++) {
                JSONObject part = parts.getJSONObject(i);
                if (part.has("text") && !part.isNull("text")) {
                    String candidateText = part.getString("text").trim();
                    if (!candidateText.isEmpty()) {
                        textPayload = candidateText;
                        break;
                    }
                }
            }
            if (textPayload == null) {
                throw new FoodAnalysisException(ErrorType.PARSE_ERROR, "No text payload found.");
            }
            return fromJson(stripCodeFences(textPayload));
        } catch (FoodAnalysisException exception) {
            throw exception;
        } catch (JSONException exception) {
            throw new FoodAnalysisException(ErrorType.PARSE_ERROR, exception.getMessage(), exception);
        }
    }

    public static FoodAnalysisResult fromJson(String jsonPayload) throws FoodAnalysisException {
        if (jsonPayload == null || jsonPayload.trim().isEmpty()) {
            throw new FoodAnalysisException(ErrorType.PARSE_ERROR, "Empty JSON payload.");
        }
        try {
            JSONObject obj = new JSONObject(stripCodeFences(jsonPayload));
            boolean isFood = obj.optBoolean("isFood", true);
            if (!isFood) {
                throw new FoodAnalysisException(ErrorType.NOT_FOOD, "Image is not recognized as food.");
            }

            String foodName = obj.optString("foodName", "").trim();
            if (foodName.isEmpty()) {
                throw new FoodAnalysisException(ErrorType.PARSE_ERROR, "Missing foodName.");
            }
            String portionDescription = obj.optString("portionDescription", "").trim();

            int calories = parseNonNegativeInt(obj, "calories");
            double protein = parseNonNegativeDouble(obj, "proteinGrams");
            double carbs = parseNonNegativeDouble(obj, "carbsGrams");
            double fat = parseNonNegativeDouble(obj, "fatGrams");

            List<DetectedItem> items = new ArrayList<>();
            JSONArray itemsArray = obj.optJSONArray("detectedItems");
            if (itemsArray != null) {
                for (int i = 0; i < itemsArray.length(); i++) {
                    JSONObject itemObj = itemsArray.optJSONObject(i);
                    if (itemObj == null) {
                        continue;
                    }
                    String itemName = itemObj.optString("name", "").trim();
                    if (itemName.isEmpty()) {
                        continue;
                    }
                    items.add(new DetectedItem(
                            itemName,
                            itemObj.optString("portion", "").trim(),
                            parseNonNegativeInt(itemObj, "calories"),
                            parseNonNegativeDouble(itemObj, "proteinGrams"),
                            parseNonNegativeDouble(itemObj, "carbsGrams"),
                            parseNonNegativeDouble(itemObj, "fatGrams")
                    ));
                }
            }

            return new FoodAnalysisResult(
                    true, foodName, portionDescription, calories, protein, carbs, fat, items);
        } catch (FoodAnalysisException exception) {
            throw exception;
        } catch (JSONException exception) {
            throw new FoodAnalysisException(ErrorType.PARSE_ERROR, exception.getMessage(), exception);
        }
    }

    private static int parseNonNegativeInt(JSONObject obj, String key) throws FoodAnalysisException {
        if (!obj.has(key) || obj.isNull(key)) {
            throw new FoodAnalysisException(ErrorType.PARSE_ERROR, "Missing field: " + key);
        }
        double raw = obj.optDouble(key, Double.NaN);
        if (!Double.isFinite(raw) || raw < 0.0) {
            throw new FoodAnalysisException(ErrorType.PARSE_ERROR, "Invalid value for " + key);
        }
        return (int) Math.round(raw);
    }

    private static double parseNonNegativeDouble(JSONObject obj, String key)
            throws FoodAnalysisException {
        if (!obj.has(key) || obj.isNull(key)) {
            throw new FoodAnalysisException(ErrorType.PARSE_ERROR, "Missing field: " + key);
        }
        double raw = obj.optDouble(key, Double.NaN);
        if (!Double.isFinite(raw) || raw < 0.0) {
            throw new FoodAnalysisException(ErrorType.PARSE_ERROR, "Invalid value for " + key);
        }
        return Math.round(raw * 10.0) / 10.0;
    }

    private static String stripCodeFences(String raw) {
        String trimmed = raw.trim();
        if (trimmed.startsWith("```")) {
            int firstNewline = trimmed.indexOf('\n');
            if (firstNewline > 0) {
                trimmed = trimmed.substring(firstNewline + 1);
            }
            if (trimmed.endsWith("```")) {
                trimmed = trimmed.substring(0, trimmed.length() - 3);
            }
        }
        return trimmed.trim();
    }

    public static final class DetectedItem {
        public final String name;
        public final String portion;
        public final int calories;
        public final double proteinGrams;
        public final double carbsGrams;
        public final double fatGrams;

        public DetectedItem(String name, String portion, int calories,
                            double proteinGrams, double carbsGrams, double fatGrams) {
            this.name = name;
            this.portion = portion;
            this.calories = calories;
            this.proteinGrams = proteinGrams;
            this.carbsGrams = carbsGrams;
            this.fatGrams = fatGrams;
        }
    }

    public enum ErrorType {
        MISSING_API_KEY,
        INVALID_API_KEY,
        NETWORK_ERROR,
        NOT_FOOD,
        RATE_LIMIT,
        SERVER_ERROR,
        PARSE_ERROR,
        IMAGE_ERROR
    }

    public static final class FoodAnalysisException extends Exception {
        public final ErrorType errorType;

        public FoodAnalysisException(ErrorType errorType, String message) {
            super(message);
            this.errorType = errorType;
        }

        public FoodAnalysisException(ErrorType errorType, String message, Throwable cause) {
            super(message, cause);
            this.errorType = errorType;
        }
    }
}
