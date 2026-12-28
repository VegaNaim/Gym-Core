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
     * Compact 2-shot system prompt tuned for Gemma 3 1B to emit ONLY a valid JSON array
     * of dish terms and quantities (never calories or macronutrients).
     */
    @JvmStatic
    fun buildSystemPrompt(english: Boolean): String = if (english) {
        "Extract foods as JSON array ONLY. Keys: term, quantity, unit. No prose, no calories.\n" +
            "Input: taco\nOutput: [{\"term\":\"taco\",\"quantity\":1,\"unit\":\"taco\"}]\n" +
            "Input: 2 eggs and 1 slice pizza\nOutput: [{\"term\":\"eggs\",\"quantity\":2,\"unit\":\"piece\"},{\"term\":\"pizza\",\"quantity\":1,\"unit\":\"slice\"}]"
    } else {
        "Extrae alimentos SOLO como arreglo JSON. Claves: term, quantity, unit. Sin texto ni calorías.\n" +
            "Entrada: taco\nSalida: [{\"term\":\"taco\",\"quantity\":1,\"unit\":\"taco\"}]\n" +
            "Entrada: 2 molletes y 1 pizza\nSalida: [{\"term\":\"molletes\",\"quantity\":2,\"unit\":\"pieza\"},{\"term\":\"pizza\",\"quantity\":1,\"unit\":\"rebanada\"}]"
    }

    @JvmStatic
    fun buildUserPrompt(userText: String, english: Boolean): String {
        val clean = userText.trim().take(320)
        return if (english) {
            "Input: $clean\nOutput:"
        } else {
            "Entrada: $clean\nSalida:"
        }
    }

    /**
     * Extracts and sanitizes up to [MAX_ITEMS] dishes from raw LLM text.
     * Tolerates markdown ```json fences, surrounding prose, single `{...}` objects,
     * Spanish/English key aliases, and plain short lists, while strictly discarding
     * any hallucinated calorie/macro fields.
     */
    @JvmStatic
    fun parseRawJson(rawOutput: String?): List<ExtractedDish> {
        if (rawOutput.isNullOrBlank()) return emptyList()
        val cleaned = stripMarkdownFences(rawOutput)

        // 1. Try JSON array `[...]`
        val arraySlice = extractBalancedSlice(cleaned, '[', ']')
        if (arraySlice != null) {
            try {
                val arr = JSONArray(arraySlice)
                return parseJsonArray(arr)
            } catch (_: JSONException) {
            }
        }

        // 2. Try single JSON object `{...}` (common 1B model output for single-item input)
        val objSlice = extractBalancedSlice(cleaned, '{', '}')
        if (objSlice != null) {
            try {
                val obj = JSONObject(objSlice)
                val single = parseJsonObject(obj)
                return if (single != null) listOf(single) else emptyList()
            } catch (_: JSONException) {
            }
        }

        // 3. Last-resort short plain-text list extraction (only if no valid JSON was emitted)
        return parsePlainTextCandidates(cleaned)
    }

    /**
     * Smart local catalog fallback used when Gemma 3 1B returns empty or unparseable output,
     * ensuring inputs like `"taco"`, `"pizza"`, or `"enchiladas verdes"` always resolve cleanly.
     */
    @JvmStatic
    fun extractFallbackDishesFromUserText(
        userText: String,
        catalogSource: FoodScanCatalogSource
    ): List<ExtractedDish> {
        val clean = userText.trim()
        if (clean.length < 2) return emptyList()

        // First try splitting natural phrases into parts (e.g. "2 tacos y 1 pizza")
        val parts = clean
            .split(Regex("\\s*(?:,|;|\\n|\\by\\b|\\be\\b|\\band\\b|\\+)\\s*", RegexOption.IGNORE_CASE))
            .map { it.trim() }
            .filter { it.length >= 2 }
            .take(MAX_ITEMS)

        val dishes = ArrayList<ExtractedDish>()
        for (part in parts) {
            val parsed = parseQuantityAndTerm(part) ?: continue
            val norm = OfflineFoodMatcher.normalize(parsed.term)
            if (findBestRoomMatch(norm, catalogSource) != null) {
                dishes.add(parsed)
            }
        }
        if (dishes.isNotEmpty()) return dishes

        // Fallback to searching the whole raw phrase directly
        val whole = parseQuantityAndTerm(clean) ?: return emptyList()
        val normWhole = OfflineFoodMatcher.normalize(whole.term)
        return if (findBestRoomMatch(normWhole, catalogSource) != null) listOf(whole) else emptyList()
    }

    private fun parseJsonArray(arr: JSONArray): List<ExtractedDish> {
        val result = ArrayList<ExtractedDish>(minOf(arr.length(), MAX_ITEMS))
        for (i in 0 until arr.length()) {
            if (result.size >= MAX_ITEMS) break
            val obj = arr.optJSONObject(i) ?: continue
            parseJsonObject(obj)?.let { result.add(it) }
        }
        return result
    }

    private fun parseJsonObject(obj: JSONObject): ExtractedDish? {
        val term = extractTerm(obj) ?: return null
        val explicitGrams = extractPositiveNumber(obj, "grams", "gramos", "g")
        if (explicitGrams != null) {
            return ExtractedDish(term = term, quantity = explicitGrams, unit = "g")
        }
        val qty = extractQuantity(obj)
        val unitRaw = extractString(obj, "unit", "unidad").orEmpty()
        val unit = normalizeUnit(unitRaw.ifBlank { if (term.lowercase(Locale.ROOT).contains("taco")) "taco" else "porcion" })
        return ExtractedDish(term = term, quantity = qty, unit = unit)
    }

    private fun parsePlainTextCandidates(raw: String): List<ExtractedDish> {
        val withoutNoise = raw.trim()
        if (withoutNoise.isEmpty() || withoutNoise.length > 220) return emptyList()
        // Avoid treating arbitrary long prose sentences as food lists
        val lines = withoutNoise
            .split(Regex("[,\\n;]+"))
            .map { it.replace(Regex("^[-*•\\d.)\\s]+"), "").trim() }
            .filter { it.length in 2..40 && it.split(' ').size <= 5 }
            .take(MAX_ITEMS)
        if (lines.isEmpty()) return emptyList()
        val out = ArrayList<ExtractedDish>(lines.size)
        for (line in lines) {
            val lower = line.lowercase(Locale.ROOT)
            if (lower.startsWith("http") ||
                lower.contains("json") ||
                lower.contains("lo siento") ||
                lower.contains("sorry") ||
                line.contains('{') ||
                line.contains('}') ||
                line.contains('[') ||
                line.contains(']')
            ) {
                continue
            }
            parseQuantityAndTerm(line)?.let { out.add(it) }
        }
        return out
    }

    private fun parseQuantityAndTerm(rawPart: String): ExtractedDish? {
        val trimmed = rawPart.trim().take(80)
        if (trimmed.length < 2) return null
        val match = Regex("^(\\d+(?:[.,]\\d+)?)\\s*(g|gr|grs|gramos?|kg|ml|oz|tazas?|vasos?|piezas?|pzas?|rebanadas?|tacos?|platos?)?\\s+(.+)$", RegexOption.IGNORE_CASE)
            .find(trimmed)
        return if (match != null) {
            val qty = match.groupValues[1].replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 } ?: 1.0
            val rawUnit = match.groupValues[2]
            val term = match.groupValues[3].trim()
            if (term.length < 2) return null
            val unit = normalizeUnit(rawUnit.ifBlank { if (term.lowercase(Locale.ROOT).contains("taco")) "taco" else "porcion" })
            ExtractedDish(term = term, quantity = qty.coerceAtMost(2000.0), unit = unit)
        } else {
            val unit = if (trimmed.lowercase(Locale.ROOT).contains("taco")) "taco" else "porcion"
            ExtractedDish(term = trimmed, quantity = 1.0, unit = unit)
        }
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
        val raw = extractString(obj, "term", "name", "dish", "food", "platillo", "alimento").orEmpty().trim()
        return raw.takeIf { it.length >= 2 }?.take(80)
    }

    private fun extractString(obj: JSONObject, vararg keys: String): String? {
        for (k in keys) {
            if (obj.has(k) && !obj.isNull(k)) {
                val v = obj.optString(k, "").trim()
                if (v.isNotEmpty()) return v
            }
        }
        return null
    }

    private fun extractPositiveNumber(obj: JSONObject, vararg keys: String): Double? {
        for (k in keys) {
            if (!obj.has(k) || obj.isNull(k)) continue
            val d = obj.optDouble(k, Double.NaN)
            if (d.isFinite() && d > 0.0) return d.coerceAtMost(2000.0)
            val s = obj.optString(k, "").trim().replace(',', '.')
            val parsed = s.toDoubleOrNull()
            if (parsed != null && parsed.isFinite() && parsed > 0.0) {
                return parsed.coerceAtMost(2000.0)
            }
        }
        return null
    }

    private fun extractQuantity(obj: JSONObject): Double {
        return extractPositiveNumber(obj, "quantity", "qty", "cantidad") ?: 1.0
    }

    private fun stripMarkdownFences(raw: String): String =
        raw.replace("```json", "", ignoreCase = true)
            .replace("```", "")
            .trim()

    private fun extractBalancedSlice(raw: String, openChar: Char, closeChar: Char): String? {
        val start = raw.indexOf(openChar)
        if (start < 0) return null
        var depth = 0
        var inString = false
        var escaped = false
        for (i in start until raw.length) {
            val ch = raw[i]
            if (escaped) {
                escaped = false
                continue
            }
            if (ch == '\\') {
                escaped = true
                continue
            }
            if (ch == '"') {
                inString = !inString
                continue
            }
            if (!inString) {
                if (ch == openChar) depth++
                else if (ch == closeChar) {
                    depth--
                    if (depth == 0) {
                        return raw.substring(start, i + 1)
                    }
                }
            }
        }
        return null
    }
}
