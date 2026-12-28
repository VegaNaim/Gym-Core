package com.gymcore.app.nutrition

import android.graphics.Bitmap
import java.util.Collections

/**
 * Abstraction for local on-device food vision engines.
 */
interface FoodVisionEngine {

    enum class EngineType {
        VECTOR_FOOD_CLASSIFIER,
        LITERT_MEXICAN,
        GEMINI_NANO,
        LABELING_HSV
    }

    enum class Availability {
        AVAILABLE,
        DOWNLOADABLE,
        DOWNLOADING,
        UNAVAILABLE
    }

    enum class FailureReason {
        TIMEOUT,
        QUOTA_EXCEEDED,
        BUSY,
        BACKGROUND_BLOCKED,
        UNAVAILABLE,
        CANCELLED,
        ENGINE_ERROR
    }

    interface DownloadListener {
        fun onStarted(totalBytes: Long)
        fun onProgress(downloadedBytes: Long)
        fun onCompleted()
        fun onFailed(reason: String)
    }

    val engineType: EngineType

    fun checkAvailability(): Availability

    fun downloadModel(listener: DownloadListener) {
        listener.onFailed("Model download not supported by this engine.")
    }

    @Throws(EngineFailureException::class)
    fun analyze(
        bitmap: Bitmap?,
        colorProfile: OfflineFoodMatcher.ImageColorProfile?,
        catalog: List<FoodCatalogItem>,
        english: Boolean,
        isRetry: Boolean
    ): EngineOutput

    fun cancelActiveRequest()

    fun close()

    class EngineOutput private constructor(
        @JvmField val rawJson: String?,
        @JvmField val directResult: FoodAnalysisResult?
    ) {
        companion object {
            @JvmStatic
            fun ofRawJson(rawJson: String): EngineOutput = EngineOutput(rawJson, null)

            @JvmStatic
            fun ofDirectResult(result: FoodAnalysisResult): EngineOutput = EngineOutput(null, result)
        }
    }

    class VisionItem(
        @JvmField val name: String,
        searchTerms: List<String>,
        @JvmField val estimatedGrams: Int,
        @JvmField val confidence: Double
    ) {
        @JvmField
        val searchTerms: List<String> = Collections.unmodifiableList(ArrayList(searchTerms))
    }

    class ParsedVisionResponse(
        @JvmField val isFood: Boolean,
        items: List<VisionItem>
    ) {
        @JvmField
        val items: List<VisionItem> = Collections.unmodifiableList(ArrayList(items))
    }

    class EngineFailureException @JvmOverloads constructor(
        @JvmField val reason: FailureReason,
        message: String,
        cause: Throwable? = null
    ) : Exception(message, cause)
}
