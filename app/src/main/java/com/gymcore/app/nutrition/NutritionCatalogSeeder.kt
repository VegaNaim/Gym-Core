package com.gymcore.app.nutrition

import android.content.Context
import android.os.Looper
import android.util.Log
import com.gymcore.app.data.local.AppDatabase
import com.gymcore.app.data.local.NutritionFoodEntity
import org.json.JSONException
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlin.math.max

/**
 * Seeds and upgrades the Room `nutrition_foods` table from `assets/foods_nutrition_db.json`
 * off the main thread, tracking `catalogVersion` and preserving user `lastUsedAt` timestamps.
 */
object NutritionCatalogSeeder {

    private const val TAG = "NutritionCatalogSeeder"
    private const val PREFS_NAME = "nutrition_catalog_seeder_prefs"
    private const val KEY_SEEDED_VERSION = "seeded_catalog_version"

    private val MEXICAN_DISH_KEYWORDS = listOf(
        "taco", "enchilada", "quesadilla", "chilaquil", "pozole", "tamal", "mollete",
        "torta", "sope", "huarache", "gordita", "tostada", "flauta", "burrito",
        "guacamole", "frijol", "elote", "esquite", "ceviche", "aguachile", "birria",
        "carnita", "al pastor", "barbacoa", "cochinita", "mole", "pipian", "menudo",
        "tlalpeno", "nopal", "horchata", "jamaica", "atole", "concha", "churro",
        "enfrijolada", "sincronizada", "picadillo", "tinga", "chicharron", "machaca",
        "huevos a la mexicana", "huevos rancheros", "huevos divorciados", "caldo de pollo",
        "caldo de res", "albóndigas", "albondigas", "pan dulce", "mexican", "mexicana"
    )

    private val seedLock = Any()

    data class ParsedCatalogSeed(
        val catalogVersion: Int,
        val entities: List<NutritionFoodEntity>
    )

    @JvmStatic
    fun seedAsyncIfNeeded(context: Context) {
        val appContext = context.applicationContext
        AppDatabase.databaseWriteExecutor.execute {
            ensureSeededSync(appContext)
        }
    }

    /**
     * Ensures `nutrition_foods` in Room is populated with the latest asset catalog version.
     * Must only be called on a background thread; returns `false` immediately if called on main thread.
     */
    @JvmStatic
    fun ensureSeededSync(context: Context): Boolean {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            seedAsyncIfNeeded(context)
            return false
        }
        val appContext = context.applicationContext
        synchronized(seedLock) {
            return try {
                val db = AppDatabase.getInstance(appContext)
                val dao = db.nutritionFoodDao()
                val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val cachedVersion = prefs.getInt(KEY_SEEDED_VERSION, 0)
                val existingCount = dao.countSync()

                // Fast path: already seeded with latest version and rows present
                val rawJson = readCatalogAsset(appContext) ?: return existingCount > 0
                val parsed = parseCatalogEntities(rawJson)
                if (parsed.entities.isEmpty()) return existingCount > 0

                val dbSeedVersion = dao.getMaxSeedCatalogVersionSync() ?: 0
                if (existingCount >= parsed.entities.size &&
                    cachedVersion >= parsed.catalogVersion &&
                    dbSeedVersion >= parsed.catalogVersion
                ) {
                    return true
                }

                dao.seedPreservingRecents(parsed.entities)
                prefs.edit().putInt(KEY_SEEDED_VERSION, parsed.catalogVersion).apply()
                OfflineFoodMatcher.invalidateCache()
                true
            } catch (e: Exception) {
                Log.w(TAG, "Failed seeding nutrition_foods catalog: ${e.message}", e)
                false
            }
        }
    }

    @JvmStatic
    @Throws(JSONException::class)
    fun parseCatalogEntities(rawJson: String): ParsedCatalogSeed {
        val root = JSONObject(rawJson)
        val version = max(1, root.optInt("version", 1))
        val array = root.getJSONArray("foods")
        val entities = ArrayList<NutritionFoodEntity>(array.length())

        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            val id = obj.getString("id").trim()
            if (id.isEmpty()) continue
            val nameEs = obj.getString("nameEs").trim()
            val nameEn = obj.getString("nameEn").trim()
            val labels = ArrayList<String>()
            val labelsArr = obj.optJSONArray("labels")
            if (labelsArr != null) {
                for (j in 0 until labelsArr.length()) {
                    val label = labelsArr.optString(j, "").trim()
                    if (label.isNotEmpty()) labels.add(label)
                }
            }

            val normName = buildNormalizedName(nameEs, nameEn)
            val tokenSet = LinkedHashSet<String>()
            for (l in labels) {
                val n = OfflineFoodMatcher.normalize(l)
                if (n.isNotEmpty()) tokenSet.add(n)
            }
            val normId = OfflineFoodMatcher.normalize(id.replace('_', ' '))
            if (normId.isNotEmpty()) tokenSet.add(normId)

            val entity = NutritionFoodEntity().apply {
                foodId = id
                this.nameEs = nameEs
                this.nameEn = nameEn
                normalizedName = normName
                category = FoodCategory.fromRaw(obj.optString("category", "MEAL")).name
                colorProfile = FoodColorProfile.fromRaw(obj.optString("colorProfile", "NEUTRAL")).name
                servingGrams = max(1, obj.optInt("servingGrams", 150))
                servingEs = obj.optString("servingEs", "1 porción").trim()
                servingEn = obj.optString("servingEn", "1 serving").trim()
                caloriesPerServing = max(0.0, obj.optDouble("calories", 0.0))
                proteinPerServing = max(0.0, obj.optDouble("proteinGrams", 0.0))
                carbsPerServing = max(0.0, obj.optDouble("carbsGrams", 0.0))
                fatPerServing = max(0.0, obj.optDouble("fatGrams", 0.0))
                searchTokens = tokenSet.joinToString("|")
                isMexicanDish = detectMexicanDish(id, nameEs, labels)
                source = NutritionFoodEntity.SOURCE_SEED_CATALOG
                catalogVersion = version
                lastUsedAt = 0L
            }
            entities.add(entity)
        }
        return ParsedCatalogSeed(version, entities)
    }

    @JvmStatic
    fun mergePreservingLastUsed(
        incoming: List<NutritionFoodEntity>,
        existingLastUsed: Map<String, Long>
    ): List<NutritionFoodEntity> {
        if (existingLastUsed.isEmpty()) return incoming
        for (item in incoming) {
            val prev = existingLastUsed[item.foodId]
            if (prev != null && prev > item.lastUsedAt) {
                item.lastUsedAt = prev
            }
        }
        return incoming
    }

    @JvmStatic
    fun buildNormalizedName(nameEs: String, nameEn: String): String {
        val es = OfflineFoodMatcher.normalize(nameEs)
        val en = OfflineFoodMatcher.normalize(nameEn)
        return when {
            es.isEmpty() -> en
            en.isEmpty() || en == es -> es
            else -> "$es $en"
        }
    }

    @JvmStatic
    fun detectMexicanDish(id: String, nameEs: String, labels: List<String>): Boolean {
        val haystack = buildString {
            append(OfflineFoodMatcher.normalize(id.replace('_', ' '))).append(' ')
            append(OfflineFoodMatcher.normalize(nameEs)).append(' ')
            for (l in labels) {
                append(OfflineFoodMatcher.normalize(l)).append(' ')
            }
        }.lowercase(Locale.US)
        return MEXICAN_DISH_KEYWORDS.any { kw -> haystack.contains(OfflineFoodMatcher.normalize(kw)) }
    }

    private fun readCatalogAsset(appContext: Context): String? {
        return try {
            appContext.assets.open(OfflineFoodMatcher.CATALOG_ASSET_PATH).use { stream ->
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).use { reader ->
                    val sb = StringBuilder()
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        sb.append(line).append('\n')
                    }
                    sb.toString()
                }
            }
        } catch (_: IOException) {
            null
        }
    }
}
