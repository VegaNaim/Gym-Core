package com.gymcore.app.nutrition

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 100% on-device food photo analyzer (no internet, no API keys, no invented macros).
 *
 * Delegates every scan to [FoodVisionRouter] which prefers [LiteRtMexicanFoodEngine]
 * (100% on-device LiteRT classifier for Mexican dishes) and falls back transparently
 * to [LabelingEngine] (ML Kit Image Labeling + HSV color profiling, API 24+).
 *
 * Lifecycle guarantees:
 * - Only one active analysis runs at a time; double taps are safely ignored/rejected.
 * - [Bitmap] is NEVER recycled while either primary or fallback inference is executing;
 *   it is recycled strictly in `finally` after the full chain finishes.
 * - [cancelActiveAnalysis] cancels in-flight futures and suppresses stale callbacks.
 */
class FoodPhotoAnalyzer {

    private val executor = Executors.newSingleThreadExecutor()
    private val statusExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val foregroundFlag = AtomicBoolean(true)
    private val busyFlag = AtomicBoolean(false)
    private val closedFlag = AtomicBoolean(false)
    private val activeGeneration = AtomicInteger(0)

    @Volatile
    private var router: FoodVisionRouter? = null

    interface Callback {
        fun onSuccess(result: FoodAnalysisResult)
        fun onError(error: FoodAnalysisResult.FoodAnalysisException)
    }

    fun interface AvailabilityCallback {
        fun onAvailability(availability: FoodVisionEngine.Availability)
    }

    fun setForegroundActive(inForeground: Boolean) {
        foregroundFlag.set(inForeground)
    }

    fun isBusy(): Boolean = busyFlag.get()

    @Synchronized
    private fun getOrCreateRouter(appContext: Context): FoodVisionRouter {
        var current = router
        if (current == null) {
            val primary = FoodVisionEngineFactory.createFoodVectorClassifierEngineOrNull(appContext)
                ?: FoodVisionEngineFactory.createLiteRtMexicanFoodEngineOrNull(appContext)
            val fallback = FoodVisionEngineFactory.createLabelingEngine()
            current = FoodVisionRouter(primary, fallback)
            router = current
        }
        return current
    }

    fun checkNanoAvailability(context: Context, callback: AvailabilityCallback) {
        if (closedFlag.get()) {
            return
        }
        val appContext = context.applicationContext
        statusExecutor.execute {
            if (closedFlag.get()) {
                return@execute
            }
            var availability = FoodVisionEngine.Availability.UNAVAILABLE
            try {
                availability = getOrCreateRouter(appContext).checkPrimaryAvailability()
            } catch (e: Exception) {
                Log.w(TAG, "checkNanoAvailability failed: ${e.message}", e)
            } catch (e: LinkageError) {
                Log.e(TAG, "checkNanoAvailability linkage error: ${e.message}", e)
            }
            val finalStatus = availability
            mainHandler.post {
                if (!closedFlag.get()) {
                    callback.onAvailability(finalStatus)
                }
            }
        }
    }

    fun downloadNanoModel(context: Context, listener: FoodVisionEngine.DownloadListener) {
        if (closedFlag.get()) {
            return
        }
        val appContext = context.applicationContext
        val mainThreadListener = object : FoodVisionEngine.DownloadListener {
            override fun onStarted(totalBytes: Long) {
                mainHandler.post {
                    if (!closedFlag.get()) {
                        listener.onStarted(totalBytes)
                    }
                }
            }

            override fun onProgress(downloadedBytes: Long) {
                mainHandler.post {
                    if (!closedFlag.get()) {
                        listener.onProgress(downloadedBytes)
                    }
                }
            }

            override fun onCompleted() {
                mainHandler.post {
                    if (!closedFlag.get()) {
                        listener.onCompleted()
                    }
                }
            }

            override fun onFailed(reason: String) {
                mainHandler.post {
                    if (!closedFlag.get()) {
                        listener.onFailed(reason)
                    }
                }
            }
        }
        getOrCreateRouter(appContext).downloadPrimaryModel(mainThreadListener)
    }

    fun analyzePhoto(
        context: Context,
        imageUri: Uri,
        english: Boolean,
        callback: Callback
    ) {
        if (closedFlag.get()) {
            return
        }
        if (!busyFlag.compareAndSet(false, true)) {
            Log.w(TAG, "Ignoring concurrent analyzePhoto call while an analysis is active.")
            return
        }
        val requestGen = activeGeneration.incrementAndGet()
        val appContext = context.applicationContext

        executor.execute {
            var bitmap: Bitmap? = null
            try {
                if (isStaleOrClosed(requestGen)) {
                    return@execute
                }
                bitmap = decodeScaledBitmap(appContext, imageUri)
                if (isStaleOrClosed(requestGen)) {
                    return@execute
                }

                // Extract central HSV color profile once; bitmap stays alive through primary + fallback
                val colorProfile = analyzeCentralColorProfile(bitmap)

                val catalog = OfflineFoodMatcher.loadCatalog(appContext)
                if (catalog.isEmpty()) {
                    throw FoodAnalysisResult.FoodAnalysisException(
                        FoodAnalysisResult.ErrorType.CATALOG_UNAVAILABLE,
                        "Offline nutrition catalog unavailable."
                    )
                }

                val activeRouter = getOrCreateRouter(appContext)
                val result = activeRouter.analyze(bitmap, colorProfile, catalog, english)

                if (!isStaleOrClosed(requestGen)) {
                    postSuccess(requestGen, callback, result)
                }
            } catch (exception: FoodAnalysisResult.FoodAnalysisException) {
                if (exception.errorType != FoodAnalysisResult.ErrorType.CANCELLED &&
                    !isStaleOrClosed(requestGen)
                ) {
                    postError(requestGen, callback, exception)
                }
            } catch (exception: Exception) {
                Log.e(TAG, "Unexpected photo analysis error: ${exception.message}", exception)
                if (!isStaleOrClosed(requestGen)) {
                    postError(
                        requestGen,
                        callback,
                        FoodAnalysisResult.FoodAnalysisException(
                            FoodAnalysisResult.ErrorType.IMAGE_ERROR,
                            exception.message ?: "Image error",
                            exception
                        )
                    )
                }
            } catch (error: LinkageError) {
                Log.e(TAG, "Linkage error during photo analysis: ${error.message}", error)
                if (!isStaleOrClosed(requestGen)) {
                    postError(
                        requestGen,
                        callback,
                        FoodAnalysisResult.FoodAnalysisException(
                            FoodAnalysisResult.ErrorType.SERVER_ERROR,
                            "${error.javaClass.simpleName}: ${error.message}",
                            error
                        )
                    )
                }
            } finally {
                // Recycle ONLY after both GeminiNanoEngine and any LabelingEngine fallback finished
                if (bitmap != null && !bitmap.isRecycled) {
                    bitmap.recycle()
                }
                busyFlag.set(false)
            }
        }
    }

    fun cancelActiveAnalysis() {
        activeGeneration.incrementAndGet()
        router?.cancelActiveRequest()
    }

    fun close() {
        closedFlag.set(true)
        foregroundFlag.set(false)
        cancelActiveAnalysis()
        val current = router
        if (current != null) {
            current.close()
            router = null
        }
        executor.shutdown()
        statusExecutor.shutdown()
    }

    private fun isStaleOrClosed(requestGen: Int): Boolean =
        closedFlag.get() || activeGeneration.get() != requestGen

    @Throws(FoodAnalysisResult.FoodAnalysisException::class)
    private fun decodeScaledBitmap(context: Context, imageUri: Uri): Bitmap {
        var decoded: Bitmap? = null
        try {
            val bounds = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            context.contentResolver.openInputStream(imageUri).use { stream ->
                if (stream == null) {
                    throw FoodAnalysisResult.FoodAnalysisException(
                        FoodAnalysisResult.ErrorType.IMAGE_ERROR,
                        "Could not open image stream."
                    )
                }
                BitmapFactory.decodeStream(stream, null, bounds)
            }

            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                throw FoodAnalysisResult.FoodAnalysisException(
                    FoodAnalysisResult.ErrorType.IMAGE_ERROR,
                    "Invalid image dimensions."
                )
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(
                    bounds.outWidth,
                    bounds.outHeight,
                    MAX_IMAGE_DIMENSION
                )
            }

            context.contentResolver.openInputStream(imageUri).use { stream ->
                if (stream == null) {
                    throw FoodAnalysisResult.FoodAnalysisException(
                        FoodAnalysisResult.ErrorType.IMAGE_ERROR,
                        "Could not open image stream."
                    )
                }
                decoded = BitmapFactory.decodeStream(stream, null, decodeOpts)
            }
            val nonNullDecoded = decoded ?: throw FoodAnalysisResult.FoodAnalysisException(
                FoodAnalysisResult.ErrorType.IMAGE_ERROR,
                "Could not decode image."
            )

            val width = nonNullDecoded.width
            val height = nonNullDecoded.height
            val maxDim = max(width, height)
            if (maxDim > MAX_IMAGE_DIMENSION) {
                val scale = MAX_IMAGE_DIMENSION.toFloat() / maxDim.toFloat()
                val targetW = max(1, (width * scale).roundToInt())
                val targetH = max(1, (height * scale).roundToInt())
                val scaled = Bitmap.createScaledBitmap(nonNullDecoded, targetW, targetH, true)
                if (scaled != nonNullDecoded && !nonNullDecoded.isRecycled) {
                    nonNullDecoded.recycle()
                }
                return scaled
            }
            return nonNullDecoded
        } catch (exception: FoodAnalysisResult.FoodAnalysisException) {
            if (decoded != null && !decoded!!.isRecycled) {
                decoded!!.recycle()
            }
            throw exception
        } catch (exception: IOException) {
            if (decoded != null && !decoded!!.isRecycled) {
                decoded!!.recycle()
            }
            throw FoodAnalysisResult.FoodAnalysisException(
                FoodAnalysisResult.ErrorType.IMAGE_ERROR,
                exception.message ?: "Image I/O error",
                exception
            )
        } catch (exception: SecurityException) {
            if (decoded != null && !decoded!!.isRecycled) {
                decoded!!.recycle()
            }
            throw FoodAnalysisResult.FoodAnalysisException(
                FoodAnalysisResult.ErrorType.IMAGE_ERROR,
                exception.message ?: "Image security error",
                exception
            )
        }
    }

    private fun postSuccess(requestGen: Int, callback: Callback, result: FoodAnalysisResult) {
        mainHandler.post {
            if (!isStaleOrClosed(requestGen)) {
                callback.onSuccess(result)
            }
        }
    }

    private fun postError(
        requestGen: Int,
        callback: Callback,
        error: FoodAnalysisResult.FoodAnalysisException
    ) {
        mainHandler.post {
            if (!isStaleOrClosed(requestGen)) {
                callback.onError(error)
            }
        }
    }

    companion object {
        private const val TAG = "FoodPhotoAnalyzer"
        const val MAX_IMAGE_DIMENSION = 1024

        @JvmField
        val MIN_FOOD_LABEL_CONFIDENCE: Float = OfflineFoodMatcher.FOOD_LABEL_MIN_CONFIDENCE

        @JvmStatic
        fun analyzeCentralColorProfile(bitmap: Bitmap): OfflineFoodMatcher.ImageColorProfile =
            OfflineFoodMatcher.ImageColorProfile.extractFromBitmap(bitmap)

        @JvmStatic
        fun calculateInSampleSize(rawWidth: Int, rawHeight: Int, maxDim: Int): Int {
            var sampleSize = 1
            val maxSide = max(rawWidth, rawHeight)
            while (maxSide / (sampleSize * 2) >= maxDim) {
                sampleSize *= 2
            }
            return sampleSize
        }
    }
}
