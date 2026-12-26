package com.gymcore.app.nutrition

import com.gymcore.app.ui.nutrition.DeterministicMacros
import com.gymcore.app.ui.nutrition.FoodScanCatalogSource
import com.gymcore.app.ui.nutrition.FoodScanMacroCalculator
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Pure, deterministic parser and Room catalog resolver for free-text meal logging
 * powered by optional on-device Gemma 3 1B.
 *
 * ZERO-HALLUCINATION GUARANTEE:
 * - Gemma NEVER supplies calories or macros. Any `calories`, `protein`, `carbs`, `fat`
 *   fields returned by the LLM are explicitly ignored and discarded.
 * - Every resolved item is grounded strictly in Room `nutrition_foods`; unmatched items
 *   report 0 kcal / 0 g macros until the user picks a real catalog entry or removes them.
 */
object GemmaTextMealParser {

    const val MAX_ITEMS = 6
    const val MIN_GRAMS = 1
    const val MAX_GRAMS = 2500

    data class ExtractedDish(
        val term: String,
        val quantity: Double,
        val unit: String
    )

    data class ResolvedTextMealItem(
        val id: String,
        val rawTerm: String,
        val quantity: Double,
        val unit: String,
        val catalogItem: FoodCatalogItem?,
        val grams: Int,
        val macros: DeterministicMacros
    ) {
        val isMatched: Boolean
            get() = catalogItem != null && grams > 0
    }

    /**
     * Compact system prompt instructing Gemma 3 1B to emit ONLY a strict JSON array of
     * dish terms and quantities (never calories or macronutrients).
     */
    @JvmStatic
    fun buildSystemPrompt(english: Boolean): String = if (english) {
        "You are a meal text extractor. Extract up to $MAX_ITEMS foods from the user's message. " +
            "Respond ONLY with a valid JSON array using exact keys: term (string), quantity (number), unit (string). " +
            "Example format: [{\"term\":\"eggs\",\"quantity\":2,\"unit\":\"piece\"}]. " +
            "Do NOT include calories, macros, explanations, or markdown."
    } else {
        "Eres un extractor de platillos. Extrae hasta $MAX_ITEMS alimentos del mensaje del usuario. " +
            "Responde ÚNICAMENTE con un arreglo JSON válido usando las claves exactas: term (texto), quantity (número), unit (texto). " +
            "Formato: [{\"term\":\"molletes\",\"quantity\":2,\"unit\":\"pieza\"}]. " +
            "NO incluyas calorías, macros, explicaciones ni markdown."
    }

    @JvmStatic
    fun buildUserPrompt(userText: String, english: Boolean): String {
        val clean = userText.trim().take(320)
        return if (english) {
            "Extract the foods from this meal description as a JSON array: $clean"
        } else {
            "Extrae los alimentos de esta descripción de comida como arreglo JSON: $clean"
        }
    }

    /**
     * Extracts and sanitizes up to [MAX_ITEMS] dishes from raw LLM text.
     * Tolerates markdown ```json fences and surrounding prose, and strictly discards
     * any hallucinated calorie/macro fields.
     */
    @JvmStatic
    fun parseRawJson(rawOutput: String?): List<ExtractedDish> {
        if (rawOutput.isNullOrBlank()) return emptyList()
        val arraySlice = extractJsonArraySlice(rawOutput) ?: return emptyList()
        val arr = try {
            JSONArray(arraySlice)
        } catch (_: JSONException) {
            return emptyList()
        }

        val result = ArrayList<ExtractedDish>(minOf(arr.length(), MAX_ITEMS))
        for (i in 0 until arr.length()) {
            if (result.size >= MAX_ITEMS) break
            val obj = arr.optJSONObject(i) ?: continue
            val term = extractTerm(obj) ?: continue
            val qty = extractQuantity(obj)
            val unit = normalizeUnit(obj.optString("unit", "porcion"))
            result.add(ExtractedDish(term = term, quantity = qty, unit = unit))
        }
        return result
    }

    /**
     * Resolves extracted dishes strictly against Room `nutrition_foods` (via [FoodScanCatalogSource]).
     * Unmatched items stay unmatched with 0 macros so the user can bind or remove them.
     */
    @JvmStatic
    fun resolveDishes(
        dishes: List<ExtractedDish>,
        catalogSource: FoodScanCatalogSource
    ): List<ResolvedTextMealItem> {
        if (dishes.isEmpty()) return emptyList()
        return dishes.take(MAX_ITEMS).mapIndexed { idx, dish ->
            val normalized = OfflineFoodMatcher.normalize(dish.term)
            val matchedItem = findBestRoomMatch(normalized, catalogSource)
            if (matchedItem == null) {
                ResolvedTextMealItem(
                    id = "item_$idx",
                    rawTerm = dish.term,
                    quantity = dish.quantity,
                    unit = dish.unit,
                    catalogItem = null,
                    grams = 0,
                    macros = DeterministicMacros.ZERO
                )
            } else {
                val grams = estimateGrams(matchedItem.servingGrams, dish.quantity, dish.unit)
                val macros = FoodScanMacroCalculator.compute(matchedItem, grams)
                ResolvedTextMealItem(
                    id = "item_$idx",
                    rawTerm = dish.term,
                    quantity = dish.quantity,
                    unit = dish.unit,
                    catalogItem = matchedItem,
                    grams = grams,
                    macros = macros
                )
            }
        }
    }

    @JvmStatic
    fun estimateGrams(servingGrams: Int, quantity: Double, rawUnit: String): Int {
        val base = max(1, servingGrams)
        val qty = if (quantity.isFinite() && quantity > 0.0) quantity.coerceAtMost(2000.0) else 1.0
        val unit = normalizeUnit(rawUnit)

        val estimated = when (unit) {
            "g" -> qty
            "kg" -> qty * 1000.0
            "ml" -> qty
            "l" -> qty * 1000.0
            "oz" -> qty * 28.35
            "cucharada" -> qty * 15.0
            "cucharadita" -> qty * 5.0
            "taza" -> qty * 240.0
            "vaso" -> qty * 250.0
            "taco" -> {
                // Most taco catalog rows are 3 tacos (~180 g) or 1 taco (~60 g)
                if (base >= 140) (base / 3.0) * qty else base * qty
            }
            "pieza", "rebanada" -> {
                if (base >= 180 && qty <= 4.0) (base / 2.0) * qty else base * qty
            }
            "plato", "porcion" -> base * qty
            else -> base * qty
        }
        return estimated.roundToInt().coerceIn(MIN_GRAMS, MAX_GRAMS)
    }

    @JvmStatic
    fun normalizeUnit(raw: String?): String {
        val clean = OfflineFoodMatcher.normalize(raw ?: "")
        return when (clean) {
            "g", "gr", "grs", "gramo", "gramos", "gram", "grams" -> "g"
            "kg", "kilo", "kilos", "kilogramo", "kilogramos" -> "kg"
            "ml", "mililitro", "mililitros", "milliliter", "milliliters" -> "ml"
            "l", "lt", "litro", "litros", "liter", "liters" -> "l"
            "oz", "onza", "onzas", "ounce", "ounces" -> "oz"
            "cucharada", "cucharadas", "cda", "cdas", "tbsp", "tablespoon", "tablespoons" -> "cucharada"
            "cucharadita", "cucharaditas", "cdta", "tsp", "teaspoon", "teaspoons" -> "cucharadita"
            "taza", "tazas", "cup", "cups" -> "taza"
            "vaso", "vasos", "glass", "glasses" -> "vaso"
            "taco", "tacos" -> "taco"
            "pieza", "piezas", "pza", "pzas", "piece", "pieces", "unidad", "unidades" -> "pieza"
            "rebanada", "rebanadas", "slice", "slices" -> "rebanada"
            "plato", "platos", "plate", "plates", "bowl", "bowls", "tazon" -> "plato"
            else -> "porcion"
        }
    }

    private fun findBestRoomMatch(
        normalizedTerm: String,
        catalogSource: FoodScanCatalogSource
    ): FoodCatalogItem? {
        if (normalizedTerm.isEmpty()) return null
        val direct = catalogSource.search(normalizedTerm, 5)
        if (direct.isNotEmpty()) return direct.first()

        // Try singular/shorter token fallback for plural Spanish/English terms (e.g. "molletes" -> "mollete")
        val tokens = normalizedTerm.split(' ').filter { it.length >= 3 }
        for (token in tokens) {
            val byToken = catalogSource.search(token, 5)
            if (byToken.isNotEmpty()) return byToken.first()
            if (token.endsWith("s") && token.length >= 4) {
                val singular = token.dropLast(1)
                val bySingular = catalogSource.search(singular, 5)
                if (bySingular.isNotEmpty()) return bySingular.first()
            }
        }
        return null
    }

    private fun extractTerm(obj: JSONObject): String? {
        val raw = obj.optString("term", "")
            .ifBlank { obj.optString("name", "") }
            .ifBlank { obj.optString("food", "") }
            .trim()
        return raw.takeIf { it.length >= 2 }?.take(80)
    }

    private fun extractQuantity(obj: JSONObject): Double {
        val raw = obj.optDouble("quantity", Double.NaN)
        if (raw.isFinite() && raw > 0.0) return raw.coerceAtMost(2000.0)
        val rawStr = obj.optString("quantity", "").trim().replace(',', '.')
        val parsed = rawStr.toDoubleOrNull()
        return if (parsed != null && parsed.isFinite() && parsed > 0.0) {
            parsed.coerceAtMost(2000.0)
        } else {
            1.0
        }
    }

    private fun extractJsonArraySlice(raw: String): String? {
        // Strip markdown code fences if present
        val cleaned = raw
            .replace("```json", "", ignoreCase = true)
            .replace("```", "")
            .trim()
        val start = cleaned.indexOf('[')
        val end = cleaned.lastIndexOf(']')
        if (start < 0 || end <= start) return null
        return cleaned.substring(start, end + 1)
    }
}
