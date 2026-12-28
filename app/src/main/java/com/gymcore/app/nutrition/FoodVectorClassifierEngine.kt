package com.gymcore.app.nutrition

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.util.Log
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Primary 100% offline food photo recognition engine combining:
 * 1. **Google AIY Vision Classifier Food V1** (`aiy_vision_classifier_food_V1.tflite`, 2,024 dish classes)
 *    executed via LiteRT (`CompiledModel`) with multi-crop averaging (full frame + center 78% crop).
 * 2. **Deterministic visual feature vectorization** (3×3 spatial HSV histogram + luminance edge/texture
 *    density + global red/green/cream/golden/brown sauce ratios) compared via **cosine similarity**
 *    against reference profiles to disambiguate Mexican dish variants (e.g. *Enchiladas rojas* vs
 *    *Enchiladas verdes* vs *Enmoladas* vs *Chilaquiles*) and reject mismatches like sushi.
 * 3. **Strict grounding in Room's `nutrition_foods` catalog**: never invents macros and enforces a strict
 *    non-food / low-confidence gate (`isUncertain = true`) when confidence is insufficient.
 */
class FoodVectorClassifierEngine(
    context: Context,
    private val modelAssetPath: String = DEFAULT_MODEL_ASSET_PATH,
    private val labelMapAssetPath: String = DEFAULT_LABELMAP_ASSET_PATH
) : FoodVisionEngine {

    private val appContext: Context = context.applicationContext
    private val modelExecutor = Executors.newSingleThreadExecutor()
    private val closed = AtomicBoolean(false)

    @Volatile
    private var compiledModel: CompiledModel? = null

    @Volatile
    private var cachedLabels: List<String>? = null

    @Volatile
    private var activeFuture: Future<*>? = null

    @Volatile
    private var activeAcceleratorLabel: String = "CPU"

    override val engineType: FoodVisionEngine.EngineType
        get() = FoodVisionEngine.EngineType.VECTOR_FOOD_CLASSIFIER

    val acceleratorUsed: String
        get() = activeAcceleratorLabel

    override fun checkAvailability(): FoodVisionEngine.Availability {
        if (closed.get()) return FoodVisionEngine.Availability.UNAVAILABLE
        val labels = getOrLoadLabels() ?: return FoodVisionEngine.Availability.UNAVAILABLE
        if (labels.size < 100) return FoodVisionEngine.Availability.UNAVAILABLE
        return if (assetExistsAndNonEmpty(modelAssetPath)) {
            FoodVisionEngine.Availability.AVAILABLE
        } else {
            FoodVisionEngine.Availability.UNAVAILABLE
        }
    }

    @Throws(FoodVisionEngine.EngineFailureException::class)
    override fun analyze(
        bitmap: Bitmap?,
        colorProfile: OfflineFoodMatcher.ImageColorProfile?,
        catalog: List<FoodCatalogItem>,
        english: Boolean,
        isRetry: Boolean
    ): FoodVisionEngine.EngineOutput {
        if (closed.get()) {
            throw FoodVisionEngine.EngineFailureException(
                FoodVisionEngine.FailureReason.UNAVAILABLE,
                "FoodVectorClassifierEngine is closed."
            )
        }
        if (bitmap == null || bitmap.isRecycled) {
            throw FoodVisionEngine.EngineFailureException(
                FoodVisionEngine.FailureReason.ENGINE_ERROR,
                "Input bitmap is null or recycled."
            )
        }
        val labels = getOrLoadLabels()
            ?: throw FoodVisionEngine.EngineFailureException(
                FoodVisionEngine.FailureReason.UNAVAILABLE,
                "Missing AIY Food V1 label map."
            )
        if (!assetExistsAndNonEmpty(modelAssetPath)) {
            throw FoodVisionEngine.EngineFailureException(
                FoodVisionEngine.FailureReason.UNAVAILABLE,
                "Missing AIY Food V1 TFLite model."
            )
        }

        val visualVector = extractVisualVector(bitmap)

        val future = modelExecutor.submit<FloatArray> {
            runMultiCropInferenceOnModelThread(bitmap)
        }
        activeFuture = future
        val probabilities = try {
            future.get(INFERENCE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        } catch (e: TimeoutException) {
            future.cancel(true)
            throw FoodVisionEngine.EngineFailureException(
                FoodVisionEngine.FailureReason.TIMEOUT,
                "FoodVectorClassifierEngine timed out after ${INFERENCE_TIMEOUT_SECONDS}s.",
                e
            )
        } catch (e: java.util.concurrent.CancellationException) {
            throw FoodVisionEngine.EngineFailureException(
                FoodVisionEngine.FailureReason.CANCELLED,
                "FoodVectorClassifierEngine cancelled.",
                e
            )
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw FoodVisionEngine.EngineFailureException(
                FoodVisionEngine.FailureReason.CANCELLED,
                "FoodVectorClassifierEngine interrupted.",
                e
            )
        } catch (e: java.util.concurrent.ExecutionException) {
            val cause = e.cause
            if (cause is FoodVisionEngine.EngineFailureException) throw cause
            throw FoodVisionEngine.EngineFailureException(
                FoodVisionEngine.FailureReason.ENGINE_ERROR,
                cause?.message ?: "FoodVectorClassifierEngine execution error.",
                cause ?: e
            )
        } finally {
            activeFuture = null
        }

        val backgroundProb = probabilities.getOrElse(0) { 0f }.toDouble()
        val topAiyPredictions = extractTopAiyPredictions(probabilities, labels, TOP_AIY_PREDICTIONS)
        val result = buildAnalysisResult(
            topPredictions = topAiyPredictions,
            backgroundProb = backgroundProb,
            visualVector = visualVector,
            catalog = catalog,
            english = english
        )
        return FoodVisionEngine.EngineOutput.ofDirectResult(result)
    }

    override fun cancelActiveRequest() {
        activeFuture?.cancel(true)
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        cancelActiveRequest()
        try {
            modelExecutor.submit {
                try {
                    compiledModel?.close()
                } catch (e: Exception) {
                    Log.w(TAG, "Error closing AIY Food V1 CompiledModel: ${e.message}")
                } finally {
                    compiledModel = null
                }
            }.get(2, TimeUnit.SECONDS)
        } catch (_: Exception) {
        } finally {
            modelExecutor.shutdownNow()
        }
    }

    private fun runMultiCropInferenceOnModelThread(sourceBitmap: Bitmap): FloatArray {
        val model = getOrCreateCompiledModelOnModelThread()
        val fullProbs = runSingleCropInference(model, sourceBitmap)

        // Center 78% crop removes table edges/cutlery and stabilizes dish classification
        val cropW = max(1, (sourceBitmap.width * 0.78f).roundToInt())
        val cropH = max(1, (sourceBitmap.height * 0.78f).roundToInt())
        val cropX = max(0, (sourceBitmap.width - cropW) / 2)
        val cropY = max(0, (sourceBitmap.height - cropH) / 2)
        val centerBitmap = try {
            Bitmap.createBitmap(sourceBitmap, cropX, cropY, cropW, cropH)
        } catch (_: Exception) {
            null
        }

        if (centerBitmap == null || centerBitmap === sourceBitmap) {
            return fullProbs
        }
        return try {
            val centerProbs = runSingleCropInference(model, centerBitmap)
            val len = min(fullProbs.size, centerProbs.size)
            FloatArray(len) { i ->
                fullProbs[i] * 0.45f + centerProbs[i] * 0.55f
            }
        } finally {
            centerBitmap.recycle()
        }
    }

    private fun runSingleCropInference(model: CompiledModel, cropBitmap: Bitmap): FloatArray {
        val inputBuffers = model.createInputBuffers()
        val outputBuffers = model.createOutputBuffers()
        var scaled: Bitmap? = null
        try {
            require(inputBuffers.isNotEmpty() && outputBuffers.isNotEmpty()) {
                "AIY Food V1 model has empty input/output buffers."
            }
            scaled = if (cropBitmap.width == INPUT_SIZE && cropBitmap.height == INPUT_SIZE) {
                cropBitmap
            } else {
                Bitmap.createScaledBitmap(cropBitmap, INPUT_SIZE, INPUT_SIZE, true)
            }
            val pixels = IntArray(INPUT_SIZE * INPUT_SIZE)
            scaled.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)

            val rgb = ByteArray(INPUT_SIZE * INPUT_SIZE * 3)
            var outIdx = 0
            for (px in pixels) {
                rgb[outIdx++] = ((px shr 16) and 0xFF).toByte()
                rgb[outIdx++] = ((px shr 8) and 0xFF).toByte()
                rgb[outIdx++] = (px and 0xFF).toByte()
            }
            inputBuffers[0].writeInt8(rgb)
            model.run(inputBuffers, outputBuffers)

            val outputBuf = outputBuffers[0]
            return try {
                val rawBytes = outputBuf.readInt8()
                if (rawBytes.isNotEmpty()) {
                    FloatArray(rawBytes.size) { i -> (rawBytes[i].toInt() and 0xFF) / 255.0f }
                } else {
                    outputBuf.readFloat()
                }
            } catch (_: Exception) {
                outputBuf.readFloat()
            }
        } finally {
            for (buf in inputBuffers) {
                try {
                    buf.close()
                } catch (_: Exception) {
                }
            }
            for (buf in outputBuffers) {
                try {
                    buf.close()
                } catch (_: Exception) {
                }
            }
            if (scaled != null && scaled !== cropBitmap) {
                scaled.recycle()
            }
        }
    }

    private fun getOrCreateCompiledModelOnModelThread(): CompiledModel {
        compiledModel?.let { return it }
        val gpuModel = try {
            CompiledModel.create(
                appContext.assets,
                modelAssetPath,
                CompiledModel.Options(Accelerator.GPU)
            ).also {
                activeAcceleratorLabel = "GPU"
            }
        } catch (e: Exception) {
            Log.w(TAG, "AIY Food V1 GPU accelerator unavailable (${e.message}); using CPU.")
            null
        } catch (e: LinkageError) {
            Log.w(TAG, "AIY Food V1 GPU linkage unavailable (${e.message}); using CPU.")
            null
        }
        val created = gpuModel ?: CompiledModel.create(
            appContext.assets,
            modelAssetPath,
            CompiledModel.Options(Accelerator.CPU)
        ).also {
            activeAcceleratorLabel = "CPU"
        }
        compiledModel = created
        return created
    }

    private fun getOrLoadLabels(): List<String>? {
        cachedLabels?.let { return it }
        return try {
            appContext.assets.open(labelMapAssetPath).use { stream ->
                val loaded = parseLabelMapCsv(BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)))
                if (loaded.isNotEmpty()) {
                    cachedLabels = loaded
                    loaded
                } else {
                    null
                }
            }
        } catch (e: IOException) {
            Log.w(TAG, "Unable to open $labelMapAssetPath: ${e.message}")
            null
        }
    }

    private fun assetExistsAndNonEmpty(assetPath: String): Boolean {
        return try {
            appContext.assets.open(assetPath).use { stream ->
                stream.read() != -1
            }
        } catch (_: IOException) {
            false
        }
    }

    data class AiyPrediction(
        val classIndex: Int,
        val label: String,
        val probability: Double
    )

    /**
     * Compact 60-dimensional deterministic visual descriptor:
     * - 54 dims: 3×3 spatial grid × 6 semantic HSV color buckets (red, green, cream/white, golden, brown, dark)
     * - 1 dim: normalized luminance edge/texture density
     * - 5 dims: global sauce/component ratios (redSauce, greenSauce, creamWhite, goldenTortilla, brownMeat)
     */
    data class VisualFeatureVector(
        val features: FloatArray,
        val redSauceRatio: Float,
        val greenSauceRatio: Float,
        val creamWhiteRatio: Float,
        val goldenTortillaRatio: Float,
        val brownMeatRatio: Float,
        val edgeDensity: Float
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is VisualFeatureVector) return false
            return features.contentEquals(other.features)
        }

        override fun hashCode(): Int = features.contentHashCode()
    }

    data class CatalogCandidateScore(
        val item: FoodCatalogItem,
        val combinedScore: Double,
        val classifierProb: Double,
        val visualCosine: Double,
        val matchedAiyLabel: String
    )

    companion object {
        private const val TAG = "FoodVectorEngine"
        const val DEFAULT_MODEL_ASSET_PATH = "models/aiy_vision_classifier_food_V1.tflite"
        const val DEFAULT_LABELMAP_ASSET_PATH = "models/aiy_food_V1_labelmap.csv"
        const val INPUT_SIZE = 192
        private const val TOP_AIY_PREDICTIONS = 8
        private const val MAX_RETURNED_CANDIDATES = 5
        private const val INFERENCE_TIMEOUT_SECONDS = 10L

        const val BACKGROUND_REJECT_THRESHOLD = 0.42
        const val MIN_CERTAIN_CONFIDENCE = 0.22
        const val MIN_SUGGESTION_CONFIDENCE = 0.10

        @JvmStatic
        fun parseLabelMapCsv(reader: BufferedReader): List<String> {
            val map = HashMap<Int, String>(2048)
            var maxId = -1
            reader.forEachLine { rawLine ->
                val line = rawLine.trim()
                if (line.isEmpty() || line.startsWith("id,", ignoreCase = true)) return@forEachLine
                val comma = line.indexOf(',')
                if (comma <= 0) return@forEachLine
                val id = line.substring(0, comma).trim().toIntOrNull() ?: return@forEachLine
                val name = line.substring(comma + 1).trim().removeSurrounding("\"")
                map[id] = name
                if (id > maxId) maxId = id
            }
            if (maxId < 0) return emptyList()
            return List(maxId + 1) { idx -> map[idx] ?: "" }
        }

        @JvmStatic
        fun extractTopAiyPredictions(
            probabilities: FloatArray,
            labels: List<String>,
            topK: Int
        ): List<AiyPrediction> {
            val count = min(probabilities.size, labels.size)
            if (count <= 1) return emptyList()
            val list = ArrayList<AiyPrediction>(min(topK, count))
            // Skip index 0 (__background__)
            for (i in 1 until count) {
                val p = probabilities[i].toDouble()
                if (p < 0.015) continue
                val label = labels[i]
                if (label.isBlank() || label == "__background__") continue
                list.add(AiyPrediction(i, label, p))
            }
            list.sortByDescending { it.probability }
            return if (list.size > topK) list.subList(0, topK) else list
        }

        @JvmStatic
        fun extractVisualVector(bitmap: Bitmap): VisualFeatureVector {
            val sampleSize = 72
            val scaled = if (bitmap.width == sampleSize && bitmap.height == sampleSize) {
                bitmap
            } else {
                Bitmap.createScaledBitmap(bitmap, sampleSize, sampleSize, true)
            }
            val pixels = IntArray(sampleSize * sampleSize)
            scaled.getPixels(pixels, 0, sampleSize, 0, 0, sampleSize, sampleSize)
            if (scaled !== bitmap) scaled.recycle()
            return extractVisualVectorFromArgb(pixels, sampleSize, sampleSize)
        }

        /**
         * Pure JVM-testable visual feature extractor from an ARGB pixel array.
         */
        @JvmStatic
        fun extractVisualVectorFromArgb(pixels: IntArray, width: Int, height: Int): VisualFeatureVector {
            if (pixels.isEmpty() || width <= 0 || height <= 0) {
                return VisualFeatureVector(FloatArray(60), 0f, 0f, 0f, 0f, 0f, 0f)
            }
            val grid = FloatArray(9 * 6)
            val gridTotals = IntArray(9)
            var redCount = 0
            var greenCount = 0
            var creamCount = 0
            var goldenCount = 0
            var brownCount = 0
            var totalPixels = 0
            var edgeSum = 0.0
            var edgePairs = 0

            val lum = FloatArray(width * height)
            for (y in 0 until height) {
                val gy = min(2, (y * 3) / height)
                for (x in 0 until width) {
                    val idx = y * width + x
                    val px = pixels[idx]
                    val r = (px shr 16) and 0xFF
                    val g = (px shr 8) and 0xFF
                    val b = px and 0xFF
                    lum[idx] = (0.299f * r + 0.587f * g + 0.114f * b) / 255f

                    val gx = min(2, (x * 3) / width)
                    val cell = gy * 3 + gx
                    val bucket = classifyRgbBucket(r, g, b)
                    grid[cell * 6 + bucket] += 1f
                    gridTotals[cell]++
                    totalPixels++

                    when (bucket) {
                        BUCKET_RED -> redCount++
                        BUCKET_GREEN -> greenCount++
                        BUCKET_CREAM_WHITE -> creamCount++
                        BUCKET_GOLDEN -> goldenCount++
                        BUCKET_BROWN -> brownCount++
                    }

                    if (x > 0) {
                        edgeSum += abs(lum[idx] - lum[idx - 1])
                        edgePairs++
                    }
                    if (y > 0) {
                        edgeSum += abs(lum[idx] - lum[idx - width])
                        edgePairs++
                    }
                }
            }

            val features = FloatArray(60)
            for (cell in 0 until 9) {
                val denom = max(1, gridTotals[cell]).toFloat()
                for (b in 0 until 6) {
                    features[cell * 6 + b] = grid[cell * 6 + b] / denom
                }
            }

            val totalF = max(1, totalPixels).toFloat()
            val redRatio = redCount / totalF
            val greenRatio = greenCount / totalF
            val creamRatio = creamCount / totalF
            val goldenRatio = goldenCount / totalF
            val brownRatio = brownCount / totalF
            val edgeDensity = if (edgePairs > 0) (edgeSum / edgePairs).toFloat().coerceIn(0f, 1f) else 0f

            features[54] = edgeDensity
            features[55] = redRatio
            features[56] = greenRatio
            features[57] = creamRatio
            features[58] = goldenRatio
            features[59] = brownRatio

            return VisualFeatureVector(
                features = features,
                redSauceRatio = redRatio,
                greenSauceRatio = greenRatio,
                creamWhiteRatio = creamRatio,
                goldenTortillaRatio = goldenRatio,
                brownMeatRatio = brownRatio,
                edgeDensity = edgeDensity
            )
        }

        private const val BUCKET_RED = 0
        private const val BUCKET_GREEN = 1
        private const val BUCKET_CREAM_WHITE = 2
        private const val BUCKET_GOLDEN = 3
        private const val BUCKET_BROWN = 4
        private const val BUCKET_DARK = 5

        private fun classifyRgbBucket(r: Int, g: Int, b: Int): Int {
            val rf = r / 255f
            val gf = g / 255f
            val bf = b / 255f
            val maxC = max(rf, max(gf, bf))
            val minC = min(rf, min(gf, bf))
            val delta = maxC - minC
            val v = maxC
            val s = if (maxC > 0f) delta / maxC else 0f
            val h = when {
                delta < 0.0001f -> 0f
                maxC == rf -> 60f * (((gf - bf) / delta) % 6f)
                maxC == gf -> 60f * (((bf - rf) / delta) + 2f)
                else -> 60f * (((rf - gf) / delta) + 4f)
            }.let { if (it < 0f) it + 360f else it }

            return when {
                v < 0.22f -> BUCKET_DARK
                s < 0.20f && v >= 0.62f -> BUCKET_CREAM_WHITE
                (h <= 22f || h >= 338f) && s >= 0.30f && v >= 0.25f -> BUCKET_RED
                h in 58f..165f && s >= 0.22f && v >= 0.20f -> BUCKET_GREEN
                h in 23f..57f && s >= 0.28f && v >= 0.45f -> BUCKET_GOLDEN
                h in 12f..48f && s >= 0.22f && v in 0.22f..0.48f -> BUCKET_BROWN
                s < 0.24f && v >= 0.40f -> BUCKET_CREAM_WHITE
                else -> BUCKET_BROWN
            }
        }

        @JvmStatic
        fun cosineSimilarity(a: FloatArray, b: FloatArray): Double {
            val n = min(a.size, b.size)
            if (n == 0) return 0.0
            var dot = 0.0
            var normA = 0.0
            var normB = 0.0
            for (i in 0 until n) {
                val va = a[i].toDouble()
                val vb = b[i].toDouble()
                dot += va * vb
                normA += va * va
                normB += vb * vb
            }
            val denom = sqrt(normA) * sqrt(normB)
            return if (denom > 1e-9) (dot / denom).coerceIn(0.0, 1.0) else 0.0
        }

        /**
         * Reference 6-dim macro-color signature `[red, green, cream, golden, brown, texture]`
         * for each [FoodColorProfile], used to compute cosine similarity with the image's visual vector.
         */
        @JvmStatic
        fun profileReferenceSignature(profile: FoodColorProfile): FloatArray = when (profile) {
            FoodColorProfile.RED_SAUCE -> floatArrayOf(0.55f, 0.08f, 0.16f, 0.14f, 0.07f, 0.14f)
            FoodColorProfile.GREEN_SAUCE -> floatArrayOf(0.06f, 0.56f, 0.18f, 0.13f, 0.07f, 0.14f)
            FoodColorProfile.FRESH_GREEN -> floatArrayOf(0.08f, 0.62f, 0.12f, 0.12f, 0.06f, 0.18f)
            FoodColorProfile.WHITE_DAIRY -> floatArrayOf(0.05f, 0.06f, 0.68f, 0.13f, 0.08f, 0.09f)
            FoodColorProfile.GOLDEN_BAKED -> floatArrayOf(0.10f, 0.08f, 0.15f, 0.54f, 0.13f, 0.15f)
            FoodColorProfile.BROWN_BEAN_MEAT -> floatArrayOf(0.10f, 0.07f, 0.10f, 0.18f, 0.55f, 0.15f)
            FoodColorProfile.NEUTRAL -> floatArrayOf(0.14f, 0.14f, 0.28f, 0.24f, 0.20f, 0.12f)
        }

        @JvmStatic
        fun visualSimilarityToItem(visual: VisualFeatureVector, item: FoodCatalogItem): Double {
            val imageSig = floatArrayOf(
                visual.redSauceRatio,
                visual.greenSauceRatio,
                visual.creamWhiteRatio,
                visual.goldenTortillaRatio,
                visual.brownMeatRatio,
                visual.edgeDensity
            )
            val baseCosine = cosineSimilarity(imageSig, profileReferenceSignature(item.colorProfile))

            // Fine-grained Mexican sauce & sushi disambiguation
            val id = item.id.lowercase(Locale.US)
            var bonus = 0.0
            if (id.contains("sushi")) {
                // Real red-sauce Mexican dishes with cream/tortilla should never score high as sushi
                if (visual.redSauceRatio >= 0.24f && visual.goldenTortillaRatio >= 0.10f && visual.creamWhiteRatio < 0.38f) {
                    bonus -= 0.35
                }
            }
            if (id.contains("enchiladas_rojas") || id.contains("chilaquiles_rojos") || id.contains("pozole_rojo") || id.contains("tamal_rojo")) {
                if (visual.redSauceRatio >= 0.22f) bonus += 0.18
                if (visual.greenSauceRatio > visual.redSauceRatio * 1.35f) bonus -= 0.25
            }
            if (id.contains("enchiladas_verdes") || id.contains("chilaquiles_verdes") || id.contains("tamal_pollo") || id.contains("aguachile")) {
                if (visual.greenSauceRatio >= 0.20f) bonus += 0.18
                if (visual.redSauceRatio > visual.greenSauceRatio * 1.35f) bonus -= 0.25
            }
            if (id.contains("mole") || id.contains("molletes")) {
                if (visual.brownMeatRatio >= 0.24f) bonus += 0.15
            }
            return (baseCosine + bonus).coerceIn(0.0, 1.0)
        }

        @JvmStatic
        fun buildAnalysisResult(
            topPredictions: List<AiyPrediction>,
            backgroundProb: Double,
            visualVector: VisualFeatureVector,
            catalog: List<FoodCatalogItem>,
            english: Boolean
        ): FoodAnalysisResult {
            val topFoodProb = topPredictions.firstOrNull()?.probability ?: 0.0
            val candidates = mapPredictionsToCatalog(topPredictions, visualVector, catalog)

            val isNonFood = backgroundProb >= BACKGROUND_REJECT_THRESHOLD && topFoodProb < MIN_CERTAIN_CONFIDENCE
            if (isNonFood || topFoodProb < MIN_SUGGESTION_CONFIDENCE || candidates.isEmpty()) {
                return buildUncertainResult(
                    suggestions = emptyList(),
                    visualLabels = topPredictions.take(3).map {
                        "${it.label} (${(it.probability * 100.0).roundToInt()}%)"
                    },
                    english = english
                )
            }

            val topCandidate = candidates[0]
            val calibratedConfidence = (topCandidate.classifierProb * 0.78 + topCandidate.visualCosine * 0.22)
                .coerceIn(0.05, 0.99)
            val visualLabels = candidates.take(MAX_RETURNED_CANDIDATES).map { c ->
                val pct = (c.combinedScore * 100.0).roundToInt().coerceIn(5, 99)
                "${c.item.getLocalizedName(english)} ($pct%)"
            }

            if (topFoodProb < MIN_CERTAIN_CONFIDENCE) {
                // Low confidence: show top candidates for user choice, but 0 kcal until confirmed
                return buildUncertainResult(
                    suggestions = candidates.take(MAX_RETURNED_CANDIDATES).map { it.item },
                    visualLabels = visualLabels,
                    english = english
                )
            }

            val topItem = topCandidate.item
            val resolvedTopMatches = candidates.take(MAX_RETURNED_CANDIDATES).map { it.item }
            val resolvedItem = FoodAnalysisResult.ResolvedFoodItem(
                detectedName = topItem.getLocalizedName(english),
                catalogItem = topItem,
                estimatedGrams = topItem.servingGrams,
                confidence = calibratedConfidence,
                matchScore = topCandidate.combinedScore,
                alternatives = resolvedTopMatches.drop(1)
            )

            return FoodAnalysisResult(
                isFood = true,
                foodName = topItem.getLocalizedName(english),
                portionDescription = topItem.getLocalizedServing(english),
                calories = topItem.calories,
                proteinGrams = topItem.proteinGrams,
                carbsGrams = topItem.carbsGrams,
                fatGrams = topItem.fatGrams,
                detectedItems = listOf(
                    FoodAnalysisResult.DetectedItem(
                        topItem.getLocalizedName(english),
                        topItem.getLocalizedServing(english),
                        topItem.calories,
                        topItem.proteinGrams,
                        topItem.carbsGrams,
                        topItem.fatGrams
                    )
                ),
                category = topItem.category,
                baseServingGrams = topItem.servingGrams,
                cloudEnriched = false,
                topMatches = resolvedTopMatches,
                visualLabels = visualLabels,
                isUncertain = false,
                engineType = FoodVisionEngine.EngineType.VECTOR_FOOD_CLASSIFIER,
                nanoAvailability = FoodVisionEngine.Availability.AVAILABLE,
                fallbackReason = null,
                resolvedItems = listOf(resolvedItem)
            )
        }

        private fun buildUncertainResult(
            suggestions: List<FoodCatalogItem>,
            visualLabels: List<String>,
            english: Boolean
        ): FoodAnalysisResult {
            val label = if (english) "Not sure — search the catalog" else "No estoy seguro — búscalo en el catálogo"
            return FoodAnalysisResult(
                isFood = suggestions.isNotEmpty(),
                foodName = label,
                portionDescription = "",
                calories = 0,
                proteinGrams = 0.0,
                carbsGrams = 0.0,
                fatGrams = 0.0,
                detectedItems = emptyList(),
                category = suggestions.firstOrNull()?.category,
                baseServingGrams = suggestions.firstOrNull()?.servingGrams ?: 0,
                cloudEnriched = false,
                topMatches = suggestions,
                visualLabels = visualLabels,
                isUncertain = true,
                engineType = FoodVisionEngine.EngineType.VECTOR_FOOD_CLASSIFIER,
                nanoAvailability = FoodVisionEngine.Availability.AVAILABLE,
                fallbackReason = "LOW_CONFIDENCE",
                resolvedItems = emptyList()
            )
        }

        @JvmStatic
        fun mapPredictionsToCatalog(
            predictions: List<AiyPrediction>,
            visualVector: VisualFeatureVector,
            catalog: List<FoodCatalogItem>
        ): List<CatalogCandidateScore> {
            if (predictions.isEmpty() || catalog.isEmpty()) return emptyList()
            val byId = HashMap<String, FoodCatalogItem>(catalog.size * 2)
            for (item in catalog) {
                byId[item.id] = item
            }

            val bestPerItem = LinkedHashMap<String, CatalogCandidateScore>()

            for (pred in predictions) {
                val normLabel = normalizeText(pred.label)
                if (normLabel.isBlank()) continue

                // 1. Explicit dish dictionary (handles Mexican variants & multi-color dishes cleanly)
                val explicitIds = findExplicitFoodIds(normLabel)
                if (explicitIds.isNotEmpty()) {
                    for (foodId in explicitIds) {
                        val item = byId[foodId] ?: continue
                        val visSim = visualSimilarityToItem(visualVector, item)
                        val combined = (pred.probability * 0.72 + visSim * 0.28).coerceIn(0.0, 1.0)
                        val prev = bestPerItem[item.id]
                        if (prev == null || combined > prev.combinedScore) {
                            bestPerItem[item.id] = CatalogCandidateScore(
                                item = item,
                                combinedScore = combined,
                                classifierProb = pred.probability,
                                visualCosine = visSim,
                                matchedAiyLabel = pred.label
                            )
                        }
                    }
                    continue
                }

                // 2. Lexical fallback across the 390 Room catalog items + visual cosine tie-breaker
                val tokens = normLabel.split(' ').filter { it.length >= 3 && it !in STOP_WORDS }
                if (tokens.isEmpty()) continue
                var bestItem: FoodCatalogItem? = null
                var bestLexScore = 0.0
                var bestVisSim = 0.0

                for (item in catalog) {
                    val hayEn = normalizeText(item.nameEn)
                    val hayEs = normalizeText(item.nameEs)
                    val hayTokens = item.labels.joinToString(" ") { normalizeText(it) }
                    val combinedHay = "$hayEn $hayEs $hayTokens"

                    var lex = 0.0
                    if (hayEn == normLabel || hayEs == normLabel) {
                        lex = 1.0
                    } else if (hayEn.contains(normLabel) || hayEs.contains(normLabel)) {
                        lex = 0.85
                    } else {
                        var hits = 0
                        for (t in tokens) {
                            if (combinedHay.contains(t)) hits++
                        }
                        if (hits > 0) {
                            lex = (hits.toDouble() / tokens.size.toDouble()) * 0.72
                        }
                    }
                    if (lex < 0.45) continue

                    val visSim = visualSimilarityToItem(visualVector, item)
                    val score = lex * 0.78 + visSim * 0.22
                    if (score > bestLexScore) {
                        bestLexScore = score
                        bestItem = item
                        bestVisSim = visSim
                    }
                }

                if (bestItem != null) {
                    val combined = (pred.probability * 0.70 * bestLexScore + bestVisSim * 0.30).coerceIn(0.0, 1.0)
                    val prev = bestPerItem[bestItem.id]
                    if (prev == null || combined > prev.combinedScore) {
                        bestPerItem[bestItem.id] = CatalogCandidateScore(
                            item = bestItem,
                            combinedScore = combined,
                            classifierProb = pred.probability,
                            visualCosine = bestVisSim,
                            matchedAiyLabel = pred.label
                        )
                    }
                }
            }

            return bestPerItem.values
                .sortedByDescending { it.combinedScore }
                .take(MAX_RETURNED_CANDIDATES)
        }

        private fun findExplicitFoodIds(normalizedAiyLabel: String): List<String> {
            EXPLICIT_EXACT_MAP[normalizedAiyLabel]?.let { return it }
            for ((keyword, ids) in EXPLICIT_CONTAINS_RULES) {
                if (normalizedAiyLabel.contains(keyword)) return ids
            }
            return emptyList()
        }

        private fun normalizeText(raw: String): String {
            val nfd = Normalizer.normalize(raw.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            return nfd.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
                .replace(Regex("[^a-z0-9\\s]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
        }

        private val STOP_WORDS = setOf(
            "with", "and", "the", "style", "dish", "food", "plate", "bowl", "sauce", "fresh", "homemade"
        )

        private val EXPLICIT_EXACT_MAP: Map<String, List<String>> = mapOf(
            "enchilada" to listOf("enchiladas_rojas_pollo", "enchiladas_verdes", "enchiladas_mole", "enchiladas_rojas_queso"),
            "enchiladas" to listOf("enchiladas_rojas_pollo", "enchiladas_verdes", "enchiladas_mole"),
            "chilaquiles" to listOf("chilaquiles_rojos_pollo", "chilaquiles_verdes_pollo", "chilaquiles_verdes_huevo"),
            "taco" to listOf("tacos_al_pastor", "tacos_carne_asada", "tacos_de_pollo", "tacos_carnitas", "tacos_de_birria"),
            "tacos" to listOf("tacos_al_pastor", "tacos_carne_asada", "tacos_de_pollo", "tacos_carnitas"),
            "quesadilla" to listOf("cheese_quesadilla", "chicken_quesadilla", "quesadilla_tinga_pollo"),
            "burrito" to listOf("carne_asada_burrito", "chicken_bean_burrito"),
            "breakfast burrito" to listOf("chicken_bean_burrito", "carne_asada_burrito"),
            "mission burrito" to listOf("carne_asada_burrito", "chicken_bean_burrito"),
            "tamale" to listOf("tamal_rojo_cerdo", "tamal_pollo", "tamal_rajas", "tamal_oaxaqueno"),
            "pozole" to listOf("pozole_rojo_pollo", "pozole_blanco_cerdo"),
            "aguachile" to listOf("shrimp_aguachile"),
            "ceviche" to listOf("fish_ceviche"),
            "guacamole" to listOf("guacamole_chips", "avocado"),
            "mollete" to listOf("molletes"),
            "sope" to listOf("chicken_sopes"),
            "tostada" to listOf("tostadas_tinga_pollo", "tostadas_de_atun", "baked_tostadas"),
            "taquito" to listOf("tacos_dorados", "flautas_de_res"),
            "flauta" to listOf("flautas_de_res", "tacos_dorados"),
            "gordita" to listOf("gordita_chicharron"),
            "huevos rancheros" to listOf("huevos_rancheros", "huevos_divorciados"),
            "huevos divorciados" to listOf("huevos_divorciados", "huevos_rancheros"),
            "mole poblano" to listOf("pollo_con_mole", "enchiladas_mole"),
            "tortilla soup" to listOf("tortilla_soup"),
            "sopa de tortilla" to listOf("tortilla_soup"),
            "hamburger" to listOf("cheeseburger", "double_bacon_burger"),
            "cheeseburger" to listOf("cheeseburger", "double_bacon_burger"),
            "sushi" to listOf("salmon_avocado_sushi", "california_sushi_roll"),
            "california roll" to listOf("california_sushi_roll", "salmon_avocado_sushi"),
            "ramen" to listOf("tonkotsu_ramen"),
            "caesar salad" to listOf("chicken_caesar_salad", "mixed_green_salad"),
            "greek salad" to listOf("greek_chicken_salad", "mediterranean_salad"),
            "club sandwich" to listOf("club_sandwich", "ham_cheese_sandwich"),
            "pancake" to listOf("classic_pancakes", "protein_oat_pancakes"),
            "waffle" to listOf("classic_waffle"),
            "oatmeal" to listOf("cooked_oatmeal", "overnight_oats"),
            "scrambled eggs" to listOf("scrambled_eggs", "huevos_a_la_mexicana"),
            "fried egg" to listOf("fried_eggs"),
            "omelette" to listOf("egg_white_spinach_omelette", "scrambled_eggs")
        )

        private val EXPLICIT_CONTAINS_RULES: List<Pair<String, List<String>>> = listOf(
            "enchilada" to listOf("enchiladas_rojas_pollo", "enchiladas_verdes", "enchiladas_mole"),
            "chilaquil" to listOf("chilaquiles_rojos_pollo", "chilaquiles_verdes_pollo"),
            "taco" to listOf("tacos_al_pastor", "tacos_carne_asada", "tacos_de_pollo", "fish_tacos"),
            "quesadilla" to listOf("cheese_quesadilla", "chicken_quesadilla"),
            "burrito" to listOf("carne_asada_burrito", "chicken_bean_burrito"),
            "tamal" to listOf("tamal_rojo_cerdo", "tamal_pollo", "tamal_rajas"),
            "pozole" to listOf("pozole_rojo_pollo", "pozole_blanco_cerdo"),
            "pizza" to listOf("pepperoni_pizza", "margherita_pizza", "hawaiian_pizza"),
            "burger" to listOf("cheeseburger", "double_bacon_burger"),
            "sushi" to listOf("salmon_avocado_sushi", "california_sushi_roll"),
            "sashimi" to listOf("salmon_avocado_sushi", "grilled_salmon"),
            "nigiri" to listOf("salmon_avocado_sushi", "california_sushi_roll"),
            "maki" to listOf("california_sushi_roll", "salmon_avocado_sushi"),
            "ramen" to listOf("tonkotsu_ramen"),
            "salad" to listOf("chicken_caesar_salad", "mixed_green_salad", "tuna_avocado_salad"),
            "steak" to listOf("beef_steak_grilled", "ribeye_steak", "steak_potato_veggies"),
            "salmon" to listOf("grilled_salmon", "salmon_rice_avocado"),
            "spaghetti" to listOf("pasta_cooked", "chicken_pasta_plate"),
            "fettuccine" to listOf("chicken_alfredo_pasta", "pasta_cooked"),
            "pasta" to listOf("chicken_pasta_plate", "pasta_cooked", "chicken_alfredo_pasta"),
            "pancake" to listOf("classic_pancakes", "protein_oat_pancakes"),
            "waffle" to listOf("classic_waffle"),
            "sandwich" to listOf("club_sandwich", "ham_cheese_sandwich"),
            "torta" to listOf("mexican_torta"),
            "shawarma" to listOf("chicken_shawarma"),
            "curry" to listOf("chicken_curry_rice"),
            "fried rice" to listOf("chicken_fried_rice"),
            "chicken wing" to listOf("chicken_wings"),
            "fried chicken" to listOf("fried_chicken_pieces"),
            "roast chicken" to listOf("rotisserie_chicken", "chicken_breast_grilled")
        )
    }
}
