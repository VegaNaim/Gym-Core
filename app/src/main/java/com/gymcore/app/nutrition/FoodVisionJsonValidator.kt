package com.gymcore.app.nutrition

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener

/**
 * Strict validator and compact prompt builder for on-device Gemini Nano food detection JSON.
 */
object FoodVisionJsonValidator {

    const val MAX_ITEMS = 4
    const val MAX_OUTPUT_TOKENS = 256
    const val MIN_ESTIMATED_GRAMS = 1
    const val MAX_ESTIMATED_GRAMS = 3000
    const val MAX_SEARCH_TERMS_PER_ITEM = 6
    const val MIN_CONFIDENCE_THRESHOLD = 0.50

    private val FORBIDDEN_MACRO_KEYS = setOf(
        "calories", "kcal", "protein", "proteinGrams",
        "carbs", "carbohydrates", "carbsGrams", "fat", "fatGrams", "macros"
    )

    class ValidationException @JvmOverloads constructor(
        message: String,
        cause: Throwable? = null
    ) : Exception(message, cause)

    @JvmStatic
    fun buildPrimaryPrompt(): String =
        "Identify up to 4 visible foods or drinks in this photo. " +
            "Reply ONLY with one compact minified JSON object (no markdown, no extra text, " +
            "no spaces after colons/commas, no calories or macros): " +
            "{\"isFood\":true,\"items\":[{\"name\":\"short English name\"," +
            "\"searchTerms\":[\"english dish\",\"spanish dish\"]," +
            "\"estimatedGrams\":150,\"confidence\":0.85}]}. " +
            "Use 1-2 short English and Spanish searchTerms per item. " +
            "If not food or unclear, reply {\"isFood\":false,\"items\":[]}."

    @JvmStatic
    fun buildRetryPrompt(): String =
        "FORMAT ERROR. Reply ONLY with valid minified JSON, no markdown fences, " +
            "no extra words, max 4 items, no calories/macros. Schema: " +
            "{\"isFood\":bool,\"items\":[{\"name\":str,\"searchTerms\":[str]," +
            "\"estimatedGrams\":int,\"confidence\":0.0-1.0}]}"

    @JvmStatic
    @Throws(ValidationException::class)
    fun validateAndParse(rawOutput: String?): FoodVisionEngine.ParsedVisionResponse {
        if (rawOutput == null) throw ValidationException("Null model response.")
        val trimmed = rawOutput.trim()
        if (trimmed.isEmpty()) throw ValidationException("Empty model response.")
        if (trimmed.startsWith("```") || !trimmed.startsWith("{") || !trimmed.endsWith("}")) {
            throw ValidationException("Response contains extra text or markdown outside JSON object.")
        }

        val root = try {
            val tokener = JSONTokener(trimmed)
            val parsed = tokener.nextValue() as? JSONObject
                ?: throw ValidationException("Root JSON must be an object.")
            if (tokener.nextClean().code != 0) {
                throw ValidationException("Unexpected trailing text after JSON object.")
            }
            parsed
        } catch (e: JSONException) {
            throw ValidationException("Malformed JSON: ${e.message}", e)
        }

        rejectForbiddenMacroKeys(root)

        if (!root.has("isFood") || root.isNull("isFood")) {
            throw ValidationException("Missing required boolean field 'isFood'.")
        }
        val rawIsFood = try {
            root.get("isFood")
        } catch (e: JSONException) {
            throw ValidationException("Failed reading 'isFood'.", e)
        }
        val isFood = rawIsFood as? Boolean
            ?: throw ValidationException("'isFood' must be a strict boolean.")

        if (!root.has("items") || root.isNull("items")) {
            throw ValidationException("Missing required array field 'items'.")
        }
        val rawItems = try {
            root.get("items")
        } catch (e: JSONException) {
            throw ValidationException("Failed reading 'items'.", e)
        }
        val itemsArray = rawItems as? JSONArray
            ?: throw ValidationException("'items' must be a JSON array.")
        if (itemsArray.length() > MAX_ITEMS) {
            throw ValidationException("Too many items: ${itemsArray.length()} (max $MAX_ITEMS).")
        }

        if (!isFood) {
            return FoodVisionEngine.ParsedVisionResponse(false, emptyList())
        }

        val items = ArrayList<FoodVisionEngine.VisionItem>(itemsArray.length())
        for (i in 0 until itemsArray.length()) {
            val entry = try {
                itemsArray.get(i)
            } catch (e: JSONException) {
                throw ValidationException("Failed reading item at index $i", e)
            }
            if (entry !is JSONObject) {
                throw ValidationException("Item at index $i must be a JSON object.")
            }
            items.add(parseItem(entry, i))
        }
        return FoodVisionEngine.ParsedVisionResponse(true, items)
    }

    @Throws(ValidationException::class)
    private fun parseItem(obj: JSONObject, index: Int): FoodVisionEngine.VisionItem {
        rejectForbiddenMacroKeys(obj)
        val name = readStrictNonEmptyString(obj, "name", index, 80)

        if (!obj.has("searchTerms") || obj.isNull("searchTerms")) {
            throw ValidationException("Missing 'searchTerms' on item $index")
        }
        val rawTerms = try {
            obj.get("searchTerms")
        } catch (e: JSONException) {
            throw ValidationException("Failed reading 'searchTerms' on item $index", e)
        }
        val termsArr = rawTerms as? JSONArray
            ?: throw ValidationException("'searchTerms' must be an array on item $index")
        if (termsArr.length() == 0 || termsArr.length() > MAX_SEARCH_TERMS_PER_ITEM) {
            throw ValidationException("'searchTerms' must have 1-$MAX_SEARCH_TERMS_PER_ITEM entries on item $index")
        }
        val terms = ArrayList<String>(termsArr.length())
        for (j in 0 until termsArr.length()) {
            val rawTerm = try {
                termsArr.get(j)
            } catch (e: JSONException) {
                throw ValidationException("Failed reading searchTerm on item $index", e)
            }
            val termStr = rawTerm as? String
                ?: throw ValidationException("Each searchTerm must be a string on item $index")
            val cleanTerm = termStr.trim()
            if (cleanTerm.isEmpty() || cleanTerm.length > 60) {
                throw ValidationException("Invalid searchTerm length on item $index")
            }
            terms.add(cleanTerm)
        }

        val grams = readStrictIntInRange(obj, "estimatedGrams", index, MIN_ESTIMATED_GRAMS, MAX_ESTIMATED_GRAMS)
        val confidence = readStrictDoubleInRange(obj, "confidence", index, 0.0, 1.0)
        return FoodVisionEngine.VisionItem(name, terms, grams, confidence)
    }

    @Throws(ValidationException::class)
    private fun rejectForbiddenMacroKeys(obj: JSONObject) {
        for (forbidden in FORBIDDEN_MACRO_KEYS) {
            if (obj.has(forbidden)) {
                throw ValidationException("Model output must not contain nutritional field '$forbidden'.")
            }
        }
    }

    @Throws(ValidationException::class)
    private fun readStrictNonEmptyString(
        obj: JSONObject,
        key: String,
        index: Int,
        maxLen: Int
    ): String {
        if (!obj.has(key) || obj.isNull(key)) {
            throw ValidationException("Missing '$key' on item $index")
        }
        val raw = try {
            obj.get(key)
        } catch (e: JSONException) {
            throw ValidationException("Failed reading '$key' on item $index", e)
        }
        val str = raw as? String ?: throw ValidationException("'$key' must be a string on item $index")
        val clean = str.trim()
        if (clean.isEmpty() || clean.length > maxLen) {
            throw ValidationException("Invalid '$key' length on item $index")
        }
        return clean
    }

    @Throws(ValidationException::class)
    private fun readStrictIntInRange(
        obj: JSONObject,
        key: String,
        index: Int,
        min: Int,
        max: Int
    ): Int {
        if (!obj.has(key) || obj.isNull(key)) {
            throw ValidationException("Missing '$key' on item $index")
        }
        val raw = try {
            obj.get(key)
        } catch (e: JSONException) {
            throw ValidationException("Failed reading '$key' on item $index", e)
        }
        if (raw !is Int && raw !is Long) {
            throw ValidationException("'$key' must be a strict integer on item $index")
        }
        val value = (raw as Number).toLong()
        if (value < min || value > max) {
            throw ValidationException("'$key' out of range [$min,$max]: $value")
        }
        return value.toInt()
    }

    @Throws(ValidationException::class)
    private fun readStrictDoubleInRange(
        obj: JSONObject,
        key: String,
        index: Int,
        min: Double,
        max: Double
    ): Double {
        if (!obj.has(key) || obj.isNull(key)) {
            throw ValidationException("Missing '$key' on item $index")
        }
        val raw = try {
            obj.get(key)
        } catch (e: JSONException) {
            throw ValidationException("Failed reading '$key' on item $index", e)
        }
        val value = (raw as? Number)?.toDouble()
            ?: throw ValidationException("'$key' must be a number on item $index")
        if (!value.isFinite() || value < min || value > max) {
            throw ValidationException("'$key' out of range [$min,$max]: $value")
        }
        return value
    }
}
