package com.gymcore.app.nutrition

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Primary 100% on-device food classifier powered by Google AI Edge LiteRT (`CompiledModel`),
 * focused on Mexican dishes and strictly grounded in Room's `nutrition_foods` catalog.
 *
 * Threading & lifecycle:
 * - Model creation, inference, and `close()` are strictly confined to a dedicated single-thread
 *   executor as required by LiteRT `CompiledModel`.
 * - If `assets/models/mexican_food_classifier.tflite` is absent, corrupt, or runtime init fails,
 *   [checkAvailability] returns [FoodVisionEngine.Availability.UNAVAILABLE] so [FoodVisionRouter]
 *   falls back transparently to [LabelingEngine] (ML Kit + HSV).
 */
class LiteRtMexicanFoodEngine(
    context: Context,
    private val modelAssetPath: String = MexicanFoodLabelsManifest.DEFAULT_MODEL_ASSET_PATH,
    private val labelsAssetPath: String = MexicanFoodLabelsManifest.DEFAULT_LABELS_ASSET_PATH
) : FoodVisionEngine {

    private val appContext: Context = context.applicationContext
    private val modelExecutor = Executors.newSingleThreadExecutor()
    private val closed = AtomicBoolean(false)

    @Volatile
    private var compiledModel: CompiledModel? = null

    @Volatile
    private var cachedManifest: MexicanFoodLabelsManifest? = null

    @Volatile
    private var activeFuture: Future<*>? = null

    @Volatile
    private var activeAcceleratorLabel: String = "CPU"

    override val engineType: FoodVisionEngine.EngineType
        get() = FoodVisionEngine.EngineType.LITERT_MEXICAN

    val acceleratorUsed: String
        get() = activeAcceleratorLabel

    override fun checkAvailability(): FoodVisionEngine.Availability {
        if (closed.get()) return FoodVisionEngine.Availability.UNAVAILABLE
        val manifest = getOrLoadManifest() ?: return FoodVisionEngine.Availability.UNAVAILABLE
        if (manifest.classes.isEmpty()) return FoodVisionEngine.Availability.UNAVAILABLE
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
                "LiteRtMexicanFoodEngine is closed."
            )
        }
        if (bitmap == null || bitmap.isRecycled) {
            throw FoodVisionEngine.EngineFailureException(
                FoodVisionEngine.FailureReason.ENGINE_ERROR,
                "Input bitmap is null or recycled."
            )
        }
        val manifest = getOrLoadManifest()
            ?: throw FoodVisionEngine.EngineFailureException(
                FoodVisionEngine.FailureReason.UNAVAILABLE,
                "Missing or invalid $labelsAssetPath."
            )
        if (!assetExistsAndNonEmpty(modelAssetPath)) {
            throw FoodVisionEngine.EngineFailureException(
                FoodVisionEngine.FailureReason.UNAVAILABLE,
                "Model asset $modelAssetPath not bundled."
            )
        }

        val future = modelExecutor.submit<FloatArray> {
            runInferenceOnModelThread(bitmap, manifest)
        }
        activeFuture = future
        val probabilities = try {
            future.get(INFERENCE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        } catch (e: TimeoutException) {
            future.cancel(true)
            throw FoodVisionEngine.EngineFailureException(
                FoodVisionEngine.FailureReason.TIMEOUT,
                "LiteRT inference timed out after ${INFERENCE_TIMEOUT_SECONDS}s.",
                e
            )
        } catch (e: java.util.concurrent.CancellationException) {
            throw FoodVisionEngine.EngineFailureException(
                FoodVisionEngine.FailureReason.CANCELLED,
                "LiteRT inference cancelled.",
                e
            )
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw FoodVisionEngine.EngineFailureException(
                FoodVisionEngine.FailureReason.CANCELLED,
                "LiteRT inference interrupted.",
                e
            )
        } catch (e: java.util.concurrent.ExecutionException) {
            val cause = e.cause
            if (cause is FoodVisionEngine.EngineFailureException) throw cause
            throw FoodVisionEngine.EngineFailureException(
                FoodVisionEngine.FailureReason.ENGINE_ERROR,
                cause?.message ?: "LiteRT execution error.",
                cause ?: e
            )
        } finally {
            activeFuture = null
        }

        val topK = extractTopK(probabilities, manifest, TOP_K)
        val result = buildClassificationResult(
            topK = topK,
            manifest = manifest,
            catalog = catalog,
            english = english,
            availability = FoodVisionEngine.Availability.AVAILABLE
        ) ?: throw FoodVisionEngine.EngineFailureException(
            FoodVisionEngine.FailureReason.ENGINE_ERROR,
            "LOW_CONFIDENCE"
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
                    Log.w(TAG, "Error closing LiteRT CompiledModel: ${e.message}")
                } finally {
                    compiledModel = null
                }
            }.get(2, TimeUnit.SECONDS)
        } catch (_: Exception) {
        } finally {
            modelExecutor.shutdownNow()
        }
    }

    private fun runInferenceOnModelThread(
        sourceBitmap: Bitmap,
        manifest: MexicanFoodLabelsManifest
    ): FloatArray {
        val model = getOrCreateCompiledModelOnModelThread()
        val inputBuffers = model.createInputBuffers()
        val outputBuffers = model.createOutputBuffers()
        var scaled: Bitmap? = null
        try {
            require(inputBuffers.isNotEmpty() && outputBuffers.isNotEmpty()) {
                "LiteRT model has empty input/output buffers."
            }
            val size = manifest.inputSize
            scaled = if (sourceBitmap.width == size && sourceBitmap.height == size) {
                sourceBitmap
            } else {
                Bitmap.createScaledBitmap(sourceBitmap, size, size, true)
            }
            val pixels = IntArray(size * size)
            scaled.getPixels(pixels, 0, size, 0, 0, size, size)

            when (manifest.inputType) {
                MexicanFoodLabelsManifest.InputType.UINT8 -> {
                    val rgb = ByteArray(size * size * 3)
                    var outIdx = 0
                    for (px in pixels) {
                        rgb[outIdx++] = ((px shr 16) and 0xFF).toByte()
                        rgb[outIdx++] = ((px shr 8) and 0xFF).toByte()
                        rgb[outIdx++] = (px and 0xFF).toByte()
                    }
                    inputBuffers[0].writeInt8(rgb)
                }

                MexicanFoodLabelsManifest.InputType.FLOAT32 -> {
                    val rgb = FloatArray(size * size * 3)
                    val mean = manifest.mean
                    val std = manifest.std
                    var outIdx = 0
                    for (px in pixels) {
                        rgb[outIdx++] = (((px shr 16) and 0xFF) - mean) / std
                        rgb[outIdx++] = (((px shr 8) and 0xFF) - mean) / std
                        rgb[outIdx++] = ((px and 0xFF) - mean) / std
                    }
                    inputBuffers[0].writeFloat(rgb)
                }
            }

            model.run(inputBuffers, outputBuffers)

            val outputBuf = outputBuffers[0]
            return when (manifest.inputType) {
                MexicanFoodLabelsManifest.InputType.UINT8 -> {
                    try {
                        val rawFloats = outputBuf.readFloat()
                        if (rawFloats.isNotEmpty()) softmax(rawFloats) else dequantizeUint8Scores(outputBuf.readInt8())
                    } catch (_: Exception) {
                        dequantizeUint8Scores(outputBuf.readInt8())
                    }
                }

                MexicanFoodLabelsManifest.InputType.FLOAT32 -> softmax(outputBuf.readFloat())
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
            if (scaled != null && scaled !== sourceBitmap && !scaled.isRecycled) {
                scaled.recycle()
            }
        }
    }

    private fun getOrCreateCompiledModelOnModelThread(): CompiledModel {
        compiledModel?.let { return it }
        // Try GPU first with automatic fallback to CPU (YNNPACK)
        val created = try {
            CompiledModel.create(
                appContext.assets,
                modelAssetPath,
                CompiledModel.Options(Accelerator.GPU, Accelerator.CPU)
            ).also {
                activeAcceleratorLabel = "GPU/CPU"
            }
        } catch (gpuError: Exception) {
            Log.w(TAG, "LiteRT GPU init failed (${gpuError.message}); falling back to CPU.")
            CompiledModel.create(
                appContext.assets,
                modelAssetPath,
                CompiledModel.Options(Accelerator.CPU)
            ).also {
                activeAcceleratorLabel = "CPU"
            }
        }
        compiledModel = created
        return created
    }

    private fun getOrLoadManifest(): MexicanFoodLabelsManifest? {
        cachedManifest?.let { return it }
        val loaded = MexicanFoodLabelsManifest.loadFromAssets(appContext, labelsAssetPath)
        cachedManifest = loaded
        return loaded
    }

    private fun assetExistsAndNonEmpty(path: String): Boolean {
        return try {
            appContext.assets.open(path).use { stream ->
                stream.available() > 0 || stream.read() != -1
            }
        } catch (_: IOException) {
            false
        }
    }

    data class ScoredClass(
        val foodClass: MexicanFoodClass,
        val confidence: Float
    )

    companion object {
        private const val TAG = "LiteRtMexicanFood"
        private const val INFERENCE_TIMEOUT_SECONDS = 8L
        const val TOP_K = 3

        @JvmStatic
        fun softmax(logits: FloatArray): FloatArray {
            if (logits.isEmpty()) return FloatArray(0)
            // If outputs are already valid non-negative probabilities summing ~1.0, preserve them
            var sumRaw = 0.0
            var allUnitRange = true
            for (v in logits) {
                if (!v.isFinite() || v < 0f || v > 1.0001f) {
                    allUnitRange = false
                    break
                }
                sumRaw += v.toDouble()
            }
            if (allUnitRange && sumRaw in 0.98..1.02) {
                return FloatArray(logits.size) { i -> (logits[i] / sumRaw).toFloat() }
            }

            var maxVal = Float.NEGATIVE_INFINITY
            for (v in logits) {
                if (v.isFinite() && v > maxVal) maxVal = v
            }
            if (!maxVal.isFinite()) return FloatArray(logits.size)

            val exps = DoubleArray(logits.size)
            var sum = 0.0
            for (i in logits.indices) {
                val safe = if (logits[i].isFinite()) logits[i] - maxVal else -50f
                val e = exp(safe.toDouble())
                exps[i] = e
                sum += e
            }
            if (sum <= 0.0) return FloatArray(logits.size)
            return FloatArray(logits.size) { i -> (exps[i] / sum).toFloat() }
        }

        @JvmStatic
        fun dequantizeUint8Scores(rawBytes: ByteArray): FloatArray {
            if (rawBytes.isEmpty()) return FloatArray(0)
            val scores = FloatArray(rawBytes.size) { i -> (rawBytes[i].toInt() and 0xFF) / 255f }
            var sum = 0.0
            for (v in scores) sum += v.toDouble()
            return if (sum > 0.0) {
                FloatArray(scores.size) { i -> (scores[i] / sum).toFloat() }
            } else {
                scores
            }
        }

        @JvmStatic
        fun extractTopK(
            probabilities: FloatArray,
            manifest: MexicanFoodLabelsManifest,
            k: Int = TOP_K
        ): List<ScoredClass> {
            if (probabilities.isEmpty() || k <= 0) return emptyList()
            val scored = ArrayList<ScoredClass>(probabilities.size)
            for (i in probabilities.indices) {
                val cls = manifest.classForIndex(i) ?: continue
                val p = probabilities[i]
                if (p.isFinite() && p >= 0f) {
                    scored.add(ScoredClass(cls, p))
                }
            }
            return scored.sortedByDescending { it.confidence }.take(k)
        }

        /**
         * Applies deterministic confidence thresholds and resolves Top-3 candidates strictly
         * against `catalog` (Room `nutrition_foods`). Returns `null` when confidence is below
         * `uncertainThreshold` so [FoodVisionRouter] falls back cleanly to [LabelingEngine].
         */
        @JvmStatic
        fun buildClassificationResult(
            topK: List<ScoredClass>,
            manifest: MexicanFoodLabelsManifest,
            catalog: List<FoodCatalogItem>,
            english: Boolean,
            availability: FoodVisionEngine.Availability
        ): FoodAnalysisResult? {
            if (topK.isEmpty() || catalog.isEmpty()) return null
            val top1 = topK[0]
            if (top1.confidence < manifest.uncertainThreshold) {
                return null
            }

            val catalogById = catalog.associateBy { it.id }
            val resolvedTopMatches = topK.mapNotNull { catalogById[it.foodClass.foodId] }
            if (resolvedTopMatches.isEmpty()) {
                return null
            }

            val visualLabels = topK.map { sc ->
                "${sc.foodClass.localizedLabel(english)} (${(sc.confidence * 100f).roundToInt()}%)"
            }

            // Uncertain band [0.30, 0.55): zero macros, expose Top-3 for manual confirmation
            if (top1.confidence < manifest.confidenceThreshold) {
                return FoodAnalysisResult(
                    isFood = true,
                    foodName = "",
                    portionDescription = "",
                    calories = 0,
                    proteinGrams = 0.0,
                    carbsGrams = 0.0,
                    fatGrams = 0.0,
                    detectedItems = emptyList(),
                    category = resolvedTopMatches[0].category,
                    baseServingGrams = resolvedTopMatches[0].servingGrams,
                    cloudEnriched = false,
                    topMatches = resolvedTopMatches,
                    visualLabels = visualLabels,
                    isUncertain = true,
                    engineType = FoodVisionEngine.EngineType.LITERT_MEXICAN,
                    nanoAvailability = availability,
                    fallbackReason = null,
                    resolvedItems = emptyList()
                )
            }

            // Confident band (>= 0.55): select top1 from Room catalog + expose Top-3 alternatives
            val primaryItem = resolvedTopMatches[0]
            val alternatives = resolvedTopMatches.drop(1)
            val resolvedPrimary = FoodAnalysisResult.ResolvedFoodItem(
                detectedName = primaryItem.getLocalizedName(english),
                catalogItem = primaryItem,
                estimatedGrams = primaryItem.servingGrams,
                confidence = top1.confidence.toDouble(),
                matchScore = (top1.confidence * 100.0),
                alternatives = alternatives
            )
            val detected = FoodAnalysisResult.DetectedItem(
                primaryItem.getLocalizedName(english),
                primaryItem.getLocalizedServing(english),
                primaryItem.calories,
                primaryItem.proteinGrams,
                primaryItem.carbsGrams,
                primaryItem.fatGrams
            )

            return FoodAnalysisResult(
                isFood = true,
                foodName = primaryItem.getLocalizedName(english),
                portionDescription = primaryItem.getLocalizedServing(english),
                calories = primaryItem.calories,
                proteinGrams = primaryItem.proteinGrams,
                carbsGrams = primaryItem.carbsGrams,
                fatGrams = primaryItem.fatGrams,
                detectedItems = listOf(detected),
                category = primaryItem.category,
                baseServingGrams = max(1, primaryItem.servingGrams),
                cloudEnriched = false,
                topMatches = resolvedTopMatches,
                visualLabels = visualLabels,
                isUncertain = false,
                engineType = FoodVisionEngine.EngineType.LITERT_MEXICAN,
                nanoAvailability = availability,
                fallbackReason = null,
                resolvedItems = listOf(resolvedPrimary)
            )
        }
    }
}
