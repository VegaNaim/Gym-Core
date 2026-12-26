package com.gymcore.app.nutrition

import android.content.Context
import org.json.JSONException
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.Collections
import java.util.Locale

/**
 * Decoupled manifest contract for the on-device LiteRT Mexican food classifier.
 * Allows retraining/updating `mexican_food_classifier.tflite` and `mexican_food_labels.json`
 * without changing Kotlin inference code.
 */
data class MexicanFoodClass(
    val index: Int,
    val foodId: String,
    val labelEs: String,
    val labelEn: String
) {
    fun localizedLabel(english: Boolean): String = if (english) labelEn else labelEs
}

data class MexicanFoodLabelsManifest(
    val modelVersion: String,
    val inputSize: Int,
    val inputType: InputType,
    val mean: Float,
    val std: Float,
    val confidenceThreshold: Float,
    val uncertainThreshold: Float,
    val classes: List<MexicanFoodClass>
) {
    enum class InputType {
        UINT8,
        FLOAT32;

        companion object {
            fun fromRaw(raw: String?): InputType =
                if ("FLOAT32".equals(raw?.trim(), ignoreCase = true)) FLOAT32 else UINT8
        }
    }

    private val byIndex: Map<Int, MexicanFoodClass> = classes.associateBy { it.index }

    fun classForIndex(index: Int): MexicanFoodClass? = byIndex[index]

    /**
     * Returns any `foodId` in the manifest that is missing from `catalogIds`.
     * An empty list guarantees 100% deterministic resolution against Room `nutrition_foods`.
     */
    fun findMissingCatalogIds(catalogIds: Set<String>): List<String> =
        classes.map { it.foodId }.filter { it !in catalogIds }

    companion object {
        const val DEFAULT_LABELS_ASSET_PATH = "models/mexican_food_labels.json"
        const val DEFAULT_MODEL_ASSET_PATH = "models/mexican_food_classifier.tflite"
        const val DEFAULT_CONFIDENCE_THRESHOLD = 0.55f
        const val DEFAULT_UNCERTAIN_THRESHOLD = 0.30f

        @JvmStatic
        fun loadFromAssets(
            context: Context,
            assetPath: String = DEFAULT_LABELS_ASSET_PATH
        ): MexicanFoodLabelsManifest? {
            return try {
                context.applicationContext.assets.open(assetPath).use { stream ->
                    BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).use { reader ->
                        val raw = reader.readText()
                        parseJson(raw)
                    }
                }
            } catch (_: IOException) {
                null
            } catch (_: JSONException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
        }

        @JvmStatic
        @Throws(JSONException::class, IllegalArgumentException::class)
        fun parseJson(rawJson: String): MexicanFoodLabelsManifest {
            val root = JSONObject(rawJson)
            val modelVersion = root.optString("modelVersion", "1.0.0").trim().ifEmpty { "1.0.0" }
            val inputSize = root.optInt("inputSize", 224)
            require(inputSize in 32..1024) { "Invalid inputSize: $inputSize" }

            val inputType = InputType.fromRaw(root.optString("inputType", "UINT8"))
            val mean = root.optDouble("mean", 127.5).toFloat()
            val std = root.optDouble("std", 127.5).toFloat()
            require(std > 0f) { "std must be > 0" }

            val confidenceThreshold = root.optDouble(
                "confidenceThreshold",
                DEFAULT_CONFIDENCE_THRESHOLD.toDouble()
            ).toFloat().coerceIn(0.05f, 0.99f)
            val uncertainThreshold = root.optDouble(
                "uncertainThreshold",
                DEFAULT_UNCERTAIN_THRESHOLD.toDouble()
            ).toFloat().coerceIn(0.01f, confidenceThreshold)

            val classesArr = root.getJSONArray("classes")
            require(classesArr.length() > 0) { "classes array must not be empty" }

            val parsedClasses = ArrayList<MexicanFoodClass>(classesArr.length())
            val seenIndices = HashSet<Int>()
            for (i in 0 until classesArr.length()) {
                val obj = classesArr.getJSONObject(i)
                val idx = obj.getInt("index")
                require(idx >= 0 && seenIndices.add(idx)) { "Duplicate or negative class index: $idx" }
                val foodId = obj.getString("foodId").trim()
                require(foodId.isNotEmpty()) { "Empty foodId at index $idx" }
                val labelEs = obj.optString("labelEs", foodId).trim().ifEmpty { foodId }
                val labelEn = obj.optString("labelEn", labelEs).trim().ifEmpty { labelEs }
                parsedClasses.add(MexicanFoodClass(idx, foodId, labelEs, labelEn))
            }

            return MexicanFoodLabelsManifest(
                modelVersion = modelVersion,
                inputSize = inputSize,
                inputType = inputType,
                mean = mean,
                std = std,
                confidenceThreshold = confidenceThreshold,
                uncertainThreshold = uncertainThreshold,
                classes = Collections.unmodifiableList(parsedClasses.sortedBy { it.index })
            )
        }
    }
}
