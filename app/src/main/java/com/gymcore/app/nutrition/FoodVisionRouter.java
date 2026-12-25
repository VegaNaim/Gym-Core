package com.gymcore.app.nutrition;

import android.graphics.Bitmap;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Dual-engine coordinator that prefers {@link GeminiNanoEngine} when {@code checkAvailability()}
 * reports {@link FoodVisionEngine.Availability#AVAILABLE}, validates its compact JSON strictly
 * (retrying at most once on invalid JSON), and falls back transparently to {@link LabelingEngine}
 * on any unavailability, error, timeout, quota exhaustion, busy state, background block, or
 * repeated invalid JSON.
 *
 * Guarantees:
 * - Single-flight concurrency lock (rejects concurrent double-tap requests while active).
 * - Never masks which engine produced the result ({@link FoodAnalysisResult#engineType}).
 * - Never calls {@code catch (Throwable)} and logs every fallback cause explicitly.
 * - Never recycles the caller's {@link Bitmap}.
 */
public final class FoodVisionRouter {

    private static final String TAG = "FoodVisionRouter";
    public static final int MAX_PRIMARY_ATTEMPTS = 2; // initial + 1 retry on invalid JSON

    public interface Logger {
        void warn(@NonNull String tag, @NonNull String message);

        void error(@NonNull String tag, @NonNull String message, @Nullable Throwable cause);
    }

    private static final Logger ANDROID_LOGGER = new Logger() {
        @Override
        public void warn(@NonNull String tag, @NonNull String message) {
            Log.w(tag, message);
        }

        @Override
        public void error(@NonNull String tag, @NonNull String message, @Nullable Throwable cause) {
            if (cause == null) {
                Log.e(tag, message);
            } else {
                Log.e(tag, message, cause);
            }
        }
    };

    @Nullable
    private final FoodVisionEngine primaryEngine;
    @NonNull
    private final FoodVisionEngine fallbackEngine;
    @NonNull
    private final Logger logger;

    private final AtomicBoolean inFlight = new AtomicBoolean(false);
    private volatile boolean cancelRequested = false;
    @Nullable
    private volatile FoodVisionEngine activeEngine;

    public FoodVisionRouter(
            @Nullable FoodVisionEngine primaryEngine,
            @NonNull FoodVisionEngine fallbackEngine
    ) {
        this(primaryEngine, fallbackEngine, ANDROID_LOGGER);
    }

    public FoodVisionRouter(
            @Nullable FoodVisionEngine primaryEngine,
            @NonNull FoodVisionEngine fallbackEngine,
            @NonNull Logger logger
    ) {
        this.primaryEngine = primaryEngine;
        this.fallbackEngine = fallbackEngine;
        this.logger = logger;
    }

    public boolean isInFlight() {
        return inFlight.get();
    }

    @NonNull
    public FoodVisionEngine.Availability checkPrimaryAvailability() {
        if (primaryEngine == null) {
            return FoodVisionEngine.Availability.UNAVAILABLE;
        }
        try {
            return primaryEngine.checkAvailability();
        } catch (Exception e) {
            logger.warn(TAG, "Primary engine checkAvailability() failed: " + e.getMessage());
            return FoodVisionEngine.Availability.UNAVAILABLE;
        } catch (LinkageError e) {
            logger.error(TAG, "Primary engine checkAvailability() linkage error", e);
            return FoodVisionEngine.Availability.UNAVAILABLE;
        }
    }

    public void downloadPrimaryModel(@NonNull FoodVisionEngine.DownloadListener listener) {
        if (primaryEngine == null) {
            listener.onFailed("Gemini Nano is not supported on this Android version.");
            return;
        }
        try {
            primaryEngine.downloadModel(listener);
        } catch (Exception e) {
            logger.error(TAG, "Failed starting primary model download", e);
            listener.onFailed(e.getMessage() == null ? "Download error" : e.getMessage());
        } catch (LinkageError e) {
            logger.error(TAG, "Linkage error starting primary model download", e);
            listener.onFailed(e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    @NonNull
    public FoodAnalysisResult analyze(
            @Nullable Bitmap bitmap,
            @Nullable OfflineFoodMatcher.ImageColorProfile colorProfile,
            @NonNull List<FoodCatalogItem> catalog,
            boolean english
    ) throws FoodAnalysisResult.FoodAnalysisException {
        if (!inFlight.compareAndSet(false, true)) {
            logger.warn(TAG, "Rejected concurrent food analysis request while inference is in flight.");
            throw new FoodAnalysisResult.FoodAnalysisException(
                    FoodAnalysisResult.ErrorType.CONCURRENT_REQUEST,
                    "An analysis is already in progress.");
        }
        cancelRequested = false;
        try {
            if (catalog.isEmpty()) {
                throw new FoodAnalysisResult.FoodAnalysisException(
                        FoodAnalysisResult.ErrorType.CATALOG_UNAVAILABLE,
                        "Offline nutrition catalog unavailable.");
            }

            FoodVisionEngine.Availability nanoAvailability = checkPrimaryAvailability();
            String fallbackReason = null;

            if (primaryEngine != null && nanoAvailability == FoodVisionEngine.Availability.AVAILABLE) {
                for (int attempt = 0; attempt < MAX_PRIMARY_ATTEMPTS; attempt++) {
                    if (cancelRequested) {
                        throw new FoodAnalysisResult.FoodAnalysisException(
                                FoodAnalysisResult.ErrorType.CANCELLED, "Analysis cancelled.");
                    }
                    boolean isRetry = attempt > 0;
                    activeEngine = primaryEngine;
                    try {
                        FoodVisionEngine.EngineOutput output = primaryEngine.analyze(
                                bitmap, colorProfile, catalog, english, isRetry);
                        if (cancelRequested) {
                            throw new FoodAnalysisResult.FoodAnalysisException(
                                    FoodAnalysisResult.ErrorType.CANCELLED, "Analysis cancelled.");
                        }
                        if (output.rawJson == null) {
                            throw new FoodVisionJsonValidator.ValidationException(
                                    "Primary engine returned null JSON.");
                        }
                        FoodVisionEngine.ParsedVisionResponse parsed =
                                FoodVisionJsonValidator.validateAndParse(output.rawJson);
                        return FoodCatalogResolver.resolve(parsed, catalog, english, nanoAvailability);
                    } catch (FoodVisionJsonValidator.ValidationException ve) {
                        logger.warn(TAG, "Gemini Nano invalid JSON on attempt " + (attempt + 1)
                                + ": " + ve.getMessage());
                        if (attempt + 1 < MAX_PRIMARY_ATTEMPTS && !cancelRequested) {
                            continue;
                        }
                        fallbackReason = "INVALID_JSON_AFTER_RETRY";
                        break;
                    } catch (FoodVisionEngine.EngineFailureException fe) {
                        if (fe.reason == FoodVisionEngine.FailureReason.CANCELLED || cancelRequested) {
                            throw new FoodAnalysisResult.FoodAnalysisException(
                                    FoodAnalysisResult.ErrorType.CANCELLED,
                                    "Analysis cancelled.", fe);
                        }
                        logger.warn(TAG, "Gemini Nano failed (" + fe.reason + "): "
                                + fe.getMessage() + "; falling back to LabelingEngine.");
                        fallbackReason = fe.reason.name();
                        break;
                    } catch (Exception e) {
                        logger.error(TAG, "Unexpected exception from primary engine; falling back.", e);
                        fallbackReason = "ENGINE_ERROR";
                        break;
                    } catch (LinkageError e) {
                        logger.error(TAG, "LinkageError from primary engine; falling back.", e);
                        fallbackReason = "LINKAGE_ERROR";
                        break;
                    }
                }
            } else {
                fallbackReason = primaryEngine == null
                        ? "API_BELOW_26"
                        : nanoAvailability.name();
                logger.warn(TAG, "Using LabelingEngine fallback directly (nano status: "
                        + fallbackReason + ").");
            }

            if (cancelRequested) {
                throw new FoodAnalysisResult.FoodAnalysisException(
                        FoodAnalysisResult.ErrorType.CANCELLED, "Analysis cancelled.");
            }

            return executeFallback(bitmap, colorProfile, catalog, english,
                    nanoAvailability, fallbackReason);
        } finally {
            activeEngine = null;
            inFlight.set(false);
        }
    }

    @NonNull
    private FoodAnalysisResult executeFallback(
            @Nullable Bitmap bitmap,
            @Nullable OfflineFoodMatcher.ImageColorProfile colorProfile,
            @NonNull List<FoodCatalogItem> catalog,
            boolean english,
            @NonNull FoodVisionEngine.Availability nanoAvailability,
            @Nullable String fallbackReason
    ) throws FoodAnalysisResult.FoodAnalysisException {
        activeEngine = fallbackEngine;
        try {
            FoodVisionEngine.EngineOutput output = fallbackEngine.analyze(
                    bitmap, colorProfile, catalog, english, false);
            if (cancelRequested) {
                throw new FoodAnalysisResult.FoodAnalysisException(
                        FoodAnalysisResult.ErrorType.CANCELLED, "Analysis cancelled.");
            }
            if (output.directResult != null) {
                return FoodCatalogResolver.wrapLabelingResult(
                        output.directResult, nanoAvailability, fallbackReason, english);
            }
            if (output.rawJson != null) {
                FoodVisionEngine.ParsedVisionResponse parsed =
                        FoodVisionJsonValidator.validateAndParse(output.rawJson);
                FoodAnalysisResult resolved =
                        FoodCatalogResolver.resolve(parsed, catalog, english, nanoAvailability);
                return resolved.withEngineMetadata(
                        fallbackEngine.getEngineType(),
                        nanoAvailability,
                        fallbackReason,
                        resolved.resolvedItems
                );
            }
            throw new FoodAnalysisResult.FoodAnalysisException(
                    FoodAnalysisResult.ErrorType.SERVER_ERROR,
                    "Fallback engine produced empty output.");
        } catch (FoodVisionEngine.EngineFailureException fe) {
            if (fe.reason == FoodVisionEngine.FailureReason.CANCELLED || cancelRequested) {
                throw new FoodAnalysisResult.FoodAnalysisException(
                        FoodAnalysisResult.ErrorType.CANCELLED, "Analysis cancelled.", fe);
            }
            logger.error(TAG, "Fallback engine failed (" + fe.reason + "): " + fe.getMessage(), fe);
            throw new FoodAnalysisResult.FoodAnalysisException(
                    FoodAnalysisResult.ErrorType.IMAGE_ERROR, fe.getMessage(), fe);
        } catch (FoodVisionJsonValidator.ValidationException ve) {
            logger.error(TAG, "Fallback engine produced invalid JSON", ve);
            throw new FoodAnalysisResult.FoodAnalysisException(
                    FoodAnalysisResult.ErrorType.PARSE_ERROR, ve.getMessage(), ve);
        } catch (FoodAnalysisResult.FoodAnalysisException e) {
            throw e;
        } catch (Exception e) {
            logger.error(TAG, "Unexpected exception in fallback engine", e);
            throw new FoodAnalysisResult.FoodAnalysisException(
                    FoodAnalysisResult.ErrorType.IMAGE_ERROR,
                    e.getMessage() == null ? "Fallback engine error" : e.getMessage(),
                    e);
        } catch (LinkageError e) {
            logger.error(TAG, "LinkageError in fallback engine", e);
            throw new FoodAnalysisResult.FoodAnalysisException(
                    FoodAnalysisResult.ErrorType.SERVER_ERROR,
                    e.getClass().getSimpleName() + ": " + e.getMessage(),
                    e);
        }
    }

    public void cancelActiveRequest() {
        cancelRequested = true;
        FoodVisionEngine current = activeEngine;
        if (current != null) {
            try {
                current.cancelActiveRequest();
            } catch (Exception e) {
                logger.warn(TAG, "Failed cancelling active engine: " + e.getMessage());
            } catch (LinkageError e) {
                logger.warn(TAG, "LinkageError cancelling active engine: " + e.getMessage());
            }
        }
    }

    public void close() {
        cancelActiveRequest();
        if (primaryEngine != null) {
            try {
                primaryEngine.close();
            } catch (Exception e) {
                logger.warn(TAG, "Failed closing primary engine: " + e.getMessage());
            } catch (LinkageError e) {
                logger.warn(TAG, "LinkageError closing primary engine: " + e.getMessage());
            }
        }
        try {
            fallbackEngine.close();
        } catch (Exception e) {
            logger.warn(TAG, "Failed closing fallback engine: " + e.getMessage());
        } catch (LinkageError e) {
            logger.warn(TAG, "LinkageError closing fallback engine: " + e.getMessage());
        }
    }
}
