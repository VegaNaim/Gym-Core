package com.gymcore.app.nutrition;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 100% on-device food photo analyzer (no internet, no API keys, no invented macros).
 *
 * Delegates every scan to {@link FoodVisionRouter} which selects {@link GeminiNanoEngine}
 * when available via AICore (API 26+) and falls back transparently to {@link LabelingEngine}
 * (ML Kit Image Labeling + HSV color profiling, API 24+).
 *
 * Lifecycle guarantees:
 * - Only one active analysis runs at a time; double taps are safely ignored/rejected.
 * - {@link Bitmap} is NEVER recycled while either primary or fallback inference is executing;
 *   it is recycled strictly in {@code finally} after the full chain finishes.
 * - {@link #cancelActiveAnalysis()} cancels in-flight futures and suppresses stale callbacks.
 */
public final class FoodPhotoAnalyzer {
    private static final String TAG = "FoodPhotoAnalyzer";
    public static final int MAX_IMAGE_DIMENSION = 1024;
    public static final float MIN_FOOD_LABEL_CONFIDENCE = OfflineFoodMatcher.FOOD_LABEL_MIN_CONFIDENCE;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final ExecutorService statusExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicBoolean foregroundFlag = new AtomicBoolean(true);
    private final AtomicBoolean busyFlag = new AtomicBoolean(false);
    private final AtomicBoolean closedFlag = new AtomicBoolean(false);
    private final AtomicInteger activeGeneration = new AtomicInteger(0);

    @Nullable
    private volatile FoodVisionRouter router;

    public interface Callback {
        void onSuccess(@NonNull FoodAnalysisResult result);

        void onError(@NonNull FoodAnalysisResult.FoodAnalysisException error);
    }

    public interface AvailabilityCallback {
        void onAvailability(@NonNull FoodVisionEngine.Availability availability);
    }

    public void setForegroundActive(boolean inForeground) {
        foregroundFlag.set(inForeground);
    }

    public boolean isBusy() {
        return busyFlag.get();
    }

    @NonNull
    private synchronized FoodVisionRouter getOrCreateRouter(@NonNull Context appContext) {
        if (router == null) {
            FoodVisionEngine primary = FoodVisionEngineFactory.createGeminiNanoEngineOrNull(
                    appContext, foregroundFlag);
            FoodVisionEngine fallback = FoodVisionEngineFactory.createLabelingEngine();
            router = new FoodVisionRouter(primary, fallback);
        }
        return router;
    }

    public void checkNanoAvailability(@NonNull Context context,
                                      @NonNull AvailabilityCallback callback) {
        if (closedFlag.get()) {
            return;
        }
        Context appContext = context.getApplicationContext();
        statusExecutor.execute(() -> {
            if (closedFlag.get()) {
                return;
            }
            FoodVisionEngine.Availability availability = FoodVisionEngine.Availability.UNAVAILABLE;
            try {
                availability = getOrCreateRouter(appContext).checkPrimaryAvailability();
            } catch (Exception e) {
                Log.w(TAG, "checkNanoAvailability failed: " + e.getMessage(), e);
            } catch (LinkageError e) {
                Log.e(TAG, "checkNanoAvailability linkage error: " + e.getMessage(), e);
            }
            final FoodVisionEngine.Availability finalStatus = availability;
            mainHandler.post(() -> {
                if (!closedFlag.get()) {
                    callback.onAvailability(finalStatus);
                }
            });
        });
    }

    public void downloadNanoModel(@NonNull Context context,
                                  @NonNull FoodVisionEngine.DownloadListener listener) {
        if (closedFlag.get()) {
            return;
        }
        Context appContext = context.getApplicationContext();
        FoodVisionEngine.DownloadListener mainThreadListener = new FoodVisionEngine.DownloadListener() {
            @Override
            public void onStarted(long totalBytes) {
                mainHandler.post(() -> {
                    if (!closedFlag.get()) {
                        listener.onStarted(totalBytes);
                    }
                });
            }

            @Override
            public void onProgress(long downloadedBytes) {
                mainHandler.post(() -> {
                    if (!closedFlag.get()) {
                        listener.onProgress(downloadedBytes);
                    }
                });
            }

            @Override
            public void onCompleted() {
                mainHandler.post(() -> {
                    if (!closedFlag.get()) {
                        listener.onCompleted();
                    }
                });
            }

            @Override
            public void onFailed(@NonNull String reason) {
                mainHandler.post(() -> {
                    if (!closedFlag.get()) {
                        listener.onFailed(reason);
                    }
                });
            }
        };
        getOrCreateRouter(appContext).downloadPrimaryModel(mainThreadListener);
    }

    public void analyzePhoto(@NonNull Context context, @NonNull Uri imageUri,
                             boolean english, @NonNull Callback callback) {
        if (closedFlag.get()) {
            return;
        }
        if (!busyFlag.compareAndSet(false, true)) {
            Log.w(TAG, "Ignoring concurrent analyzePhoto call while an analysis is active.");
            return;
        }
        final int requestGen = activeGeneration.incrementAndGet();
        final Context appContext = context.getApplicationContext();

        executor.execute(() -> {
            Bitmap bitmap = null;
            try {
                if (isStaleOrClosed(requestGen)) {
                    return;
                }
                bitmap = decodeScaledBitmap(appContext, imageUri);
                if (isStaleOrClosed(requestGen)) {
                    return;
                }

                // Extract central HSV color profile once; bitmap stays alive through primary + fallback
                OfflineFoodMatcher.ImageColorProfile colorProfile =
                        analyzeCentralColorProfile(bitmap);

                List<FoodCatalogItem> catalog = OfflineFoodMatcher.loadCatalog(appContext);
                if (catalog.isEmpty()) {
                    throw new FoodAnalysisResult.FoodAnalysisException(
                            FoodAnalysisResult.ErrorType.CATALOG_UNAVAILABLE,
                            "Offline nutrition catalog unavailable.");
                }

                FoodVisionRouter activeRouter = getOrCreateRouter(appContext);
                FoodAnalysisResult result = activeRouter.analyze(
                        bitmap, colorProfile, catalog, english);

                if (!isStaleOrClosed(requestGen)) {
                    postSuccess(requestGen, callback, result);
                }
            } catch (FoodAnalysisResult.FoodAnalysisException exception) {
                if (exception.errorType != FoodAnalysisResult.ErrorType.CANCELLED
                        && !isStaleOrClosed(requestGen)) {
                    postError(requestGen, callback, exception);
                }
            } catch (Exception exception) {
                Log.e(TAG, "Unexpected photo analysis error: " + exception.getMessage(), exception);
                if (!isStaleOrClosed(requestGen)) {
                    postError(requestGen, callback, new FoodAnalysisResult.FoodAnalysisException(
                            FoodAnalysisResult.ErrorType.IMAGE_ERROR,
                            exception.getMessage() == null ? "Image error" : exception.getMessage(),
                            exception));
                }
            } catch (LinkageError error) {
                Log.e(TAG, "Linkage error during photo analysis: " + error.getMessage(), error);
                if (!isStaleOrClosed(requestGen)) {
                    postError(requestGen, callback, new FoodAnalysisResult.FoodAnalysisException(
                            FoodAnalysisResult.ErrorType.SERVER_ERROR,
                            error.getClass().getSimpleName() + ": " + error.getMessage(),
                            error));
                }
            } finally {
                // Recycle ONLY after both GeminiNanoEngine and any LabelingEngine fallback finished
                if (bitmap != null && !bitmap.isRecycled()) {
                    bitmap.recycle();
                }
                busyFlag.set(false);
            }
        });
    }

    public void cancelActiveAnalysis() {
        activeGeneration.incrementAndGet();
        FoodVisionRouter current = router;
        if (current != null) {
            current.cancelActiveRequest();
        }
    }

    public void close() {
        closedFlag.set(true);
        foregroundFlag.set(false);
        cancelActiveAnalysis();
        FoodVisionRouter current = router;
        if (current != null) {
            current.close();
            router = null;
        }
        executor.shutdown();
        statusExecutor.shutdown();
    }

    private boolean isStaleOrClosed(int requestGen) {
        return closedFlag.get() || activeGeneration.get() != requestGen;
    }

    @NonNull
    public static OfflineFoodMatcher.ImageColorProfile analyzeCentralColorProfile(
            @NonNull Bitmap bitmap) {
        return OfflineFoodMatcher.ImageColorProfile.extractFromBitmap(bitmap);
    }

    @NonNull
    private Bitmap decodeScaledBitmap(@NonNull Context context, @NonNull Uri imageUri)
            throws FoodAnalysisResult.FoodAnalysisException {
        Bitmap decoded = null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream stream = context.getContentResolver().openInputStream(imageUri)) {
                if (stream == null) {
                    throw new FoodAnalysisResult.FoodAnalysisException(
                            FoodAnalysisResult.ErrorType.IMAGE_ERROR, "Could not open image stream.");
                }
                BitmapFactory.decodeStream(stream, null, bounds);
            }

            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                throw new FoodAnalysisResult.FoodAnalysisException(
                        FoodAnalysisResult.ErrorType.IMAGE_ERROR, "Invalid image dimensions.");
            }

            BitmapFactory.Options decodeOpts = new BitmapFactory.Options();
            decodeOpts.inSampleSize = calculateInSampleSize(
                    bounds.outWidth, bounds.outHeight, MAX_IMAGE_DIMENSION);

            try (InputStream stream = context.getContentResolver().openInputStream(imageUri)) {
                if (stream == null) {
                    throw new FoodAnalysisResult.FoodAnalysisException(
                            FoodAnalysisResult.ErrorType.IMAGE_ERROR, "Could not open image stream.");
                }
                decoded = BitmapFactory.decodeStream(stream, null, decodeOpts);
            }
            if (decoded == null) {
                throw new FoodAnalysisResult.FoodAnalysisException(
                        FoodAnalysisResult.ErrorType.IMAGE_ERROR, "Could not decode image.");
            }

            int width = decoded.getWidth();
            int height = decoded.getHeight();
            int maxDim = Math.max(width, height);
            if (maxDim > MAX_IMAGE_DIMENSION) {
                float scale = (float) MAX_IMAGE_DIMENSION / (float) maxDim;
                int targetW = Math.max(1, Math.round(width * scale));
                int targetH = Math.max(1, Math.round(height * scale));
                Bitmap scaled = Bitmap.createScaledBitmap(decoded, targetW, targetH, true);
                if (scaled != decoded && !decoded.isRecycled()) {
                    decoded.recycle();
                }
                return scaled;
            }
            return decoded;
        } catch (FoodAnalysisResult.FoodAnalysisException exception) {
            if (decoded != null && !decoded.isRecycled()) {
                decoded.recycle();
            }
            throw exception;
        } catch (IOException | SecurityException exception) {
            if (decoded != null && !decoded.isRecycled()) {
                decoded.recycle();
            }
            throw new FoodAnalysisResult.FoodAnalysisException(
                    FoodAnalysisResult.ErrorType.IMAGE_ERROR, exception.getMessage(), exception);
        }
    }

    static int calculateInSampleSize(int rawWidth, int rawHeight, int maxDim) {
        int sampleSize = 1;
        int maxSide = Math.max(rawWidth, rawHeight);
        while (maxSide / (sampleSize * 2) >= maxDim) {
            sampleSize *= 2;
        }
        return sampleSize;
    }

    private void postSuccess(int requestGen, @NonNull Callback callback,
                             @NonNull FoodAnalysisResult result) {
        mainHandler.post(() -> {
            if (!isStaleOrClosed(requestGen)) {
                callback.onSuccess(result);
            }
        });
    }

    private void postError(int requestGen, @NonNull Callback callback,
                           @NonNull FoodAnalysisResult.FoodAnalysisException error) {
        mainHandler.post(() -> {
            if (!isStaleOrClosed(requestGen)) {
                callback.onError(error);
            }
        });
    }
}
