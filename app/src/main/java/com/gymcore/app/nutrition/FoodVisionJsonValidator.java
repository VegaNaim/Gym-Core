package com.gymcore.app.nutrition;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Strict validator and compact prompt builder for on-device Gemini Nano food detection JSON.
 *
 * Contract (compact, no calories/macros, max 4 items to stay safely within 256 output tokens):
 * {"isFood":bool,"items":[{"name":str,"searchTerms":[str],"estimatedGrams":int,"confidence":0.0-1.0}]}
 */
public final class FoodVisionJsonValidator {

    public static final int MAX_ITEMS = 4;
    /** Safe output ceiling across all AICore / Gemini Nano device versions. */
    public static final int MAX_OUTPUT_TOKENS = 256;
    public static final int MIN_ESTIMATED_GRAMS = 1;
    public static final int MAX_ESTIMATED_GRAMS = 3000;
    public static final int MAX_SEARCH_TERMS_PER_ITEM = 6;
    public static final double MIN_CONFIDENCE_THRESHOLD = 0.50;

    private static final Set<String> FORBIDDEN_MACRO_KEYS = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList(
                    "calories", "kcal", "protein", "proteinGrams",
                    "carbs", "carbohydrates", "carbsGrams", "fat", "fatGrams", "macros"
            ))
    );

    private FoodVisionJsonValidator() {
    }

    /**
     * Compact English prompt (most reliable language in Gemini Nano) asking for English + Spanish
     * searchTerms so items match {@code foods_nutrition_db.json} cleanly without sending the catalog.
     */
    @NonNull
    public static String buildPrimaryPrompt() {
        return "Identify up to 4 visible foods or drinks in this photo. "
                + "Reply ONLY with one compact minified JSON object (no markdown, no extra text, "
                + "no spaces after colons/commas, no calories or macros): "
                + "{\"isFood\":true,\"items\":[{\"name\":\"short English name\","
                + "\"searchTerms\":[\"english dish\",\"spanish dish\"],"
                + "\"estimatedGrams\":150,\"confidence\":0.85}]}. "
                + "Use 1-2 short English and Spanish searchTerms per item. "
                + "If not food or unclear, reply {\"isFood\":false,\"items\":[]}.";
    }

    @NonNull
    public static String buildRetryPrompt() {
        return "FORMAT ERROR. Reply ONLY with valid minified JSON, no markdown fences, "
                + "no extra words, max 4 items, no calories/macros. Schema: "
                + "{\"isFood\":bool,\"items\":[{\"name\":str,\"searchTerms\":[str],"
                + "\"estimatedGrams\":int,\"confidence\":0.0-1.0}]}";
    }

    @NonNull
    public static FoodVisionEngine.ParsedVisionResponse validateAndParse(@Nullable String rawOutput)
            throws ValidationException {
        if (rawOutput == null) {
            throw new ValidationException("Null model response.");
        }
        String trimmed = rawOutput.trim();
        if (trimmed.isEmpty()) {
            throw new ValidationException("Empty model response.");
        }
        if (trimmed.startsWith("```") || !trimmed.startsWith("{") || !trimmed.endsWith("}")) {
            throw new ValidationException("Response contains extra text or markdown outside JSON object.");
        }

        final JSONObject root;
        try {
            JSONTokener tokener = new JSONTokener(trimmed);
            Object parsed = tokener.nextValue();
            if (!(parsed instanceof JSONObject)) {
                throw new ValidationException("Root JSON must be an object.");
            }
            // Reject any trailing garbage after the closing brace
            char trailing = tokener.nextClean();
            if (trailing != 0) {
                throw new ValidationException("Unexpected trailing text after JSON object.");
            }
            root = (JSONObject) parsed;
        } catch (JSONException e) {
            throw new ValidationException("Malformed JSON: " + e.getMessage(), e);
        }

        rejectForbiddenMacroKeys(root);

        if (!root.has("isFood") || root.isNull("isFood")) {
            throw new ValidationException("Missing required boolean field 'isFood'.");
        }
        Object rawIsFood;
        try {
            rawIsFood = root.get("isFood");
        } catch (JSONException e) {
            throw new ValidationException("Failed reading 'isFood'.", e);
        }
        if (!(rawIsFood instanceof Boolean)) {
            throw new ValidationException("'isFood' must be a strict boolean.");
        }
        boolean isFood = (Boolean) rawIsFood;

        if (!root.has("items") || root.isNull("items")) {
            throw new ValidationException("Missing required array field 'items'.");
        }
        Object rawItems;
        try {
            rawItems = root.get("items");
        } catch (JSONException e) {
            throw new ValidationException("Failed reading 'items'.", e);
        }
        if (!(rawItems instanceof JSONArray)) {
            throw new ValidationException("'items' must be a JSON array.");
        }
        JSONArray itemsArray = (JSONArray) rawItems;
        if (itemsArray.length() > MAX_ITEMS) {
            throw new ValidationException("Too many items: " + itemsArray.length()
                    + " (max " + MAX_ITEMS + ").");
        }

        if (!isFood) {
            return new FoodVisionEngine.ParsedVisionResponse(false, Collections.emptyList());
        }

        List<FoodVisionEngine.VisionItem> items = new ArrayList<>(itemsArray.length());
        for (int i = 0; i < itemsArray.length(); i++) {
            Object entry;
            try {
                entry = itemsArray.get(i);
            } catch (JSONException e) {
                throw new ValidationException("Failed reading item at index " + i, e);
            }
            if (!(entry instanceof JSONObject)) {
                throw new ValidationException("Item at index " + i + " must be a JSON object.");
            }
            items.add(parseItem((JSONObject) entry, i));
        }

        return new FoodVisionEngine.ParsedVisionResponse(true, items);
    }

    @NonNull
    private static FoodVisionEngine.VisionItem parseItem(@NonNull JSONObject obj, int index)
            throws ValidationException {
        rejectForbiddenMacroKeys(obj);

        String name = readStrictNonEmptyString(obj, "name", index, 80);

        if (!obj.has("searchTerms") || obj.isNull("searchTerms")) {
            throw new ValidationException("Missing 'searchTerms' on item " + index);
        }
        Object rawTerms;
        try {
            rawTerms = obj.get("searchTerms");
        } catch (JSONException e) {
            throw new ValidationException("Failed reading 'searchTerms' on item " + index, e);
        }
        if (!(rawTerms instanceof JSONArray)) {
            throw new ValidationException("'searchTerms' must be an array on item " + index);
        }
        JSONArray termsArr = (JSONArray) rawTerms;
        if (termsArr.length() == 0 || termsArr.length() > MAX_SEARCH_TERMS_PER_ITEM) {
            throw new ValidationException("'searchTerms' must have 1-" + MAX_SEARCH_TERMS_PER_ITEM
                    + " entries on item " + index);
        }
        List<String> terms = new ArrayList<>(termsArr.length());
        for (int j = 0; j < termsArr.length(); j++) {
            Object rawTerm;
            try {
                rawTerm = termsArr.get(j);
            } catch (JSONException e) {
                throw new ValidationException("Failed reading searchTerm on item " + index, e);
            }
            if (!(rawTerm instanceof String)) {
                throw new ValidationException("Each searchTerm must be a string on item " + index);
            }
            String cleanTerm = ((String) rawTerm).trim();
            if (cleanTerm.isEmpty() || cleanTerm.length() > 60) {
                throw new ValidationException("Invalid searchTerm length on item " + index);
            }
            terms.add(cleanTerm);
        }

        int grams = readStrictIntInRange(obj, "estimatedGrams", index,
                MIN_ESTIMATED_GRAMS, MAX_ESTIMATED_GRAMS);
        double confidence = readStrictDoubleInRange(obj, "confidence", index, 0.0, 1.0);

        return new FoodVisionEngine.VisionItem(name, terms, grams, confidence);
    }

    private static void rejectForbiddenMacroKeys(@NonNull JSONObject obj) throws ValidationException {
        for (String forbidden : FORBIDDEN_MACRO_KEYS) {
            if (obj.has(forbidden)) {
                throw new ValidationException("Model output must not contain nutritional field '"
                        + forbidden + "'.");
            }
        }
    }

    @NonNull
    private static String readStrictNonEmptyString(@NonNull JSONObject obj, @NonNull String key,
                                                   int index, int maxLen) throws ValidationException {
        if (!obj.has(key) || obj.isNull(key)) {
            throw new ValidationException("Missing '" + key + "' on item " + index);
        }
        Object raw;
        try {
            raw = obj.get(key);
        } catch (JSONException e) {
            throw new ValidationException("Failed reading '" + key + "' on item " + index, e);
        }
        if (!(raw instanceof String)) {
            throw new ValidationException("'" + key + "' must be a string on item " + index);
        }
        String clean = ((String) raw).trim();
        if (clean.isEmpty() || clean.length() > maxLen) {
            throw new ValidationException("Invalid '" + key + "' length on item " + index);
        }
        return clean;
    }

    private static int readStrictIntInRange(@NonNull JSONObject obj, @NonNull String key,
                                            int index, int min, int max) throws ValidationException {
        if (!obj.has(key) || obj.isNull(key)) {
            throw new ValidationException("Missing '" + key + "' on item " + index);
        }
        Object raw;
        try {
            raw = obj.get(key);
        } catch (JSONException e) {
            throw new ValidationException("Failed reading '" + key + "' on item " + index, e);
        }
        if (!(raw instanceof Integer) && !(raw instanceof Long)) {
            throw new ValidationException("'" + key + "' must be a strict integer on item " + index);
        }
        long val = ((Number) raw).longValue();
        if (val < min || val > max) {
            throw new ValidationException("'" + key + "' out of range [" + min + "," + max
                    + "]: " + val);
        }
        return (int) val;
    }

    private static double readStrictDoubleInRange(@NonNull JSONObject obj, @NonNull String key,
                                                  int index, double min, double max)
            throws ValidationException {
        if (!obj.has(key) || obj.isNull(key)) {
            throw new ValidationException("Missing '" + key + "' on item " + index);
        }
        Object raw;
        try {
            raw = obj.get(key);
        } catch (JSONException e) {
            throw new ValidationException("Failed reading '" + key + "' on item " + index, e);
        }
        if (!(raw instanceof Number)) {
            throw new ValidationException("'" + key + "' must be a number on item " + index);
        }
        double val = ((Number) raw).doubleValue();
        if (!Double.isFinite(val) || val < min || val > max) {
            throw new ValidationException("'" + key + "' out of range [" + min + "," + max
                    + "]: " + val);
        }
        return val;
    }

    public static final class ValidationException extends Exception {
        public ValidationException(@NonNull String message) {
            super(message);
        }

        public ValidationException(@NonNull String message, @Nullable Throwable cause) {
            super(message, cause);
        }
    }
}
