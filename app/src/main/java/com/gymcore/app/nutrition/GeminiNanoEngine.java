package com.gymcore.app.nutrition;

import android.graphics.Bitmap;
import android.os.Build;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.genai.common.DownloadCallback;
import com.google.mlkit.genai.common.FeatureStatus;
import com.google.mlkit.genai.common.GenAiException;
import com.google.mlkit.genai.prompt.Candidate;
import com.google.mlkit.genai.prompt.GenerateContentRequest;
import com.google.mlkit.genai.prompt.GenerateContentResponse;
import com.google.mlkit.genai.prompt.Generation;
import com.google.mlkit.genai.prompt.ImagePart;
import com.google.mlkit.genai.prompt.TextPart;
import com.google.mlkit.genai.prompt.java.GenerativeModelFutures;

import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * On-device multimodal food vision engine backed by ML Kit GenAI Prompt API (Gemini Nano / AICore).
 *
 * Isolation & safety guarantees:
 * - Annotated {@code @RequiresApi(26)} and instantiated ONLY behind {@code Build.VERSION.SDK_INT >= 26}
 *   via {@link FoodVisionEngineFactory} so API 24-25 devices never load {@code com.google.mlkit.genai.*}.
 * - Enforces foreground-only execution and off-main-thread execution.
 * - Never recycles the caller's {@link Bitmap}.
 * - Never uses {@code catch (Throwable)}: explicitly catches {@link Exception} and {@link LinkageError}
 *   and logs the root cause before propagating structured {@link EngineFailureException}.
 */
@RequiresApi(Build.VERSION_CODES.O)
public final class GeminiNanoEngine implements FoodVisionEngine {

    private static final String TAG = "GeminiNanoEngine";
    private static final long STATUS_TIMEOUT_SECONDS = 5L;
    public static final long INFERENCE_TIMEOUT_SECONDS = 9L;

    public interface ForegroundChecker {
        boolean isInForeground();
    }

    @NonNull
    private final ForegroundChecker foregroundChecker;
    private final ExecutorService downloadExecutor = Executors.newSingleThreadExecutor();
    private final AtomicBoolean downloadInFlight = new AtomicBoolean(false);
    @Nullable
    private volatile GenerativeModelFutures modelFutures;
    @Nullable
    private volatile ListenableFuture<?> activeRequestFuture;
    @Nullable
    private volatile ListenableFuture<Void> activeDownloadFuture;

    public GeminiNanoEngine(@NonNull ForegroundChecker foregroundChecker) {
        this.foregroundChecker = foregroundChecker;
    }

    @NonNull
    private synchronized GenerativeModelFutures getOrCreateClient() {
        if (modelFutures == null) {
            modelFutures = GenerativeModelFutures.from(Generation.INSTANCE.getClient());
        }
        return modelFutures;
    }

    @NonNull
    @Override
    public EngineType getEngineType() {
        return EngineType.GEMINI_NANO;
    }

    @NonNull
    @Override
    public Availability checkAvailability() {
        try {
            GenerativeModelFutures client = getOrCreateClient();
            ListenableFuture<Integer> future = client.checkStatus();
            Integer rawStatus = future.get(STATUS_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            int code = rawStatus == null ? FeatureStatus.UNAVAILABLE : rawStatus;
            switch (code) {
                case FeatureStatus.AVAILABLE:
                    return Availability.AVAILABLE;
                case FeatureStatus.DOWNLOADABLE:
                    return Availability.DOWNLOADABLE;
                case FeatureStatus.DOWNLOADING:
                    return Availability.DOWNLOADING;
                case FeatureStatus.UNAVAILABLE:
                default:
                    return Availability.UNAVAILABLE;
            }
        } catch (TimeoutException e) {
            Log.w(TAG, "Gemini Nano checkStatus() timed out after " + STATUS_TIMEOUT_SECONDS + "s", e);
            return Availability.UNAVAILABLE;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            Log.w(TAG, "Gemini Nano checkStatus() interrupted", e);
            return Availability.UNAVAILABLE;
        } catch (ExecutionException e) {
            Log.w(TAG, "Gemini Nano checkStatus() failed: " + describeCause(e), e);
            return Availability.UNAVAILABLE;
        } catch (Exception e) {
            Log.w(TAG, "Gemini Nano checkStatus() unexpected exception: " + e.getMessage(), e);
            return Availability.UNAVAILABLE;
        } catch (LinkageError e) {
            Log.e(TAG, "Gemini Nano checkStatus() linkage error: " + e.getMessage(), e);
            return Availability.UNAVAILABLE;
        }
    }

    @Override
    public void downloadModel(@NonNull DownloadListener listener) {
        if (!downloadInFlight.compareAndSet(false, true)) {
            Log.w(TAG, "Ignoring duplicate Gemini Nano download request while download is active.");
            return;
        }
        downloadExecutor.execute(() -> {
            try {
                GenerativeModelFutures client = getOrCreateClient();
                ListenableFuture<Void> future = client.download(new DownloadCallback() {
                    @Override
                    public void onDownloadStarted(long bytesToDownload) {
                        listener.onStarted(bytesToDownload);
                    }

                    @Override
                    public void onDownloadProgress(long totalBytesDownloaded) {
                        listener.onProgress(totalBytesDownloaded);
                    }

                    @Override
                    public void onDownloadCompleted() {
                        listener.onCompleted();
                    }

                    @Override
                    public void onDownloadFailed(@NonNull GenAiException e) {
                        String reason = describeGenAiException(e);
                        Log.e(TAG, "Gemini Nano download callback failed: " + reason, e);
                        listener.onFailed(reason);
                    }
                });
                activeDownloadFuture = future;
                future.get();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                Log.w(TAG, "Gemini Nano download interrupted", e);
                listener.onFailed("Download cancelled.");
            } catch (ExecutionException e) {
                String details = describeCause(e);
                Log.e(TAG, "Gemini Nano download failed: " + details, e);
                listener.onFailed(details);
            } catch (Exception e) {
                String details = e.getClass().getSimpleName() + ": " + e.getMessage();
                Log.e(TAG, "Gemini Nano download exception: " + details, e);
                listener.onFailed(details);
            } catch (LinkageError e) {
                String details = e.getClass().getSimpleName() + ": " + e.getMessage();
                Log.e(TAG, "Gemini Nano download linkage error: " + details, e);
                listener.onFailed(details);
            } finally {
                activeDownloadFuture = null;
                downloadInFlight.set(false);
            }
        });
    }

    @NonNull
    @Override
    public EngineOutput analyze(
            @Nullable Bitmap bitmap,
            @Nullable OfflineFoodMatcher.ImageColorProfile colorProfile,
            @NonNull List<FoodCatalogItem> catalog,
            boolean english,
            boolean isRetry
    ) throws EngineFailureException {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            Log.e(TAG, "Gemini Nano inference attempted on the main thread; aborting.");
            throw new EngineFailureException(
                    FailureReason.ENGINE_ERROR,
                    "Gemini Nano inference must run off the main thread.");
        }
        if (!foregroundChecker.isInForeground()) {
            Log.w(TAG, "Skipping Gemini Nano inference because app is not in the foreground.");
            throw new EngineFailureException(
                    FailureReason.BACKGROUND_BLOCKED,
                    "App is not in foreground.");
        }
        if (bitmap == null || bitmap.isRecycled()) {
            throw new EngineFailureException(
                    FailureReason.ENGINE_ERROR,
                    "Bitmap is null or already recycled.");
        }

        String prompt = isRetry
                ? FoodVisionJsonValidator.buildRetryPrompt()
                : FoodVisionJsonValidator.buildPrimaryPrompt();

        ListenableFuture<GenerateContentResponse> future = null;
        try {
            GenerativeModelFutures client = getOrCreateClient();
            GenerateContentRequest.Builder builder = new GenerateContentRequest.Builder(
                    new ImagePart(bitmap),
                    new TextPart(prompt)
            );
            builder.setTemperature(0.1f);
            builder.setCandidateCount(1);
            builder.setMaxOutputTokens(FoodVisionJsonValidator.MAX_OUTPUT_TOKENS);

            future = client.generateContent(builder.build());
            activeRequestFuture = future;

            GenerateContentResponse response =
                    future.get(INFERENCE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            String rawText = extractFirstText(response);
            return EngineOutput.ofRawJson(rawText);
        } catch (TimeoutException e) {
            cancelFuture(future);
            Log.w(TAG, "Gemini Nano inference timed out after " + INFERENCE_TIMEOUT_SECONDS + "s", e);
            throw new EngineFailureException(
                    FailureReason.TIMEOUT,
                    "Inference timed out after " + INFERENCE_TIMEOUT_SECONDS + "s",
                    e);
        } catch (CancellationException e) {
            Log.w(TAG, "Gemini Nano inference cancelled", e);
            throw new EngineFailureException(FailureReason.CANCELLED, "Inference cancelled", e);
        } catch (InterruptedException e) {
            cancelFuture(future);
            Thread.currentThread().interrupt();
            Log.w(TAG, "Gemini Nano inference interrupted", e);
            throw new EngineFailureException(FailureReason.CANCELLED, "Inference interrupted", e);
        } catch (ExecutionException e) {
            throw mapExecutionException(e);
        } catch (Exception e) {
            Log.e(TAG, "Gemini Nano inference exception: " + e.getMessage(), e);
            throw new EngineFailureException(
                    FailureReason.ENGINE_ERROR,
                    e.getClass().getSimpleName() + ": " + e.getMessage(),
                    e);
        } catch (LinkageError e) {
            Log.e(TAG, "Gemini Nano inference linkage error: " + e.getMessage(), e);
            throw new EngineFailureException(
                    FailureReason.UNAVAILABLE,
                    e.getClass().getSimpleName() + ": " + e.getMessage(),
                    e);
        } finally {
            activeRequestFuture = null;
        }
    }

    @Override
    public void cancelActiveRequest() {
        cancelFuture(activeRequestFuture);
        activeRequestFuture = null;
    }

    @Override
    public void close() {
        cancelActiveRequest();
        cancelFuture(activeDownloadFuture);
        activeDownloadFuture = null;
        synchronized (this) {
            if (modelFutures != null) {
                try {
                    modelFutures.getGenerativeModel().close();
                } catch (Exception e) {
                    Log.w(TAG, "Error closing Gemini Nano GenerativeModel", e);
                } catch (LinkageError e) {
                    Log.w(TAG, "Linkage error closing Gemini Nano GenerativeModel", e);
                }
                modelFutures = null;
            }
        }
        downloadExecutor.shutdown();
    }

    private static void cancelFuture(@Nullable ListenableFuture<?> future) {
        if (future != null && !future.isDone()) {
            future.cancel(true);
        }
    }

    @NonNull
    private static String extractFirstText(@Nullable GenerateContentResponse response)
            throws EngineFailureException {
        if (response == null) {
            throw new EngineFailureException(FailureReason.ENGINE_ERROR, "Null GenerateContentResponse.");
        }
        List<Candidate> candidates = response.getCandidates();
        if (candidates == null || candidates.isEmpty()) {
            throw new EngineFailureException(FailureReason.ENGINE_ERROR, "No candidates in response.");
        }
        String text = candidates.get(0).getText();
        if (text == null || text.trim().isEmpty()) {
            throw new EngineFailureException(FailureReason.ENGINE_ERROR, "Empty text candidate.");
        }
        return text.trim();
    }

    @NonNull
    private static EngineFailureException mapExecutionException(@NonNull ExecutionException e) {
        Throwable cause = e.getCause();
        if (cause instanceof GenAiException) {
            GenAiException ge = (GenAiException) cause;
            String details = describeGenAiException(ge);
            int code = ge.getErrorCode();
            if (code == GenAiException.ErrorCode.CANCELLED) {
                Log.w(TAG, "Gemini Nano cancelled: " + details);
                return new EngineFailureException(FailureReason.CANCELLED, details, ge);
            }
            if (code == GenAiException.ErrorCode.BUSY) {
                Log.w(TAG, "Gemini Nano busy: " + details);
                return new EngineFailureException(FailureReason.BUSY, details, ge);
            }
            if (code == GenAiException.ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED) {
                Log.w(TAG, "Gemini Nano quota exceeded: " + details);
                return new EngineFailureException(FailureReason.QUOTA_EXCEEDED, details, ge);
            }
            if (code == GenAiException.ErrorCode.BACKGROUND_USE_BLOCKED) {
                Log.w(TAG, "Gemini Nano background blocked: " + details);
                return new EngineFailureException(FailureReason.BACKGROUND_BLOCKED, details, ge);
            }
            if (code == GenAiException.ErrorCode.NOT_AVAILABLE
                    || code == GenAiException.ErrorCode.NOT_SUPPORTED
                    || code == GenAiException.ErrorCode.FEATURE_NOT_FOUND
                    || code == GenAiException.ErrorCode.AICORE_INCOMPATIBLE
                    || code == GenAiException.ErrorCode.NEEDS_SYSTEM_UPDATE) {
                Log.w(TAG, "Gemini Nano unavailable: " + details);
                return new EngineFailureException(FailureReason.UNAVAILABLE, details, ge);
            }
            Log.e(TAG, "Gemini Nano GenAiException: " + details, ge);
            return new EngineFailureException(FailureReason.ENGINE_ERROR, details, ge);
        }
        String details = describeCause(e);
        Log.e(TAG, "Gemini Nano ExecutionException: " + details, e);
        return new EngineFailureException(FailureReason.ENGINE_ERROR, details, cause);
    }

    @NonNull
    private static String describeCause(@NonNull ExecutionException e) {
        Throwable cause = e.getCause();
        if (cause instanceof GenAiException) {
            return describeGenAiException((GenAiException) cause);
        }
        if (cause != null) {
            return cause.getClass().getSimpleName() + ": " + cause.getMessage();
        }
        return e.getClass().getSimpleName() + ": " + e.getMessage();
    }

    @NonNull
    private static String describeGenAiException(@NonNull GenAiException ge) {
        return "GenAiException[code=" + ge.getErrorCode()
                + ", aiCoreCode=" + ge.getAiCoreErrorCode()
                + ", retryDelay=" + ge.getRetryDelay()
                + "]: " + ge.getMessage();
    }
}
