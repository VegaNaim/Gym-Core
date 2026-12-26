package com.gymcore.app.nutrition

import android.graphics.Bitmap
import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Dual-engine coordinator that prefers [LiteRtMexicanFoodEngine] when available and falls back
 * transparently to [LabelingEngine].
 */
class FoodVisionRouter @JvmOverloads constructor(
    private val primaryEngine: FoodVisionEngine?,
    private val fallbackEngine: FoodVisionEngine,
    private val logger: Logger = ANDROID_LOGGER
) {

    interface Logger {
        fun warn(tag: String, message: String)
        fun error(tag: String, message: String, cause: Throwable?)
    }

    private val inFlight = AtomicBoolean(false)

    @Volatile
    private var cancelRequested = false

    @Volatile
    private var activeEngine: FoodVisionEngine? = null

    val isInFlight: Boolean
        get() = inFlight.get()

    fun checkPrimaryAvailability(): FoodVisionEngine.Availability {
        val primary = primaryEngine ?: return FoodVisionEngine.Availability.UNAVAILABLE
        return try {
            primary.checkAvailability()
        } catch (e: Exception) {
            logger.warn(TAG, "Primary engine checkAvailability() failed: ${e.message}")
            FoodVisionEngine.Availability.UNAVAILABLE
        } catch (e: LinkageError) {
            logger.error(TAG, "Primary engine checkAvailability() linkage error", e)
            FoodVisionEngine.Availability.UNAVAILABLE
        }
    }

    fun downloadPrimaryModel(listener: FoodVisionEngine.DownloadListener) {
        val primary = primaryEngine
        if (primary == null) {
            listener.onFailed("Gemini Nano is not supported on this Android version.")
            return
        }
        try {
            primary.downloadModel(listener)
        } catch (e: Exception) {
            logger.error(TAG, "Failed starting primary model download", e)
            listener.onFailed(e.message ?: "Download error")
        } catch (e: LinkageError) {
            logger.error(TAG, "Linkage error starting primary model download", e)
            listener.onFailed("${e.javaClass.simpleName}: ${e.message}")
        }
    }

    @Throws(FoodAnalysisResult.FoodAnalysisException::class)
    fun analyze(
        bitmap: Bitmap?,
        colorProfile: OfflineFoodMatcher.ImageColorProfile?,
        catalog: List<FoodCatalogItem>,
        english: Boolean
    ): FoodAnalysisResult {
        if (!inFlight.compareAndSet(false, true)) {
            logger.warn(TAG, "Rejected concurrent food analysis request while inference is in flight.")
            throw FoodAnalysisResult.FoodAnalysisException(
                FoodAnalysisResult.ErrorType.CONCURRENT_REQUEST,
                "An analysis is already in progress."
            )
        }
        cancelRequested = false
        try {
            if (catalog.isEmpty()) {
                throw FoodAnalysisResult.FoodAnalysisException(
                    FoodAnalysisResult.ErrorType.CATALOG_UNAVAILABLE,
                    "Offline nutrition catalog unavailable."
                )
            }

            val nanoAvailability = checkPrimaryAvailability()
            var fallbackReason: String? = null

            if (primaryEngine != null && nanoAvailability == FoodVisionEngine.Availability.AVAILABLE) {
                for (attempt in 0 until MAX_PRIMARY_ATTEMPTS) {
                    if (cancelRequested) {
                        throw FoodAnalysisResult.FoodAnalysisException(
                            FoodAnalysisResult.ErrorType.CANCELLED, "Analysis cancelled."
                        )
                    }
                    val isRetry = attempt > 0
                    activeEngine = primaryEngine
                    try {
                        val output = primaryEngine.analyze(bitmap, colorProfile, catalog, english, isRetry)
                        if (cancelRequested) {
                            throw FoodAnalysisResult.FoodAnalysisException(
                                FoodAnalysisResult.ErrorType.CANCELLED, "Analysis cancelled."
                            )
                        }
                        if (output.directResult != null) {
                            return output.directResult.withEngineMetadata(
                                primaryEngine.engineType,
                                nanoAvailability,
                                null,
                                output.directResult.resolvedItems
                            )
                        }
                        val rawJson = output.rawJson
                            ?: throw FoodVisionJsonValidator.ValidationException("Primary engine returned null JSON.")
                        val parsed = FoodVisionJsonValidator.validateAndParse(rawJson)
                        return FoodCatalogResolver.resolve(parsed, catalog, english, nanoAvailability)
                    } catch (ve: FoodVisionJsonValidator.ValidationException) {
                        logger.warn(TAG, "Gemini Nano invalid JSON on attempt ${attempt + 1}: ${ve.message}")
                        if (attempt + 1 < MAX_PRIMARY_ATTEMPTS && !cancelRequested) continue
                        fallbackReason = "INVALID_JSON_AFTER_RETRY"
                        break
                    } catch (fe: FoodVisionEngine.EngineFailureException) {
                        if (fe.reason == FoodVisionEngine.FailureReason.CANCELLED || cancelRequested) {
                            throw FoodAnalysisResult.FoodAnalysisException(
                                FoodAnalysisResult.ErrorType.CANCELLED, "Analysis cancelled.", fe
                            )
                        }
                        logger.warn(TAG, "Gemini Nano failed (${fe.reason}): ${fe.message}; falling back to LabelingEngine.")
                        fallbackReason = fe.reason.name
                        break
                    } catch (e: Exception) {
                        logger.error(TAG, "Unexpected exception from primary engine; falling back.", e)
                        fallbackReason = "ENGINE_ERROR"
                        break
                    } catch (e: LinkageError) {
                        logger.error(TAG, "LinkageError from primary engine; falling back.", e)
                        fallbackReason = "LINKAGE_ERROR"
                        break
                    }
                }
            } else {
                fallbackReason = if (primaryEngine == null) "API_BELOW_26" else nanoAvailability.name
                logger.warn(TAG, "Using LabelingEngine fallback directly (nano status: $fallbackReason).")
            }

            if (cancelRequested) {
                throw FoodAnalysisResult.FoodAnalysisException(
                    FoodAnalysisResult.ErrorType.CANCELLED, "Analysis cancelled."
                )
            }
            return executeFallback(bitmap, colorProfile, catalog, english, nanoAvailability, fallbackReason)
        } finally {
            activeEngine = null
            inFlight.set(false)
        }
    }

    @Throws(FoodAnalysisResult.FoodAnalysisException::class)
    private fun executeFallback(
        bitmap: Bitmap?,
        colorProfile: OfflineFoodMatcher.ImageColorProfile?,
        catalog: List<FoodCatalogItem>,
        english: Boolean,
        nanoAvailability: FoodVisionEngine.Availability,
        fallbackReason: String?
    ): FoodAnalysisResult {
        activeEngine = fallbackEngine
        return try {
            val output = fallbackEngine.analyze(bitmap, colorProfile, catalog, english, false)
            if (cancelRequested) {
                throw FoodAnalysisResult.FoodAnalysisException(
                    FoodAnalysisResult.ErrorType.CANCELLED, "Analysis cancelled."
                )
            }
            when {
                output.directResult != null ->
                    FoodCatalogResolver.wrapLabelingResult(output.directResult, nanoAvailability, fallbackReason, english)
                output.rawJson != null -> {
                    val parsed = FoodVisionJsonValidator.validateAndParse(output.rawJson)
                    val resolved = FoodCatalogResolver.resolve(parsed, catalog, english, nanoAvailability)
                    resolved.withEngineMetadata(
                        fallbackEngine.engineType,
                        nanoAvailability,
                        fallbackReason,
                        resolved.resolvedItems
                    )
                }
                else -> throw FoodAnalysisResult.FoodAnalysisException(
                    FoodAnalysisResult.ErrorType.SERVER_ERROR,
                    "Fallback engine produced empty output."
                )
            }
        } catch (fe: FoodVisionEngine.EngineFailureException) {
            if (fe.reason == FoodVisionEngine.FailureReason.CANCELLED || cancelRequested) {
                throw FoodAnalysisResult.FoodAnalysisException(
                    FoodAnalysisResult.ErrorType.CANCELLED, "Analysis cancelled.", fe
                )
            }
            logger.error(TAG, "Fallback engine failed (${fe.reason}): ${fe.message}", fe)
            throw FoodAnalysisResult.FoodAnalysisException(
                FoodAnalysisResult.ErrorType.IMAGE_ERROR, fe.message, fe
            )
        } catch (ve: FoodVisionJsonValidator.ValidationException) {
            logger.error(TAG, "Fallback engine produced invalid JSON", ve)
            throw FoodAnalysisResult.FoodAnalysisException(
                FoodAnalysisResult.ErrorType.PARSE_ERROR, ve.message, ve
            )
        } catch (e: FoodAnalysisResult.FoodAnalysisException) {
            throw e
        } catch (e: Exception) {
            logger.error(TAG, "Unexpected exception in fallback engine", e)
            throw FoodAnalysisResult.FoodAnalysisException(
                FoodAnalysisResult.ErrorType.IMAGE_ERROR,
                e.message ?: "Fallback engine error",
                e
            )
        } catch (e: LinkageError) {
            logger.error(TAG, "LinkageError in fallback engine", e)
            throw FoodAnalysisResult.FoodAnalysisException(
                FoodAnalysisResult.ErrorType.SERVER_ERROR,
                "${e.javaClass.simpleName}: ${e.message}",
                e
            )
        }
    }

    fun cancelActiveRequest() {
        cancelRequested = true
        activeEngine?.let { current ->
            try {
                current.cancelActiveRequest()
            } catch (e: Exception) {
                logger.warn(TAG, "Failed cancelling active engine: ${e.message}")
            } catch (e: LinkageError) {
                logger.warn(TAG, "LinkageError cancelling active engine: ${e.message}")
            }
        }
    }

    fun close() {
        cancelActiveRequest()
        primaryEngine?.let { primary ->
            try {
                primary.close()
            } catch (e: Exception) {
                logger.warn(TAG, "Failed closing primary engine: ${e.message}")
            } catch (e: LinkageError) {
                logger.warn(TAG, "LinkageError closing primary engine: ${e.message}")
            }
        }
        try {
            fallbackEngine.close()
        } catch (e: Exception) {
            logger.warn(TAG, "Failed closing fallback engine: ${e.message}")
        } catch (e: LinkageError) {
            logger.warn(TAG, "LinkageError closing fallback engine: ${e.message}")
        }
    }

    companion object {
        private const val TAG = "FoodVisionRouter"
        const val MAX_PRIMARY_ATTEMPTS = 2

        private val ANDROID_LOGGER = object : Logger {
            override fun warn(tag: String, message: String) {
                Log.w(tag, message)
            }

            override fun error(tag: String, message: String, cause: Throwable?) {
                if (cause == null) Log.e(tag, message) else Log.e(tag, message, cause)
            }
        }
    }
}
