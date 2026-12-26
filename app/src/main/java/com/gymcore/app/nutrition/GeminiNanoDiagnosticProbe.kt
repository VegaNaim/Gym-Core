package com.gymcore.app.nutrition

import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import com.google.common.util.concurrent.ListenableFuture
import com.google.mlkit.genai.common.DownloadCallback
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.prompt.GenerateContentRequest
import com.google.mlkit.genai.prompt.GenerateContentResponse
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.java.GenerativeModelFutures
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Isolated API 26+ diagnostic probe for ML Kit GenAI Prompt API (Gemini Nano via AICore).
 */
@RequiresApi(Build.VERSION_CODES.O)
class GeminiNanoDiagnosticProbe {

    class StatusSnapshot(
        @JvmField val rawStatusCode: Int,
        @JvmField val statusName: String,
        @JvmField val baseModelName: String?,
        @JvmField val tokenLimit: Int?,
        @JvmField val errorSummary: String?
    )

    fun interface StatusListener {
        fun onResult(snapshot: StatusSnapshot)
    }

    interface DownloadProgressListener {
        fun onStarted(bytesToDownload: Long)
        fun onProgress(totalBytesDownloaded: Long)
        fun onCompleted()
        fun onFailed(errorMessage: String)
    }

    interface InferenceListener {
        fun onSuccess(outputText: String, latencyMs: Long)
        fun onFailure(errorMessage: String)
    }

    private val executor = Executors.newSingleThreadExecutor()
    private val busy = AtomicBoolean(false)

    @Volatile
    private var modelFutures: GenerativeModelFutures? = null

    @Volatile
    private var activeFuture: ListenableFuture<*>? = null

    @Synchronized
    private fun getOrCreateClient(): GenerativeModelFutures =
        modelFutures ?: GenerativeModelFutures.from(Generation.getClient()).also {
            modelFutures = it
        }

    val isBusy: Boolean
        get() = busy.get()

    fun checkStatus(listener: StatusListener) {
        if (!busy.compareAndSet(false, true)) {
            Log.w(TAG, "Ignoring concurrent checkStatus() request while probe is busy.")
            return
        }
        executor.execute {
            try {
                val client = getOrCreateClient()
                val statusFuture = client.checkStatus()
                activeFuture = statusFuture
                val code = statusFuture.get(STATUS_TIMEOUT_SECONDS, TimeUnit.SECONDS) ?: FeatureStatus.UNAVAILABLE
                val statusName = statusNameOf(code)
                var modelName: String? = null
                var tokenLimit: Int? = null
                if (code == FeatureStatus.AVAILABLE) {
                    modelName = fetchOptionalModelName(client)
                    tokenLimit = fetchOptionalTokenLimit(client)
                }
                listener.onResult(StatusSnapshot(code, statusName, modelName, tokenLimit, null))
            } catch (e: TimeoutException) {
                cancelActiveFuture()
                Log.w(TAG, "checkStatus() timed out after ${STATUS_TIMEOUT_SECONDS}s", e)
                listener.onResult(
                    StatusSnapshot(-1, "TIMEOUT", null, null, "Timeout (${STATUS_TIMEOUT_SECONDS}s): ${e.message}")
                )
            } catch (e: InterruptedException) {
                cancelActiveFuture()
                Thread.currentThread().interrupt()
                Log.w(TAG, "checkStatus() interrupted", e)
                listener.onResult(StatusSnapshot(-1, "INTERRUPTED", null, null, e.message))
            } catch (e: ExecutionException) {
                val details = describeException((e.cause as? Exception) ?: e)
                Log.e(TAG, "checkStatus() failed: $details", e)
                listener.onResult(StatusSnapshot(-1, "ERROR", null, null, details))
            } catch (e: Exception) {
                val details = describeException(e)
                Log.e(TAG, "checkStatus() unexpected exception: $details", e)
                listener.onResult(StatusSnapshot(-1, "ERROR", null, null, details))
            } catch (e: LinkageError) {
                val details = "${e.javaClass.simpleName}: ${e.message}"
                Log.e(TAG, "checkStatus() linkage error: $details", e)
                listener.onResult(StatusSnapshot(-1, "LINKAGE_ERROR", null, null, details))
            } finally {
                activeFuture = null
                busy.set(false)
            }
        }
    }

    fun downloadModel(listener: DownloadProgressListener) {
        if (!busy.compareAndSet(false, true)) {
            Log.w(TAG, "Ignoring concurrent downloadModel() request while probe is busy.")
            return
        }
        executor.execute {
            try {
                val downloadFuture = getOrCreateClient().download(object : DownloadCallback {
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
                        val details = describeException(e)
                        Log.e(TAG, "Model download callback failed: $details", e)
                        listener.onFailed(details)
                    }
                })
                activeFuture = downloadFuture
                downloadFuture.get()
            } catch (e: InterruptedException) {
                cancelActiveFuture()
                Thread.currentThread().interrupt()
                Log.w(TAG, "Model download interrupted", e)
                listener.onFailed("Download cancelled.")
            } catch (e: ExecutionException) {
                val details = describeException((e.cause as? Exception) ?: e)
                Log.e(TAG, "Model download future failed: $details", e)
                listener.onFailed(details)
            } catch (e: Exception) {
                val details = describeException(e)
                Log.e(TAG, "Model download exception: $details", e)
                listener.onFailed(details)
            } catch (e: LinkageError) {
                val details = "${e.javaClass.simpleName}: ${e.message}"
                Log.e(TAG, "Model download linkage error: $details", e)
                listener.onFailed(details)
            } finally {
                activeFuture = null
                busy.set(false)
            }
        }
    }

    fun runTestInference(listener: InferenceListener) {
        if (!busy.compareAndSet(false, true)) {
            Log.w(TAG, "Ignoring concurrent runTestInference() request while probe is busy.")
            return
        }
        executor.execute {
            val startMs = System.currentTimeMillis()
            try {
                val builder = GenerateContentRequest.Builder(
                    TextPart("Reply ONLY with compact JSON: {\"ok\":true,\"lang\":\"es\"}")
                ).apply {
                    temperature = 0.1f
                    candidateCount = 1
                    maxOutputTokens = TEST_MAX_OUTPUT_TOKENS
                }
                val future = getOrCreateClient().generateContent(builder.build())
                activeFuture = future
                val response = future.get(INFERENCE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                val elapsedMs = System.currentTimeMillis() - startMs
                listener.onSuccess(extractFirstText(response), elapsedMs)
            } catch (e: TimeoutException) {
                cancelActiveFuture()
                Log.w(TAG, "Test inference timed out after ${INFERENCE_TIMEOUT_SECONDS}s", e)
                listener.onFailure("Timeout (${INFERENCE_TIMEOUT_SECONDS}s)")
            } catch (e: InterruptedException) {
                cancelActiveFuture()
                Thread.currentThread().interrupt()
                Log.w(TAG, "Test inference interrupted", e)
                listener.onFailure("Cancelled")
            } catch (e: ExecutionException) {
                val details = describeException((e.cause as? Exception) ?: e)
                Log.e(TAG, "Test inference failed: $details", e)
                listener.onFailure(details)
            } catch (e: Exception) {
                val details = describeException(e)
                Log.e(TAG, "Test inference exception: $details", e)
                listener.onFailure(details)
            } catch (e: LinkageError) {
                val details = "${e.javaClass.simpleName}: ${e.message}"
                Log.e(TAG, "Test inference linkage error: $details", e)
                listener.onFailure(details)
            } finally {
                activeFuture = null
                busy.set(false)
            }
        }
    }

    fun cancelAndClose() {
        cancelActiveFuture()
        executor.execute {
            synchronized(this) {
                modelFutures?.let {
                    try {
                        it.getGenerativeModel().close()
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed closing GenerativeModel", e)
                    } catch (e: LinkageError) {
                        Log.w(TAG, "Linkage error closing GenerativeModel", e)
                    }
                    modelFutures = null
                }
            }
        }
        executor.shutdown()
    }

    private fun cancelActiveFuture() {
        val current = activeFuture
        if (current != null && !current.isDone) {
            current.cancel(true)
        }
    }

    private fun fetchOptionalModelName(client: GenerativeModelFutures): String? = try {
        client.getBaseModelName().get(4L, TimeUnit.SECONDS)
    } catch (e: Exception) {
        Log.w(TAG, "getBaseModelName() unavailable: ${e.message}")
        null
    } catch (e: LinkageError) {
        Log.w(TAG, "getBaseModelName() linkage error: ${e.message}")
        null
    }

    private fun fetchOptionalTokenLimit(client: GenerativeModelFutures): Int? = try {
        client.getTokenLimit().get(4L, TimeUnit.SECONDS)
    } catch (e: Exception) {
        Log.w(TAG, "getTokenLimit() unavailable: ${e.message}")
        null
    } catch (e: LinkageError) {
        Log.w(TAG, "getTokenLimit() linkage error: ${e.message}")
        null
    }

    companion object {
        private const val TAG = "GeminiNanoDiagProbe"
        private const val STATUS_TIMEOUT_SECONDS = 10L
        private const val INFERENCE_TIMEOUT_SECONDS = 10L
        private const val TEST_MAX_OUTPUT_TOKENS = 256

        private fun extractFirstText(response: GenerateContentResponse?): String {
            val candidates = response?.candidates ?: return "(empty response)"
            if (candidates.isEmpty()) return "(no candidates)"
            return candidates[0].text?.trim() ?: "(null text)"
        }

        @JvmStatic
        fun statusNameOf(featureStatus: Int): String = when (featureStatus) {
            FeatureStatus.UNAVAILABLE -> "UNAVAILABLE"
            FeatureStatus.DOWNLOADABLE -> "DOWNLOADABLE"
            FeatureStatus.DOWNLOADING -> "DOWNLOADING"
            FeatureStatus.AVAILABLE -> "AVAILABLE"
            else -> "UNKNOWN($featureStatus)"
        }

        private fun describeException(e: Exception): String {
            if (e is GenAiException) {
                return "GenAiException[code=${e.errorCode} (${errorCodeNameOf(e.errorCode)}), aiCoreCode=${e.aiCoreErrorCode}, retryDelay=${e.retryDelay}]: ${e.message}"
            }
            return "${e.javaClass.simpleName}: ${e.message}"
        }

        private fun errorCodeNameOf(code: Int): String = when (code) {
            GenAiException.ErrorCode.REQUEST_PROCESSING_ERROR -> "REQUEST_PROCESSING_ERROR"
            GenAiException.ErrorCode.CANCELLED -> "CANCELLED"
            GenAiException.ErrorCode.NOT_AVAILABLE -> "NOT_AVAILABLE"
            GenAiException.ErrorCode.BUSY -> "BUSY"
            GenAiException.ErrorCode.RESPONSE_PROCESSING_ERROR -> "RESPONSE_PROCESSING_ERROR"
            GenAiException.ErrorCode.REQUEST_TOO_LARGE -> "REQUEST_TOO_LARGE"
            GenAiException.ErrorCode.REQUEST_TOO_SMALL -> "REQUEST_TOO_SMALL"
            GenAiException.ErrorCode.RESPONSE_GENERATION_ERROR -> "RESPONSE_GENERATION_ERROR"
            GenAiException.ErrorCode.NOT_SUPPORTED -> "NOT_SUPPORTED"
            GenAiException.ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED -> "PER_APP_BATTERY_USE_QUOTA_EXCEEDED"
            GenAiException.ErrorCode.BACKGROUND_USE_BLOCKED -> "BACKGROUND_USE_BLOCKED"
            GenAiException.ErrorCode.NOT_ENOUGH_DISK_SPACE -> "NOT_ENOUGH_DISK_SPACE"
            GenAiException.ErrorCode.NEEDS_SYSTEM_UPDATE -> "NEEDS_SYSTEM_UPDATE"
            GenAiException.ErrorCode.FEATURE_NOT_FOUND -> "FEATURE_NOT_FOUND"
            GenAiException.ErrorCode.AICORE_INCOMPATIBLE -> "AICORE_INCOMPATIBLE"
            GenAiException.ErrorCode.INVALID_INPUT_IMAGE -> "INVALID_INPUT_IMAGE"
            else -> "UNKNOWN"
        }
    }
}
