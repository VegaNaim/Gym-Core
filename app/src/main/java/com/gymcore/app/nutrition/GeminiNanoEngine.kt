package com.gymcore.app.nutrition

import android.graphics.Bitmap
import android.os.Build
import android.os.Looper
import android.util.Log
import androidx.annotation.RequiresApi
import com.google.common.util.concurrent.ListenableFuture
import com.google.mlkit.genai.common.DownloadCallback
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.prompt.GenerateContentRequest
import com.google.mlkit.genai.prompt.GenerateContentResponse
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.ImagePart
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.java.GenerativeModelFutures
import java.util.concurrent.CancellationException
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * On-device multimodal food vision engine backed by ML Kit GenAI Prompt API (Gemini Nano / AICore).
 */
@RequiresApi(Build.VERSION_CODES.O)
class GeminiNanoEngine(
    private val foregroundChecker: ForegroundChecker
) : FoodVisionEngine {

    fun interface ForegroundChecker {
        fun isInForeground(): Boolean
    }

    private val downloadExecutor = Executors.newSingleThreadExecutor()
    private val downloadInFlight = AtomicBoolean(false)

    @Volatile
    private var modelFutures: GenerativeModelFutures? = null

    @Volatile
    private var activeRequestFuture: ListenableFuture<*>? = null

    @Volatile
    private var activeDownloadFuture: ListenableFuture<Void>? = null

    @Synchronized
    private fun getOrCreateClient(): GenerativeModelFutures {
        return modelFutures ?: GenerativeModelFutures.from(Generation.getClient()).also {
            modelFutures = it
        }
    }

    override val engineType: FoodVisionEngine.EngineType
        get() = FoodVisionEngine.EngineType.GEMINI_NANO

    override fun checkAvailability(): FoodVisionEngine.Availability {
        return try {
            val rawStatus = getOrCreateClient().checkStatus().get(STATUS_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            when (rawStatus ?: FeatureStatus.UNAVAILABLE) {
                FeatureStatus.AVAILABLE -> FoodVisionEngine.Availability.AVAILABLE
                FeatureStatus.DOWNLOADABLE -> FoodVisionEngine.Availability.DOWNLOADABLE
                FeatureStatus.DOWNLOADING -> FoodVisionEngine.Availability.DOWNLOADING
                else -> FoodVisionEngine.Availability.UNAVAILABLE
            }
        } catch (e: TimeoutException) {
            Log.w(TAG, "Gemini Nano checkStatus() timed out after ${STATUS_TIMEOUT_SECONDS}s", e)
            FoodVisionEngine.Availability.UNAVAILABLE
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            Log.w(TAG, "Gemini Nano checkStatus() interrupted", e)
            FoodVisionEngine.Availability.UNAVAILABLE
        } catch (e: ExecutionException) {
            Log.w(TAG, "Gemini Nano checkStatus() failed: ${describeCause(e)}", e)
            FoodVisionEngine.Availability.UNAVAILABLE
        } catch (e: Exception) {
            Log.w(TAG, "Gemini Nano checkStatus() unexpected exception: ${e.message}", e)
            FoodVisionEngine.Availability.UNAVAILABLE
        } catch (e: LinkageError) {
            Log.e(TAG, "Gemini Nano checkStatus() linkage error: ${e.message}", e)
            FoodVisionEngine.Availability.UNAVAILABLE
        }
    }

    override fun downloadModel(listener: FoodVisionEngine.DownloadListener) {
        if (!downloadInFlight.compareAndSet(false, true)) {
            Log.w(TAG, "Ignoring duplicate Gemini Nano download request while download is active.")
            return
        }
        downloadExecutor.execute {
            try {
                val future = getOrCreateClient().download(object : DownloadCallback {
                    override fun onDownloadStarted(bytesToDownload: Long) {
                        listener.onStarted(bytesToDownload)
                    }

                    override fun onDownloadProgress(totalBytesDownloaded: Long) {
                        listener.onProgress(totalBytesDownloaded)
                    }

                    override fun onDownloadCompleted() {
                        listener.onCompleted()
                    }

                    override fun onDownloadFailed(e: GenAiException) {
                        val reason = describeGenAiException(e)
                        Log.e(TAG, "Gemini Nano download callback failed: $reason", e)
                        listener.onFailed(reason)
                    }
                })
                activeDownloadFuture = future
                future.get()
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                Log.w(TAG, "Gemini Nano download interrupted", e)
                listener.onFailed("Download cancelled.")
            } catch (e: ExecutionException) {
                val details = describeCause(e)
                Log.e(TAG, "Gemini Nano download failed: $details", e)
                listener.onFailed(details)
            } catch (e: Exception) {
                val details = "${e.javaClass.simpleName}: ${e.message}"
                Log.e(TAG, "Gemini Nano download exception: $details", e)
                listener.onFailed(details)
            } catch (e: LinkageError) {
                val details = "${e.javaClass.simpleName}: ${e.message}"
                Log.e(TAG, "Gemini Nano download linkage error: $details", e)
                listener.onFailed(details)
            } finally {
                activeDownloadFuture = null
                downloadInFlight.set(false)
            }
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
        if (Looper.myLooper() == Looper.getMainLooper()) {
            Log.e(TAG, "Gemini Nano inference attempted on the main thread; aborting.")
            throw FoodVisionEngine.EngineFailureException(
                FoodVisionEngine.FailureReason.ENGINE_ERROR,
                "Gemini Nano inference must run off the main thread."
            )
        }
        if (!foregroundChecker.isInForeground()) {
            Log.w(TAG, "Skipping Gemini Nano inference because app is not in the foreground.")
            throw FoodVisionEngine.EngineFailureException(
                FoodVisionEngine.FailureReason.BACKGROUND_BLOCKED,
                "App is not in foreground."
            )
        }
        if (bitmap == null || bitmap.isRecycled) {
            throw FoodVisionEngine.EngineFailureException(
                FoodVisionEngine.FailureReason.ENGINE_ERROR,
                "Bitmap is null or already recycled."
            )
        }

        val prompt = if (isRetry) {
            FoodVisionJsonValidator.buildRetryPrompt()
        } else {
            FoodVisionJsonValidator.buildPrimaryPrompt()
        }

        var future: ListenableFuture<GenerateContentResponse>? = null
        return try {
            val builder = GenerateContentRequest.Builder(ImagePart(bitmap), TextPart(prompt)).apply {
                temperature = 0.1f
                candidateCount = 1
                maxOutputTokens = FoodVisionJsonValidator.MAX_OUTPUT_TOKENS
            }
            future = getOrCreateClient().generateContent(builder.build())
            activeRequestFuture = future
            val response = future.get(INFERENCE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            FoodVisionEngine.EngineOutput.ofRawJson(extractFirstText(response))
        } catch (e: TimeoutException) {
            cancelFuture(future)
            Log.w(TAG, "Gemini Nano inference timed out after ${INFERENCE_TIMEOUT_SECONDS}s", e)
            throw FoodVisionEngine.EngineFailureException(
                FoodVisionEngine.FailureReason.TIMEOUT,
                "Inference timed out after ${INFERENCE_TIMEOUT_SECONDS}s",
                e
            )
        } catch (e: CancellationException) {
            Log.w(TAG, "Gemini Nano inference cancelled", e)
            throw FoodVisionEngine.EngineFailureException(
                FoodVisionEngine.FailureReason.CANCELLED, "Inference cancelled", e
            )
        } catch (e: InterruptedException) {
            cancelFuture(future)
            Thread.currentThread().interrupt()
            Log.w(TAG, "Gemini Nano inference interrupted", e)
            throw FoodVisionEngine.EngineFailureException(
                FoodVisionEngine.FailureReason.CANCELLED, "Inference interrupted", e
            )
        } catch (e: ExecutionException) {
            throw mapExecutionException(e)
        } catch (e: Exception) {
            Log.e(TAG, "Gemini Nano inference exception: ${e.message}", e)
            throw FoodVisionEngine.EngineFailureException(
                FoodVisionEngine.FailureReason.ENGINE_ERROR,
                "${e.javaClass.simpleName}: ${e.message}",
                e
            )
        } catch (e: LinkageError) {
            Log.e(TAG, "Gemini Nano inference linkage error: ${e.message}", e)
            throw FoodVisionEngine.EngineFailureException(
                FoodVisionEngine.FailureReason.UNAVAILABLE,
                "${e.javaClass.simpleName}: ${e.message}",
                e
            )
        } finally {
            activeRequestFuture = null
        }
    }

    override fun cancelActiveRequest() {
        cancelFuture(activeRequestFuture)
        activeRequestFuture = null
    }

    override fun close() {
        cancelActiveRequest()
        cancelFuture(activeDownloadFuture)
        activeDownloadFuture = null
        synchronized(this) {
            modelFutures?.let {
                try {
                    it.getGenerativeModel().close()
                } catch (e: Exception) {
                    Log.w(TAG, "Error closing Gemini Nano GenerativeModel", e)
                } catch (e: LinkageError) {
                    Log.w(TAG, "Linkage error closing Gemini Nano GenerativeModel", e)
                }
                modelFutures = null
            }
        }
        downloadExecutor.shutdown()
    }

    companion object {
        private const val TAG = "GeminiNanoEngine"
        private const val STATUS_TIMEOUT_SECONDS = 5L
        const val INFERENCE_TIMEOUT_SECONDS = 9L

        private fun cancelFuture(future: ListenableFuture<*>?) {
            if (future != null && !future.isDone) {
                future.cancel(true)
            }
        }

        @Throws(FoodVisionEngine.EngineFailureException::class)
        private fun extractFirstText(response: GenerateContentResponse?): String {
            val candidates = response?.candidates
                ?: throw FoodVisionEngine.EngineFailureException(
                    FoodVisionEngine.FailureReason.ENGINE_ERROR,
                    if (response == null) "Null GenerateContentResponse." else "No candidates in response."
                )
            if (candidates.isEmpty()) {
                throw FoodVisionEngine.EngineFailureException(
                    FoodVisionEngine.FailureReason.ENGINE_ERROR, "No candidates in response."
                )
            }
            val text = candidates[0].text?.trim()
            if (text.isNullOrEmpty()) {
                throw FoodVisionEngine.EngineFailureException(
                    FoodVisionEngine.FailureReason.ENGINE_ERROR, "Empty text candidate."
                )
            }
            return text
        }

        private fun mapExecutionException(e: ExecutionException): FoodVisionEngine.EngineFailureException {
            val cause = e.cause
            if (cause is GenAiException) {
                val details = describeGenAiException(cause)
                return when (cause.errorCode) {
                    GenAiException.ErrorCode.CANCELLED -> {
                        Log.w(TAG, "Gemini Nano cancelled: $details")
                        FoodVisionEngine.EngineFailureException(FoodVisionEngine.FailureReason.CANCELLED, details, cause)
                    }
                    GenAiException.ErrorCode.BUSY -> {
                        Log.w(TAG, "Gemini Nano busy: $details")
                        FoodVisionEngine.EngineFailureException(FoodVisionEngine.FailureReason.BUSY, details, cause)
                    }
                    GenAiException.ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED -> {
                        Log.w(TAG, "Gemini Nano quota exceeded: $details")
                        FoodVisionEngine.EngineFailureException(FoodVisionEngine.FailureReason.QUOTA_EXCEEDED, details, cause)
                    }
                    GenAiException.ErrorCode.BACKGROUND_USE_BLOCKED -> {
                        Log.w(TAG, "Gemini Nano background blocked: $details")
                        FoodVisionEngine.EngineFailureException(FoodVisionEngine.FailureReason.BACKGROUND_BLOCKED, details, cause)
                    }
                    GenAiException.ErrorCode.NOT_AVAILABLE,
                    GenAiException.ErrorCode.NOT_SUPPORTED,
                    GenAiException.ErrorCode.FEATURE_NOT_FOUND,
                    GenAiException.ErrorCode.AICORE_INCOMPATIBLE,
                    GenAiException.ErrorCode.NEEDS_SYSTEM_UPDATE -> {
                        Log.w(TAG, "Gemini Nano unavailable: $details")
                        FoodVisionEngine.EngineFailureException(FoodVisionEngine.FailureReason.UNAVAILABLE, details, cause)
                    }
                    else -> {
                        Log.e(TAG, "Gemini Nano GenAiException: $details", cause)
                        FoodVisionEngine.EngineFailureException(FoodVisionEngine.FailureReason.ENGINE_ERROR, details, cause)
                    }
                }
            }
            val details = describeCause(e)
            Log.e(TAG, "Gemini Nano ExecutionException: $details", e)
            return FoodVisionEngine.EngineFailureException(FoodVisionEngine.FailureReason.ENGINE_ERROR, details, cause)
        }

        private fun describeCause(e: ExecutionException): String {
            val cause = e.cause
            return when {
                cause is GenAiException -> describeGenAiException(cause)
                cause != null -> "${cause.javaClass.simpleName}: ${cause.message}"
                else -> "${e.javaClass.simpleName}: ${e.message}"
            }
        }

        private fun describeGenAiException(ge: GenAiException): String =
            "GenAiException[code=${ge.errorCode}, aiCoreCode=${ge.aiCoreErrorCode}, retryDelay=${ge.retryDelay}]: ${ge.message}"
    }
}
