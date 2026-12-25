package com.gymcore.app.nutrition;

import android.os.Build;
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
import com.google.mlkit.genai.prompt.TextPart;
import com.google.mlkit.genai.prompt.java.GenerativeModelFutures;

import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Isolated API 26+ diagnostic probe for ML Kit GenAI Prompt API (Gemini Nano via AICore).
 * Only referenced behind {@code Build.VERSION.SDK_INT >= Build.VERSION_CODES.O} so API 24-25
 * devices never load or verify {@code com.google.mlkit.genai.*} classes.
 */
@RequiresApi(Build.VERSION_CODES.O)
public final class GeminiNanoDiagnosticProbe {

    private static final String TAG = "GeminiNanoDiagProbe";
    private static final long STATUS_TIMEOUT_SECONDS = 10L;
    private static final long INFERENCE_TIMEOUT_SECONDS = 10L;
    private static final int TEST_MAX_OUTPUT_TOKENS = 256;

    public static final class StatusSnapshot {
        public final int rawStatusCode;
        @NonNull
        public final String statusName;
        @Nullable
        public final String baseModelName;
        @Nullable
        public final Integer tokenLimit;
        @Nullable
        public final String errorSummary;

        public StatusSnapshot(int rawStatusCode, @NonNull String statusName,
                              @Nullable String baseModelName, @Nullable Integer tokenLimit,
                              @Nullable String errorSummary) {
            this.rawStatusCode = rawStatusCode;
            this.statusName = statusName;
            this.baseModelName = baseModelName;
            this.tokenLimit = tokenLimit;
            this.errorSummary = errorSummary;
        }
    }

    public interface StatusListener {
        void onResult(@NonNull StatusSnapshot snapshot);
    }

    public interface DownloadProgressListener {
        void onStarted(long bytesToDownload);

        void onProgress(long totalBytesDownloaded);

        void onCompleted();

        void onFailed(@NonNull String errorMessage);
    }

    public interface InferenceListener {
        void onSuccess(@NonNull String outputText, long latencyMs);

        void onFailure(@NonNull String errorMessage);
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final AtomicBoolean busy = new AtomicBoolean(false);
    @Nullable
    private volatile GenerativeModelFutures modelFutures;
    @Nullable
    private volatile ListenableFuture<?> activeFuture;

    @NonNull
    private synchronized GenerativeModelFutures getOrCreateClient() {
        if (modelFutures == null) {
            modelFutures = GenerativeModelFutures.from(Generation.INSTANCE.getClient());
        }
        return modelFutures;
    }

    public boolean isBusy() {
        return busy.get();
    }

    public void checkStatus(@NonNull StatusListener listener) {
        if (!busy.compareAndSet(false, true)) {
            Log.w(TAG, "Ignoring concurrent checkStatus() request while probe is busy.");
            return;
        }
        executor.execute(() -> {
            try {
                GenerativeModelFutures client = getOrCreateClient();
                ListenableFuture<Integer> statusFuture = client.checkStatus();
                activeFuture = statusFuture;
                Integer rawStatus = statusFuture.get(STATUS_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                int code = rawStatus == null ? FeatureStatus.UNAVAILABLE : rawStatus;
                String statusName = statusNameOf(code);

                String modelName = null;
                Integer tokenLimit = null;
                if (code == FeatureStatus.AVAILABLE) {
                    modelName = fetchOptionalModelName(client);
                    tokenLimit = fetchOptionalTokenLimit(client);
                }
                listener.onResult(new StatusSnapshot(code, statusName, modelName, tokenLimit, null));
            } catch (TimeoutException e) {
                cancelActiveFuture();
                Log.w(TAG, "checkStatus() timed out after " + STATUS_TIMEOUT_SECONDS + "s", e);
                listener.onResult(new StatusSnapshot(
                        -1, "TIMEOUT", null, null,
                        "Timeout (" + STATUS_TIMEOUT_SECONDS + "s): " + e.getMessage()));
            } catch (InterruptedException e) {
                cancelActiveFuture();
                Thread.currentThread().interrupt();
                Log.w(TAG, "checkStatus() interrupted", e);
                listener.onResult(new StatusSnapshot(-1, "INTERRUPTED", null, null, e.getMessage()));
            } catch (ExecutionException e) {
                String details = describeException(e.getCause() instanceof Exception
                        ? (Exception) e.getCause() : e);
                Log.e(TAG, "checkStatus() failed: " + details, e);
                listener.onResult(new StatusSnapshot(-1, "ERROR", null, null, details));
            } catch (Exception e) {
                String details = describeException(e);
                Log.e(TAG, "checkStatus() unexpected exception: " + details, e);
                listener.onResult(new StatusSnapshot(-1, "ERROR", null, null, details));
            } catch (LinkageError e) {
                String details = e.getClass().getSimpleName() + ": " + e.getMessage();
                Log.e(TAG, "checkStatus() linkage error: " + details, e);
                listener.onResult(new StatusSnapshot(-1, "LINKAGE_ERROR", null, null, details));
            } finally {
                activeFuture = null;
                busy.set(false);
            }
        });
    }

    public void downloadModel(@NonNull DownloadProgressListener listener) {
        if (!busy.compareAndSet(false, true)) {
            Log.w(TAG, "Ignoring concurrent downloadModel() request while probe is busy.");
            return;
        }
        executor.execute(() -> {
            try {
                GenerativeModelFutures client = getOrCreateClient();
                ListenableFuture<Void> downloadFuture = client.download(new DownloadCallback() {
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
                        String details = describeException(e);
                        Log.e(TAG, "Model download callback failed: " + details, e);
                        listener.onFailed(details);
                    }
                });
                activeFuture = downloadFuture;
                downloadFuture.get();
            } catch (InterruptedException e) {
                cancelActiveFuture();
                Thread.currentThread().interrupt();
                Log.w(TAG, "Model download interrupted", e);
                listener.onFailed("Download cancelled.");
            } catch (ExecutionException e) {
                String details = describeException(e.getCause() instanceof Exception
                        ? (Exception) e.getCause() : e);
                Log.e(TAG, "Model download future failed: " + details, e);
                listener.onFailed(details);
            } catch (Exception e) {
                String details = describeException(e);
                Log.e(TAG, "Model download exception: " + details, e);
                listener.onFailed(details);
            } catch (LinkageError e) {
                String details = e.getClass().getSimpleName() + ": " + e.getMessage();
                Log.e(TAG, "Model download linkage error: " + details, e);
                listener.onFailed(details);
            } finally {
                activeFuture = null;
                busy.set(false);
            }
        });
    }

    public void runTestInference(@NonNull InferenceListener listener) {
        if (!busy.compareAndSet(false, true)) {
            Log.w(TAG, "Ignoring concurrent runTestInference() request while probe is busy.");
            return;
        }
        executor.execute(() -> {
            long startMs = System.currentTimeMillis();
            try {
                GenerativeModelFutures client = getOrCreateClient();
                GenerateContentRequest.Builder builder = new GenerateContentRequest.Builder(
                        new TextPart("Reply ONLY with compact JSON: {\"ok\":true,\"lang\":\"es\"}"));
                builder.setTemperature(0.1f);
                builder.setCandidateCount(1);
                builder.setMaxOutputTokens(TEST_MAX_OUTPUT_TOKENS);

                ListenableFuture<GenerateContentResponse> future =
                        client.generateContent(builder.build());
                activeFuture = future;
                GenerateContentResponse response =
                        future.get(INFERENCE_TIMEOUT_SECONDS, TimeUnit.SECONDS);

                long elapsedMs = System.currentTimeMillis() - startMs;
                String text = extractFirstText(response);
                listener.onSuccess(text, elapsedMs);
            } catch (TimeoutException e) {
                cancelActiveFuture();
                Log.w(TAG, "Test inference timed out after " + INFERENCE_TIMEOUT_SECONDS + "s", e);
                listener.onFailure("Timeout (" + INFERENCE_TIMEOUT_SECONDS + "s)");
            } catch (InterruptedException e) {
                cancelActiveFuture();
                Thread.currentThread().interrupt();
                Log.w(TAG, "Test inference interrupted", e);
                listener.onFailure("Cancelled");
            } catch (ExecutionException e) {
                String details = describeException(e.getCause() instanceof Exception
                        ? (Exception) e.getCause() : e);
                Log.e(TAG, "Test inference failed: " + details, e);
                listener.onFailure(details);
            } catch (Exception e) {
                String details = describeException(e);
                Log.e(TAG, "Test inference exception: " + details, e);
                listener.onFailure(details);
            } catch (LinkageError e) {
                String details = e.getClass().getSimpleName() + ": " + e.getMessage();
                Log.e(TAG, "Test inference linkage error: " + details, e);
                listener.onFailure(details);
            } finally {
                activeFuture = null;
                busy.set(false);
            }
        });
    }

    public void cancelAndClose() {
        cancelActiveFuture();
        executor.execute(() -> {
            synchronized (GeminiNanoDiagnosticProbe.this) {
                if (modelFutures != null) {
                    try {
                        modelFutures.getGenerativeModel().close();
                    } catch (Exception e) {
                        Log.w(TAG, "Failed closing GenerativeModel", e);
                    } catch (LinkageError e) {
                        Log.w(TAG, "Linkage error closing GenerativeModel", e);
                    }
                    modelFutures = null;
                }
            }
        });
        executor.shutdown();
    }

    private void cancelActiveFuture() {
        ListenableFuture<?> current = activeFuture;
        if (current != null && !current.isDone()) {
            current.cancel(true);
        }
    }

    @Nullable
    private String fetchOptionalModelName(@NonNull GenerativeModelFutures client) {
        try {
            return client.getBaseModelName().get(4L, TimeUnit.SECONDS);
        } catch (Exception e) {
            Log.w(TAG, "getBaseModelName() unavailable: " + e.getMessage());
            return null;
        } catch (LinkageError e) {
            Log.w(TAG, "getBaseModelName() linkage error: " + e.getMessage());
            return null;
        }
    }

    @Nullable
    private Integer fetchOptionalTokenLimit(@NonNull GenerativeModelFutures client) {
        try {
            return client.getTokenLimit().get(4L, TimeUnit.SECONDS);
        } catch (Exception e) {
            Log.w(TAG, "getTokenLimit() unavailable: " + e.getMessage());
            return null;
        } catch (LinkageError e) {
            Log.w(TAG, "getTokenLimit() linkage error: " + e.getMessage());
            return null;
        }
    }

    @NonNull
    private static String extractFirstText(@Nullable GenerateContentResponse response) {
        if (response == null) {
            return "(empty response)";
        }
        List<Candidate> candidates = response.getCandidates();
        if (candidates == null || candidates.isEmpty()) {
            return "(no candidates)";
        }
        String text = candidates.get(0).getText();
        return text == null ? "(null text)" : text.trim();
    }

    @NonNull
    public static String statusNameOf(int featureStatus) {
        switch (featureStatus) {
            case FeatureStatus.UNAVAILABLE:
                return "UNAVAILABLE";
            case FeatureStatus.DOWNLOADABLE:
                return "DOWNLOADABLE";
            case FeatureStatus.DOWNLOADING:
                return "DOWNLOADING";
            case FeatureStatus.AVAILABLE:
                return "AVAILABLE";
            default:
                return "UNKNOWN(" + featureStatus + ")";
        }
    }

    @NonNull
    private static String describeException(@NonNull Exception e) {
        if (e instanceof GenAiException) {
            GenAiException ge = (GenAiException) e;
            return "GenAiException[code=" + ge.getErrorCode()
                    + " (" + errorCodeNameOf(ge.getErrorCode()) + ")"
                    + ", aiCoreCode=" + ge.getAiCoreErrorCode()
                    + ", retryDelay=" + ge.getRetryDelay()
                    + "]: " + ge.getMessage();
        }
        return e.getClass().getSimpleName() + ": " + e.getMessage();
    }

    @NonNull
    private static String errorCodeNameOf(int code) {
        switch (code) {
            case GenAiException.ErrorCode.REQUEST_PROCESSING_ERROR: return "REQUEST_PROCESSING_ERROR";
            case GenAiException.ErrorCode.CANCELLED: return "CANCELLED";
            case GenAiException.ErrorCode.NOT_AVAILABLE: return "NOT_AVAILABLE";
            case GenAiException.ErrorCode.BUSY: return "BUSY";
            case GenAiException.ErrorCode.RESPONSE_PROCESSING_ERROR: return "RESPONSE_PROCESSING_ERROR";
            case GenAiException.ErrorCode.REQUEST_TOO_LARGE: return "REQUEST_TOO_LARGE";
            case GenAiException.ErrorCode.REQUEST_TOO_SMALL: return "REQUEST_TOO_SMALL";
            case GenAiException.ErrorCode.RESPONSE_GENERATION_ERROR: return "RESPONSE_GENERATION_ERROR";
            case GenAiException.ErrorCode.NOT_SUPPORTED: return "NOT_SUPPORTED";
            case GenAiException.ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED: return "PER_APP_BATTERY_USE_QUOTA_EXCEEDED";
            case GenAiException.ErrorCode.BACKGROUND_USE_BLOCKED: return "BACKGROUND_USE_BLOCKED";
            case GenAiException.ErrorCode.NOT_ENOUGH_DISK_SPACE: return "NOT_ENOUGH_DISK_SPACE";
            case GenAiException.ErrorCode.NEEDS_SYSTEM_UPDATE: return "NEEDS_SYSTEM_UPDATE";
            case GenAiException.ErrorCode.FEATURE_NOT_FOUND: return "FEATURE_NOT_FOUND";
            case GenAiException.ErrorCode.AICORE_INCOMPATIBLE: return "AICORE_INCOMPATIBLE";
            case GenAiException.ErrorCode.INVALID_INPUT_IMAGE: return "INVALID_INPUT_IMAGE";
            default: return "UNKNOWN";
        }
    }
}
