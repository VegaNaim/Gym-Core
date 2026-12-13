package com.gymcore.app.nutrition;

import android.graphics.Bitmap;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Abstraction for local on-device food vision engines.
 * Implementations:
 * - {@link GeminiNanoEngine}: ML Kit GenAI Prompt API (API 26+, AICore) returning strict compact JSON.
 * - {@link LabelingEngine}: ML Kit Image Labeling + HSV color profiling fallback (API 24+).
 */
public interface FoodVisionEngine {

    enum EngineType {
        GEMINI_NANO,
        LABELING_HSV
    }

    enum Availability {
        AVAILABLE,
        DOWNLOADABLE,
        DOWNLOADING,
        UNAVAILABLE
    }

    enum FailureReason {
        TIMEOUT,
        QUOTA_EXCEEDED,
        BUSY,
        BACKGROUND_BLOCKED,
        UNAVAILABLE,
        CANCELLED,
        ENGINE_ERROR
    }

    interface DownloadListener {
        void onStarted(long totalBytes);

        void onProgress(long downloadedBytes);

        void onCompleted();

        void onFailed(@NonNull String reason);
    }

    @NonNull
    EngineType getEngineType();

    @NonNull
    Availability checkAvailability();

    default void downloadModel(@NonNull DownloadListener listener) {
        listener.onFailed("Model download not supported by this engine.");
    }

    /**
     * Executes on-device inference off the main thread.
     * Callers retain ownership of {@code bitmap} and must NOT recycle it until this call returns.
     */
    @NonNull
    EngineOutput analyze(
            @Nullable Bitmap bitmap,
            @Nullable OfflineFoodMatcher.ImageColorProfile colorProfile,
            @NonNull List<FoodCatalogItem> catalog,
            boolean english,
            boolean isRetry
    ) throws EngineFailureException;

    void cancelActiveRequest();

    void close();

    /**
     * Union output returned by a {@link FoodVisionEngine}:
     * - GeminiNanoEngine returns raw compact JSON text for strict validation + catalog resolution.
     * - LabelingEngine returns a direct {@link FoodAnalysisResult} built from ML Kit labels + HSV.
     */
    final class EngineOutput {
        @Nullable
        public final String rawJson;
        @Nullable
        public final FoodAnalysisResult directResult;

        private EngineOutput(@Nullable String rawJson, @Nullable FoodAnalysisResult directResult) {
            this.rawJson = rawJson;
            this.directResult = directResult;
        }

        @NonNull
        public static EngineOutput ofRawJson(@NonNull String rawJson) {
            return new EngineOutput(rawJson, null);
        }

        @NonNull
        public static EngineOutput ofDirectResult(@NonNull FoodAnalysisResult result) {
            return new EngineOutput(null, result);
        }
    }

    final class VisionItem {
        @NonNull
        public final String name;
        @NonNull
        public final List<String> searchTerms;
        public final int estimatedGrams;
        public final double confidence;

        public VisionItem(@NonNull String name, @NonNull List<String> searchTerms,
                          int estimatedGrams, double confidence) {
            this.name = name;
            this.searchTerms = Collections.unmodifiableList(new ArrayList<>(searchTerms));
            this.estimatedGrams = estimatedGrams;
            this.confidence = confidence;
        }
    }

    final class ParsedVisionResponse {
        public final boolean isFood;
        @NonNull
        public final List<VisionItem> items;

        public ParsedVisionResponse(boolean isFood, @NonNull List<VisionItem> items) {
            this.isFood = isFood;
            this.items = Collections.unmodifiableList(new ArrayList<>(items));
        }
    }

    final class EngineFailureException extends Exception {
        @NonNull
        public final FailureReason reason;

        public EngineFailureException(@NonNull FailureReason reason, @NonNull String message) {
            super(message);
            this.reason = reason;
        }

        public EngineFailureException(@NonNull FailureReason reason, @NonNull String message,
                                      @Nullable Throwable cause) {
            super(message, cause);
            this.reason = reason;
        }
    }
}
