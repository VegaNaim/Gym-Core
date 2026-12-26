package com.gymcore.app.nutrition

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Looper
import com.gymcore.app.data.local.AppDatabase
import org.json.JSONException
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.text.Normalizer
import java.util.Collections
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object OfflineFoodMatcher {
    const val CATALOG_ASSET_PATH = "foods_nutrition_db.json"
    const val DEFAULT_TOP_CANDIDATES = 5

    /** Minimum ML Kit confidence for a label to count as evidence that the photo shows food/drink. */
    const val FOOD_LABEL_MIN_CONFIDENCE = 0.55f

    /** Minimum label-only score (prevents a single generic "Food" tag + random background color from passing). */
    const val MIN_CONFIDENT_LABEL_SCORE = 1.0

    /** Minimum combined score (labels + HSV color profile) of the best candidate to trust it. */
    const val MIN_CONFIDENT_COMBINED_SCORE = 1.65

    /** Generic labels that describe containers, not food: never count as food evidence. */
    private val CONTAINER_LABELS = setOf("bowl", "cup", "mug", "glass", "bottle")

    private val IGNORED_NOISE_LABELS = setOf(
        "tableware", "dishware", "plate", "cutlery", "fork", "spoon", "knife",
        "table", "wood", "hand", "finger", "kitchenware", "serveware", "linen",
        "napkin", "furniture", "room", "indoor", "recipe", "plant", "material",
        "plastic", "ceramic", "metal", "porcelain", "countertop", "silverware"
    )

    private val GENERIC_FOOD_LABELS = setOf(
        "food", "dish", "cuisine", "meal", "ingredient", "natural foods", "whole food",
        "produce", "fast food", "junk food", "comfort food", "breakfast", "lunch",
        "dinner", "brunch", "supper", "snack", "drink", "beverage", "fruit",
        "vegetable", "meat", "seafood", "dairy", "dessert", "baked goods", "pastry",
        "bowl", "cup", "mug", "glass", "bottle", "fried food", "superfood",
        "vegetarian food", "vegan nutrition", "side dish", "staple food", "finger food"
    )

    private val DEFAULT_FALLBACK_IDS = listOf(
        "chicken_rice_broccoli",
        "enchiladas_rojas_pollo",
        "scrambled_eggs",
        "tacos_al_pastor",
        "greek_yogurt_plain"
    )

    @Volatile
    private var cachedCatalog: List<FoodCatalogItem>? = null

    class ScoredCatalogMatch(
        @JvmField val item: FoodCatalogItem,
        @JvmField val score: Double
    )

    class VisualLabel(
        @JvmField val text: String,
        @JvmField val confidence: Float
    )

    class ImageColorProfile(
        @JvmField val greenRatio: Float,
        @JvmField val warmRedRatio: Float,
        @JvmField val goldenBrownRatio: Float,
        @JvmField val darkRatio: Float,
        @JvmField val brightNeutralRatio: Float
    ) {
        fun dominantColorProfile(hasSauceCue: Boolean): FoodColorProfile {
            if (warmRedRatio >= 0.22f && warmRedRatio >= greenRatio && warmRedRatio >= darkRatio) {
                return FoodColorProfile.RED_SAUCE
            }
            if (greenRatio >= 0.20f && greenRatio >= warmRedRatio && greenRatio >= darkRatio) {
                return if (hasSauceCue) FoodColorProfile.GREEN_SAUCE else FoodColorProfile.FRESH_GREEN
            }
            if (darkRatio >= 0.26f && darkRatio >= goldenBrownRatio) {
                return FoodColorProfile.BROWN_BEAN_MEAT
            }
            if (goldenBrownRatio >= 0.26f) {
                return FoodColorProfile.GOLDEN_BAKED
            }
            if (brightNeutralRatio >= 0.34f) {
                return FoodColorProfile.WHITE_DAIRY
            }
            return FoodColorProfile.NEUTRAL
        }

        companion object {
            @JvmStatic
            fun fromHsvPixels(hsvSamples: Array<FloatArray>): ImageColorProfile {
                if (hsvSamples.isEmpty()) {
                    return ImageColorProfile(0f, 0f, 0f, 0f, 0f)
                }
                val total = hsvSamples.size
                var green = 0
                var warmRed = 0
                var golden = 0
                var dark = 0
                var brightNeutral = 0

                for (hsv in hsvSamples) {
                    val h = hsv[0]
                    val s = hsv[1]
                    val v = hsv[2]
                    when {
                        v < 0.24f || (h in 8f..46f && s >= 0.18f && v <= 0.45f) -> dark++
                        s < 0.18f && v > 0.72f -> brightNeutral++
                        h in 56f..165f && s >= 0.20f && v >= 0.16f -> green++
                        (h < 23f || h >= 342f) && s >= 0.30f && v >= 0.24f -> warmRed++
                        h >= 23f && h < 56f && s >= 0.22f && v > 0.45f -> golden++
                    }
                }
                return ImageColorProfile(
                    green.toFloat() / total,
                    warmRed.toFloat() / total,
                    golden.toFloat() / total,
                    dark.toFloat() / total,
                    brightNeutral.toFloat() / total
                )
            }

            @JvmStatic
            fun extractFromBitmap(bitmap: Bitmap): ImageColorProfile {
                val width = max(1, bitmap.width)
                val height = max(1, bitmap.height)
                // Focus on the central 60% crop where the dish sits, ignoring table/plate rims
                val cropX = max(0, (width * 0.20f).roundToInt())
                val cropY = max(0, (height * 0.20f).roundToInt())
                val cropW = max(1, min(width - cropX, (width * 0.60f).roundToInt()))
                val cropH = max(1, min(height - cropY, (height * 0.60f).roundToInt()))

                val grid = 28
                val samples = Array(grid * grid) { FloatArray(3) }
                var idx = 0
                for (gy in 0 until grid) {
                    var py = cropY + ((gy + 0.5f) * cropH / grid).toInt()
                    if (py >= height) py = height - 1
                    for (gx in 0 until grid) {
                        var px = cropX + ((gx + 0.5f) * cropW / grid).toInt()
                        if (px >= width) px = width - 1
                        val pixel = bitmap.getPixel(px, py)
                        Color.colorToHSV(pixel, samples[idx])
                        idx++
                    }
                }
                return fromHsvPixels(samples)
            }
        }
    }

    private class NormalizedVisualLabel(
        val text: String,
        val confidence: Float,
        val generic: Boolean
    )

    private class ScoredItem(
        val item: FoodCatalogItem,
        val score: Double
    )

    @JvmStatic
    fun invalidateCache() {
        cachedCatalog = null
    }

    @JvmStatic
    fun loadCatalog(context: Context): List<FoodCatalogItem> {
        cachedCatalog?.let { return it }
        synchronized(this) {
            cachedCatalog?.let { return it }
            val appContext = context.applicationContext
            val isMainThread = try {
                Looper.myLooper() == Looper.getMainLooper()
            } catch (_: RuntimeException) {
                false
            }

            // Primary source of truth: Room `nutrition_foods` table (queried off the main thread)
            if (!isMainThread) {
                try {
                    NutritionCatalogSeeder.ensureSeededSync(appContext)
                    val roomItems = AppDatabase.getInstance(appContext)
                        .nutritionFoodDao()
                        .getAllSync()
                    if (roomItems.isNotEmpty()) {
                        val mapped = Collections.unmodifiableList(roomItems.map { it.toFoodCatalogItem() })
                        cachedCatalog = mapped
                        return mapped
                    }
                } catch (_: Exception) {
                    // Fall back safely to asset JSON (e.g. JVM tests without Android SQLite)
                }
            } else {
                // Trigger background seeding so subsequent scans read directly from Room
                NutritionCatalogSeeder.seedAsyncIfNeeded(appContext)
            }

            return loadCatalogFromAssets(appContext)
        }
    }

    @JvmStatic
    @JvmOverloads
    fun searchCatalogInRoom(
        context: Context,
        rawQuery: String,
        english: Boolean = false,
        limit: Int = 20
    ): List<FoodCatalogItem> {
        val norm = normalize(rawQuery)
        if (norm.isEmpty() || limit <= 0) return emptyList()
        val appContext = context.applicationContext
        val isMainThread = try {
            Looper.myLooper() == Looper.getMainLooper()
        } catch (_: RuntimeException) {
            false
        }
        if (!isMainThread) {
            try {
                NutritionCatalogSeeder.ensureSeededSync(appContext)
                val matches = AppDatabase.getInstance(appContext)
                    .nutritionFoodDao()
                    .searchSync(norm, limit)
                if (matches.isNotEmpty()) {
                    return matches.map { it.toFoodCatalogItem() }
                }
            } catch (_: Exception) {
            }
        }
        return searchByText(loadCatalog(appContext), rawQuery, english, limit)
    }

    @JvmStatic
    fun markFoodUsedAsync(context: Context, foodId: String?) {
        if (foodId.isNullOrBlank()) return
        val appContext = context.applicationContext
        val now = System.currentTimeMillis()
        AppDatabase.databaseWriteExecutor.execute {
            try {
                AppDatabase.getInstance(appContext)
                    .nutritionFoodDao()
                    .markUsedSync(foodId.trim(), now)
            } catch (_: Exception) {
            }
        }
    }

    private fun loadCatalogFromAssets(appContext: Context): List<FoodCatalogItem> {
        return try {
            appContext.assets.open(CATALOG_ASSET_PATH).use { stream ->
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).use { reader ->
                    val sb = StringBuilder()
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        sb.append(line).append('\n')
                    }
                    val parsed = parseCatalog(sb.toString())
                    cachedCatalog = parsed
                    parsed
                }
            }
        } catch (_: IOException) {
            emptyList()
        } catch (_: JSONException) {
            emptyList()
        }
    }

    @JvmStatic
    @Throws(JSONException::class)
    fun parseCatalog(rawJson: String): List<FoodCatalogItem> {
        val root = JSONObject(rawJson)
        val array = root.getJSONArray("foods")
        val items = ArrayList<FoodCatalogItem>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            val labels = ArrayList<String>()
            val labelsArr = obj.optJSONArray("labels")
            if (labelsArr != null) {
                for (j in 0 until labelsArr.length()) {
                    val label = labelsArr.optString(j, "").trim()
                    if (label.isNotEmpty()) {
                        labels.add(label)
                    }
                }
            }
            items.add(
                FoodCatalogItem(
                    id = obj.getString("id"),
                    nameEs = obj.getString("nameEs"),
                    nameEn = obj.getString("nameEn"),
                    category = FoodCategory.fromRaw(obj.optString("category", "MEAL")),
                    colorProfile = FoodColorProfile.fromRaw(obj.optString("colorProfile", "NEUTRAL")),
                    servingGrams = obj.optInt("servingGrams", 150),
                    servingEs = obj.optString("servingEs", "1 porción"),
                    servingEn = obj.optString("servingEn", "1 serving"),
                    calories = obj.optInt("calories", 0),
                    proteinGrams = obj.optDouble("proteinGrams", 0.0),
                    carbsGrams = obj.optDouble("carbsGrams", 0.0),
                    fatGrams = obj.optDouble("fatGrams", 0.0),
                    labels = labels
                )
            )
        }
        return Collections.unmodifiableList(items)
    }

    @JvmStatic
    fun matchVisualLabels(
        catalog: List<FoodCatalogItem>,
        visualLabels: List<VisualLabel?>,
        maxResults: Int
    ): List<FoodCatalogItem> = matchVisualLabels(catalog, visualLabels, null, maxResults)

    @JvmStatic
    fun matchVisualLabels(
        catalog: List<FoodCatalogItem>,
        visualLabels: List<VisualLabel?>,
        colorProfile: ImageColorProfile?,
        maxResults: Int
    ): List<FoodCatalogItem> {
        if (catalog.isEmpty() || maxResults <= 0) {
            return emptyList()
        }

        val activeLabels = ArrayList<NormalizedVisualLabel>()
        var hasSauceCue = false
        var hasMexicanCue = false
        for (label in visualLabels) {
            val text = label?.text ?: continue
            val norm = normalize(text)
            if (norm.isEmpty() || norm in IGNORED_NOISE_LABELS) {
                continue
            }
            if (norm.contains("sauce") || norm.contains("salsa") || norm.contains("gravy") ||
                norm.contains("dip") || norm.contains("stew") || norm.contains("soup")
            ) {
                hasSauceCue = true
            }
            if (norm.contains("mexican") || norm.contains("tortilla") || norm.contains("enchilada") ||
                norm.contains("taco") || norm.contains("chilaquil") || norm.contains("quesadilla")
            ) {
                hasMexicanCue = true
            }
            val conf = max(0.1f, min(1.0f, label.confidence))
            val generic = norm in GENERIC_FOOD_LABELS
            activeLabels.add(NormalizedVisualLabel(norm, conf, generic))
        }

        val scored = ArrayList<ScoredItem>(catalog.size)
        for (item in catalog) {
            val score = scoreItemForVisualLabels(
                item, activeLabels, colorProfile, hasSauceCue, hasMexicanCue
            )
            if (score > 0.0) {
                scored.add(ScoredItem(item, score))
            }
        }

        if (scored.isEmpty()) {
            return pickFallbackItems(catalog, maxResults)
        }

        scored.sortWith { a, b ->
            val cmp = b.score.compareTo(a.score)
            if (cmp != 0) cmp else a.item.id.compareTo(b.item.id)
        }

        val selected = ArrayList<FoodCatalogItem>(maxResults)
        val seenIds = HashSet<String>()
        for (entry in scored) {
            if (selected.size >= maxResults) break
            if (seenIds.add(entry.item.id)) {
                selected.add(entry.item)
            }
        }

        if (selected.size < maxResults) {
            for (fallback in pickFallbackItems(catalog, maxResults)) {
                if (selected.size >= maxResults) break
                if (seenIds.add(fallback.id)) {
                    selected.add(fallback)
                }
            }
        }
        return selected
    }

    private fun scoreItemForVisualLabels(
        item: FoodCatalogItem,
        labels: List<NormalizedVisualLabel>,
        colorProfile: ImageColorProfile?,
        hasSauceCue: Boolean,
        hasMexicanCue: Boolean
    ): Double {
        if (labels.isEmpty() && colorProfile == null) {
            return 0.0
        }

        val normEs = normalize(item.nameEs)
        val normEn = normalize(item.nameEn)
        val normItemLabels = item.labels.map { normalize(it) }

        var score = 0.0
        var specificHits = 0

        for (vl in labels) {
            var bestForThisLabel = 0.0
            var hitSpecific = false

            for (i in normItemLabels.indices) {
                val itemLabel = normItemLabels[i]
                if (itemLabel == vl.text) {
                    if (vl.generic) {
                        bestForThisLabel = max(bestForThisLabel, vl.confidence * 0.85)
                    } else {
                        val primaryBonus = when (i) {
                            0 -> 1.8
                            1 -> 0.6
                            else -> 0.0
                        }
                        bestForThisLabel = max(bestForThisLabel, vl.confidence * (4.6 + primaryBonus))
                        hitSpecific = true
                    }
                } else if (!vl.generic && vl.text.length >= 4 && itemLabel.length >= 4) {
                    if (containsWholeWord(itemLabel, vl.text) || containsWholeWord(vl.text, itemLabel)) {
                        bestForThisLabel = max(bestForThisLabel, vl.confidence * 3.1)
                        hitSpecific = true
                    }
                }
            }

            if (!vl.generic && vl.text.length >= 3) {
                if (containsWholeWord(normEn, vl.text) || containsWholeWord(normEs, vl.text)) {
                    bestForThisLabel = max(bestForThisLabel, vl.confidence * 3.6)
                    hitSpecific = true
                }
            }

            // Category alignment boost for broad visual cues
            bestForThisLabel += categoryCueBonus(item.category, vl.text, vl.confidence)

            if (hitSpecific) {
                specificHits++
            }
            score += bestForThisLabel
        }

        // Synergy bonus when a composite dish matches 2+ distinct specific visual cues
        if (specificHits >= 2) {
            score += (specificHits - 1) * 2.4
        }

        // High-precision HSV colorProfile scoring to disambiguate generic ML Kit labels
        // (e.g., Enchiladas rojas / verdes vs Molletes con frijoles)
        if (colorProfile != null) {
            score += colorProfileScore(item, colorProfile, hasSauceCue, hasMexicanCue)
        }

        return score
    }

    private fun categoryCueBonus(category: FoodCategory, normLabel: String, conf: Float): Double {
        return when (category) {
            FoodCategory.DRINK -> if (normLabel in setOf(
                    "drink", "beverage", "cup", "mug", "glass", "bottle", "smoothie", "coffee", "juice"
                )
            ) conf * 0.9 else 0.0

            FoodCategory.VEGGIE_FRUIT -> if (normLabel in setOf(
                    "fruit", "vegetable", "produce", "natural foods"
                )
            ) conf * 0.8 else 0.0

            FoodCategory.PROTEIN -> if (normLabel in setOf(
                    "meat", "seafood", "fish", "poultry"
                )
            ) conf * 0.7 else 0.0

            FoodCategory.DAIRY -> if (normLabel in setOf(
                    "dairy", "cheese", "yogurt", "milk"
                )
            ) conf * 0.85 else 0.0

            FoodCategory.SNACK -> if (normLabel in setOf(
                    "snack", "dessert", "pastry", "nut"
                )
            ) conf * 0.75 else 0.0

            FoodCategory.CARBS -> if (normLabel in setOf(
                    "baked goods", "bread", "cereal", "pasta"
                )
            ) conf * 0.65 else 0.0

            FoodCategory.MEAL -> if (normLabel in setOf(
                    "meal", "dish", "fast food", "cuisine", "lunch", "dinner"
                )
            ) conf * 0.55 else 0.0
        }
    }

    @JvmStatic
    fun colorProfileScore(
        item: FoodCatalogItem,
        profile: ImageColorProfile,
        hasSauceCue: Boolean,
        hasMexicanCue: Boolean
    ): Double {
        var delta = 0.0
        val expected = item.colorProfile
        val redDominant = profile.warmRedRatio >= 0.22f &&
            profile.warmRedRatio >= profile.greenRatio * 1.15f
        val greenDominant = profile.greenRatio >= 0.20f &&
            profile.greenRatio >= profile.warmRedRatio * 1.15f
        val brownDarkDominant = profile.darkRatio >= 0.26f &&
            profile.darkRatio >= profile.warmRedRatio &&
            profile.darkRatio >= profile.greenRatio
        val goldenDominant = profile.goldenBrownRatio >= 0.26f
        val whiteDominant = profile.brightNeutralRatio >= 0.34f

        when (expected) {
            FoodColorProfile.RED_SAUCE -> {
                if (redDominant) {
                    val strength = min(1.5, profile.warmRedRatio / 0.28)
                    delta += 3.6 * strength
                    if (hasSauceCue) delta += 2.2
                    if (hasMexicanCue && item.category == FoodCategory.MEAL) delta += 1.2
                } else if (profile.warmRedRatio >= 0.14f) {
                    delta += 1.1
                } else if (greenDominant || brownDarkDominant) {
                    delta -= 2.0
                }
            }

            FoodColorProfile.GREEN_SAUCE -> {
                if (greenDominant) {
                    val strength = min(1.5, profile.greenRatio / 0.25)
                    delta += 3.8 * strength
                    if (hasSauceCue) delta += 2.3
                    if (hasMexicanCue && item.category == FoodCategory.MEAL) delta += 1.2
                } else if (profile.greenRatio >= 0.14f) {
                    delta += 1.0
                } else if (redDominant || brownDarkDominant) {
                    delta -= 2.1
                }
            }

            FoodColorProfile.FRESH_GREEN -> {
                if (greenDominant) {
                    val strength = min(1.4, profile.greenRatio / 0.28)
                    delta += 3.0 * strength
                    if (!hasSauceCue) delta += 0.9
                } else if (profile.greenRatio >= 0.14f) {
                    delta += 0.8
                } else if (redDominant) {
                    delta -= 1.5
                }
            }

            FoodColorProfile.BROWN_BEAN_MEAT -> {
                if (brownDarkDominant) {
                    val strength = min(1.45, profile.darkRatio / 0.32)
                    delta += 3.4 * strength
                } else if (profile.darkRatio >= 0.18f && !redDominant && !greenDominant) {
                    delta += 1.0
                } else if (redDominant || greenDominant) {
                    delta -= 2.2
                }
            }

            FoodColorProfile.GOLDEN_BAKED -> {
                if (goldenDominant && !redDominant && !greenDominant) {
                    val strength = min(1.4, profile.goldenBrownRatio / 0.34)
                    delta += 2.8 * strength
                } else if (profile.goldenBrownRatio >= 0.18f && !redDominant && !greenDominant) {
                    delta += 0.9
                } else if (redDominant && hasSauceCue) {
                    delta -= 1.6
                } else if (greenDominant && hasSauceCue) {
                    delta -= 1.6
                }
            }

            FoodColorProfile.WHITE_DAIRY -> {
                if (whiteDominant && !redDominant && !greenDominant) {
                    val strength = min(1.4, profile.brightNeutralRatio / 0.42)
                    delta += 3.0 * strength
                } else if (profile.brightNeutralRatio >= 0.24f && !redDominant && !brownDarkDominant) {
                    delta += 0.8
                } else if (redDominant || brownDarkDominant) {
                    delta -= 1.5
                }
            }

            FoodColorProfile.NEUTRAL -> {
                if (!redDominant && !greenDominant && !brownDarkDominant) {
                    delta += 0.35
                }
            }
        }
        return delta
    }

    @JvmStatic
    fun searchByText(
        catalog: List<FoodCatalogItem>,
        rawQuery: String?,
        english: Boolean,
        limit: Int
    ): List<FoodCatalogItem> = searchByTextScored(catalog, rawQuery, english, limit).map { it.item }

    @JvmStatic
    fun searchByTextScored(
        catalog: List<FoodCatalogItem>,
        rawQuery: String?,
        english: Boolean,
        limit: Int
    ): List<ScoredCatalogMatch> {
        if (catalog.isEmpty() || limit <= 0) {
            return emptyList()
        }
        val query = normalize(rawQuery ?: "")
        if (query.isEmpty()) {
            return emptyList()
        }
        val tokens = query.split(Regex("\\s+"))

        val scored = ArrayList<ScoredItem>()
        for (item in catalog) {
            val primaryName = normalize(item.getLocalizedName(english))
            val secondaryName = normalize(item.getLocalizedName(!english))

            var score = when {
                primaryName == query || secondaryName == query -> 100.0
                primaryName.startsWith(query) -> 70.0
                secondaryName.startsWith(query) -> 55.0
                containsWholeWord(primaryName, query) -> 48.0
                containsWholeWord(secondaryName, query) -> 44.0
                primaryName.contains(query) -> 36.0
                secondaryName.contains(query) -> 28.0
                else -> 0.0
            }

            if (tokens.size > 1) {
                var tokenMatches = 0
                for (token in tokens) {
                    if (token.length < 2) continue
                    if (primaryName.contains(token) || secondaryName.contains(token)) {
                        tokenMatches++
                    } else if (item.labels.any { normalize(it).contains(token) }) {
                        tokenMatches++
                    }
                }
                if (tokenMatches == tokens.size) {
                    score += 42.0
                } else if (tokenMatches > 0) {
                    score += tokenMatches * 12.0
                }
            }

            if (score == 0.0) {
                for (label in item.labels) {
                    val normLabel = normalize(label)
                    if (normLabel == query) {
                        score += 24.0
                        break
                    } else if (normLabel.startsWith(query) || normLabel.contains(query)) {
                        score += 14.0
                        break
                    }
                }
            }

            if (score > 0.0) {
                scored.add(ScoredItem(item, score))
            }
        }

        scored.sortWith { a, b ->
            val cmp = b.score.compareTo(a.score)
            if (cmp != 0) {
                cmp
            } else {
                a.item.getLocalizedName(english).length.compareTo(
                    b.item.getLocalizedName(english).length
                )
            }
        }

        val count = min(limit, scored.size)
        val result = ArrayList<ScoredCatalogMatch>(count)
        for (i in 0 until count) {
            val entry = scored[i]
            result.add(ScoredCatalogMatch(entry.item, entry.score))
        }
        return result
    }

    /**
     * Confidence gate for the offline scanner. Returns true only when ML Kit produced at least one
     * food/drink related label with confidence >= [FOOD_LABEL_MIN_CONFIDENCE] AND the best
     * catalog candidate's combined score (labels + HSV color) reaches
     * [MIN_CONFIDENT_COMBINED_SCORE]. Otherwise the result must be shown as uncertain.
     */
    @JvmStatic
    fun isConfidentFoodMatch(
        catalog: List<FoodCatalogItem>,
        visualLabels: List<VisualLabel?>,
        colorProfile: ImageColorProfile?
    ): Boolean {
        if (catalog.isEmpty()) {
            return false
        }
        val activeLabels = ArrayList<NormalizedVisualLabel>()
        var hasSauceCue = false
        var hasMexicanCue = false
        var hasFoodEvidence = false
        for (label in visualLabels) {
            val text = label?.text ?: continue
            val norm = normalize(text)
            if (norm.isEmpty() || norm in IGNORED_NOISE_LABELS) {
                continue
            }
            val generic = norm in GENERIC_FOOD_LABELS
            val conf = max(0.1f, min(1.0f, label.confidence))
            if (norm.contains("sauce") || norm.contains("salsa") || norm.contains("stew") ||
                norm.contains("soup")
            ) {
                hasSauceCue = true
            }
            if (norm.contains("mexican") || norm.contains("tortilla") || norm.contains("taco")) {
                hasMexicanCue = true
            }
            if (label.confidence >= FOOD_LABEL_MIN_CONFIDENCE &&
                norm !in CONTAINER_LABELS &&
                (generic || matchesAnyCatalogItem(catalog, norm))
            ) {
                hasFoodEvidence = true
            }
            activeLabels.add(NormalizedVisualLabel(norm, conf, generic))
        }
        if (!hasFoodEvidence) {
            return false
        }
        var bestCombined = 0.0
        var bestLabelOnly = 0.0
        for (item in catalog) {
            val labelOnly = scoreItemForVisualLabels(
                item, activeLabels, null, hasSauceCue, hasMexicanCue
            )
            val combined = scoreItemForVisualLabels(
                item, activeLabels, colorProfile, hasSauceCue, hasMexicanCue
            )
            if (labelOnly > bestLabelOnly) bestLabelOnly = labelOnly
            if (combined > bestCombined) bestCombined = combined
        }
        return bestLabelOnly >= MIN_CONFIDENT_LABEL_SCORE &&
            bestCombined >= MIN_CONFIDENT_COMBINED_SCORE
    }

    /**
     * Full offline visual classification pipeline used by [FoodPhotoAnalyzer]:
     * evaluates the strict food-confidence threshold and returns either a confident dish match
     * or an explicit `isUncertain = true` result with zeroed macros and no fake suggestions.
     */
    @JvmStatic
    fun analyzeVisualLabels(
        catalog: List<FoodCatalogItem>,
        visualLabels: List<VisualLabel?>,
        colorProfile: ImageColorProfile?,
        english: Boolean
    ): FoodAnalysisResult {
        val tagTexts = visualLabels.mapNotNull { it?.text }
        if (!isConfidentFoodMatch(catalog, visualLabels, colorProfile)) {
            return buildUncertainResult(emptyList(), tagTexts)
        }
        val topMatches = matchVisualLabels(
            catalog, visualLabels, colorProfile, DEFAULT_TOP_CANDIDATES
        )
        if (topMatches.isEmpty()) {
            return buildUncertainResult(emptyList(), tagTexts)
        }
        return buildLocalResult(topMatches, tagTexts, english)
    }

    private fun matchesAnyCatalogItem(catalog: List<FoodCatalogItem>, normLabel: String): Boolean {
        if (normLabel.length < 3) {
            return false
        }
        for (item in catalog) {
            if (item.labels.any { normalize(it) == normLabel }) {
                return true
            }
            if (containsWholeWord(normalize(item.nameEn), normLabel) ||
                containsWholeWord(normalize(item.nameEs), normLabel)
            ) {
                return true
            }
        }
        return false
    }

    /**
     * "Not sure" result: no invented macros (all 0) and empty name; keeps visual suggestions so the
     * user can pick the exact dish or search the local catalog manually.
     */
    @JvmStatic
    fun buildUncertainResult(
        suggestions: List<FoodCatalogItem>,
        visualTagTexts: List<String>
    ): FoodAnalysisResult = FoodAnalysisResult(
        true, "", "", 0, 0.0, 0.0, 0.0,
        emptyList(), FoodCategory.MEAL, 100, false,
        suggestions, visualTagTexts, true
    )

    @JvmStatic
    fun buildLocalResult(
        topMatches: List<FoodCatalogItem>,
        visualTagTexts: List<String>,
        english: Boolean
    ): FoodAnalysisResult {
        val primary = topMatches[0]
        val item = FoodAnalysisResult.DetectedItem(
            primary.getLocalizedName(english),
            primary.getLocalizedServing(english),
            primary.calories,
            primary.proteinGrams,
            primary.carbsGrams,
            primary.fatGrams
        )
        return FoodAnalysisResult(
            true,
            primary.getLocalizedName(english),
            primary.getLocalizedServing(english),
            primary.calories,
            primary.proteinGrams,
            primary.carbsGrams,
            primary.fatGrams,
            listOf(item),
            primary.category,
            primary.servingGrams,
            false,
            topMatches,
            visualTagTexts
        )
    }

    private fun pickFallbackItems(
        catalog: List<FoodCatalogItem>,
        maxResults: Int
    ): List<FoodCatalogItem> {
        val result = ArrayList<FoodCatalogItem>(maxResults)
        for (fallbackId in DEFAULT_FALLBACK_IDS) {
            if (result.size >= maxResults) break
            val match = catalog.firstOrNull { it.id == fallbackId }
            if (match != null) {
                result.add(match)
            }
        }
        for (item in catalog) {
            if (result.size >= maxResults) break
            if (item !in result) {
                result.add(item)
            }
        }
        return result
    }

    @JvmStatic
    fun containsWholeWord(haystack: String, needle: String): Boolean {
        if (haystack.isEmpty() || needle.isEmpty()) {
            return false
        }
        return " $haystack ".contains(" $needle ")
    }

    @JvmStatic
    fun normalize(input: String): String {
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
        val stripped = decomposed.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
        return stripped.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
