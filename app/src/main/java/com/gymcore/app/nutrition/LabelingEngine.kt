package com.gymcore.app.nutrition

import android.graphics.Bitmap
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeler
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Reliable API 24+ offline food vision fallback engine powered by bundled ML Kit Image Labeling
 * combined with central HSV color profiling and strict food-confidence gating.
 */
class LabelingEngine : FoodVisionEngine {

    private val cancelled = AtomicBoolean(false)

    override val engineType: FoodVisionEngine.EngineType
        get() = FoodVisionEngine.EngineType.LABELING_HSV

    override fun checkAvailability(): FoodVisionEngine.Availability =
        FoodVisionEngine.Availability.AVAILABLE

    @Throws(FoodVisionEngine.EngineFailureException::class)
    override fun analyze(
        bitmap: Bitmap?,
        colorProfile: OfflineFoodMatcher.ImageColorProfile?,
        catalog: List<FoodCatalogItem>,
        english: Boolean,
        isRetry: Boolean
    ): FoodVisionEngine.EngineOutput {
        cancelled.set(false)
        if (bitmap == null || bitmap.isRecycled) {
            throw FoodVisionEngine.EngineFailureException(
                FoodVisionEngine.FailureReason.ENGINE_ERROR,
                "Bitmap is null or already recycled."
            )
        }
        if (cancelled.get()) {
            throw FoodVisionEngine.EngineFailureException(
                FoodVisionEngine.FailureReason.CANCELLED,
                "Labeling cancelled."
            )
        }

        val effectiveProfile = colorProfile ?: OfflineFoodMatcher.ImageColorProfile.extractFromBitmap(bitmap)
        val visualLabels = runOnDeviceLabeling(bitmap)
        if (cancelled.get()) {
            throw FoodVisionEngine.EngineFailureException(
                FoodVisionEngine.FailureReason.CANCELLED,
                "Labeling cancelled."
            )
        }

        val result = OfflineFoodMatcher.analyzeVisualLabels(catalog, visualLabels, effectiveProfile, english)
        return FoodVisionEngine.EngineOutput.ofDirectResult(result)
    }

    private fun runOnDeviceLabeling(bitmap: Bitmap): List<OfflineFoodMatcher.VisualLabel> {
        val results = ArrayList<OfflineFoodMatcher.VisualLabel>()
        var labeler: ImageLabeler? = null
        try {
            val options = ImageLabelerOptions.Builder()
                .setConfidenceThreshold(MLKIT_MIN_CONFIDENCE)
                .build()
            labeler = ImageLabeling.getClient(options)
            val inputImage = InputImage.fromBitmap(bitmap, 0)
            val labels = Tasks.await(labeler.process(inputImage), MLKIT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            if (labels != null) {
                for (label in labels) {
                    val text = label?.text?.trim()
                    if (!text.isNullOrEmpty()) {
                        results.add(OfflineFoodMatcher.VisualLabel(text, label.confidence))
                    }
                }
            }
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            Log.w(TAG, "ML Kit image labeling interrupted", e)
        } catch (e: Exception) {
            Log.w(TAG, "ML Kit image labeling failed; returning empty labels so confidence gate triggers: ${e.message}", e)
        } catch (e: LinkageError) {
            Log.e(TAG, "ML Kit image labeling linkage error: ${e.message}", e)
        } finally {
            try {
                labeler?.close()
            } catch (e: Exception) {
                Log.w(TAG, "Failed closing ImageLabeler", e)
            } catch (e: LinkageError) {
                Log.w(TAG, "Linkage error closing ImageLabeler", e)
            }
        }
        return results
    }

    override fun cancelActiveRequest() {
        cancelled.set(true)
    }

    override fun close() {
        cancelled.set(true)
    }

    companion object {
        private const val TAG = "LabelingEngine"
        private const val MLKIT_MIN_CONFIDENCE = 0.45f
        private const val MLKIT_TIMEOUT_SECONDS = 8L
    }
}
