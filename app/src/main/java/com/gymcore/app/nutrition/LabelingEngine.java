package com.gymcore.app.nutrition;

import android.graphics.Bitmap;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.label.ImageLabel;
import com.google.mlkit.vision.label.ImageLabeler;
import com.google.mlkit.vision.label.ImageLabeling;
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Reliable API 24+ offline food vision fallback engine powered by bundled ML Kit Image Labeling
 * combined with central HSV color profiling and strict food-confidence gating against
 * {@code foods_nutrition_db.json}.
 *
 * Guarantees:
 * - Zero internet access and zero API keys.
 * - Never invents macros: returns {@code isUncertain = true} with zeroed macros when visual labels
 *   do not meet the strict food confidence threshold.
 * - Never recycles the caller's {@link Bitmap}.
 */
public final class LabelingEngine implements FoodVisionEngine {

    private static final String TAG = "LabelingEngine";
    private static final float MLKIT_MIN_CONFIDENCE = 0.45f;
    private static final long MLKIT_TIMEOUT_SECONDS = 8L;

    private final AtomicBoolean cancelled = new AtomicBoolean(false);

    @NonNull
    @Override
    public EngineType getEngineType() {
        return EngineType.LABELING_HSV;
    }

    @NonNull
    @Override
    public Availability checkAvailability() {
        return Availability.AVAILABLE;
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
        cancelled.set(false);
        if (bitmap == null || bitmap.isRecycled()) {
            throw new EngineFailureException(
                    FailureReason.ENGINE_ERROR,
                    "Bitmap is null or already recycled.");
        }
        if (cancelled.get()) {
            throw new EngineFailureException(FailureReason.CANCELLED, "Labeling cancelled.");
        }

        OfflineFoodMatcher.ImageColorProfile effectiveProfile = colorProfile != null
                ? colorProfile
                : OfflineFoodMatcher.ImageColorProfile.extractFromBitmap(bitmap);

        List<OfflineFoodMatcher.VisualLabel> visualLabels = runOnDeviceLabeling(bitmap);
        if (cancelled.get()) {
            throw new EngineFailureException(FailureReason.CANCELLED, "Labeling cancelled.");
        }

        FoodAnalysisResult result = OfflineFoodMatcher.analyzeVisualLabels(
                catalog, visualLabels, effectiveProfile, english);
        return EngineOutput.ofDirectResult(result);
    }

    @NonNull
    private List<OfflineFoodMatcher.VisualLabel> runOnDeviceLabeling(@NonNull Bitmap bitmap) {
        List<OfflineFoodMatcher.VisualLabel> results = new ArrayList<>();
        ImageLabeler labeler = null;
        try {
            ImageLabelerOptions options = new ImageLabelerOptions.Builder()
                    .setConfidenceThreshold(MLKIT_MIN_CONFIDENCE)
                    .build();
            labeler = ImageLabeling.getClient(options);
            InputImage inputImage = InputImage.fromBitmap(bitmap, 0);
            List<ImageLabel> labels = Tasks.await(
                    labeler.process(inputImage), MLKIT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (labels != null) {
                for (ImageLabel label : labels) {
                    if (label != null && label.getText() != null && !label.getText().trim().isEmpty()) {
                        results.add(new OfflineFoodMatcher.VisualLabel(
                                label.getText().trim(), label.getConfidence()));
                    }
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            Log.w(TAG, "ML Kit image labeling interrupted", e);
        } catch (Exception e) {
            Log.w(TAG, "ML Kit image labeling failed; returning empty labels so confidence gate triggers: "
                    + e.getMessage(), e);
        } catch (LinkageError e) {
            Log.e(TAG, "ML Kit image labeling linkage error: " + e.getMessage(), e);
        } finally {
            if (labeler != null) {
                try {
                    labeler.close();
                } catch (Exception e) {
                    Log.w(TAG, "Failed closing ImageLabeler", e);
                } catch (LinkageError e) {
                    Log.w(TAG, "Linkage error closing ImageLabeler", e);
                }
            }
        }
        return results;
    }

    @Override
    public void cancelActiveRequest() {
        cancelled.set(true);
    }

    @Override
    public void close() {
        cancelled.set(true);
    }
}
