package com.gymcore.app.util;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.gymcore.app.models.ExerciseGuide;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Universal exercise media resolver for optional high-definition animations stored under
 * {@code app/src/main/assets/exercises_media/}.
 *
 * Strict priority order:
 * 1. {@code <motionType>.webp} / {@code <id>.webp} — High-res animated WebP ({@link MediaFormat#ANIMATED_WEBP})
 * 2. {@code <motionType>.gif} / {@code <id>.gif} — High-res animated GIF ({@link MediaFormat#ANIMATED_GIF})
 * 3. {@code <motionType>.json} / {@code <id>.json} — Optional native vector Lottie ({@link MediaFormat#LOTTIE_JSON})
 *
 * Matching is case-insensitive while preserving the exact asset filename for {@code AssetManager}.
 */
public final class ExerciseMediaLoader {

    public static final String ASSETS_DIR = "exercises_media";
    private static final String ASSET_URI_PREFIX = "file:///android_asset/" + ASSETS_DIR + "/";

    @Nullable
    private static volatile Map<String, String> cachedAssetFilesByLower;

    private ExerciseMediaLoader() {
    }

    public enum MediaFormat {
        LOTTIE_JSON,
        ANIMATED_WEBP,
        ANIMATED_GIF
    }

    public static final class ResolvedMedia {
        @NonNull
        public final String fileName;
        @NonNull
        public final String assetRelativePath;
        @NonNull
        public final String assetUri;
        @NonNull
        public final MediaFormat format;
        public final boolean isWebp;

        ResolvedMedia(@NonNull String fileName, @NonNull MediaFormat format) {
            this.fileName = fileName;
            this.assetRelativePath = ASSETS_DIR + "/" + fileName;
            this.assetUri = ASSET_URI_PREFIX + fileName;
            this.format = format;
            this.isWebp = format == MediaFormat.ANIMATED_WEBP;
        }
    }

    @NonNull
    public static MediaFormat detectFormat(@NonNull String fileName) {
        String lower = fileName.trim().toLowerCase(Locale.US);
        if (lower.endsWith(".json")) {
            return MediaFormat.LOTTIE_JSON;
        }
        if (lower.endsWith(".webp")) {
            return MediaFormat.ANIMATED_WEBP;
        }
        return MediaFormat.ANIMATED_GIF;
    }

    @NonNull
    public static List<String> buildCandidateFileNames(@Nullable String exerciseId,
                                                       @Nullable String motionType) {
        LinkedHashSet<String> candidates = new LinkedHashSet<>();
        String cleanMotion = motionType == null ? "" : motionType.trim().toLowerCase(Locale.US);
        String cleanId = exerciseId == null ? "" : exerciseId.trim().toLowerCase(Locale.US);

        // 1. High-res animated WebP (FitCron-style / lossless)
        if (!cleanMotion.isEmpty()) {
            candidates.add(cleanMotion + ".webp");
        }
        if (!cleanId.isEmpty()) {
            candidates.add(cleanId + ".webp");
        }
        // 2. High-res animated GIF
        if (!cleanMotion.isEmpty()) {
            candidates.add(cleanMotion + ".gif");
        }
        if (!cleanId.isEmpty()) {
            candidates.add(cleanId + ".gif");
        }
        // 3. Optional professional Lottie JSON
        if (!cleanMotion.isEmpty()) {
            candidates.add(cleanMotion + ".json");
        }
        if (!cleanId.isEmpty()) {
            candidates.add(cleanId + ".json");
        }
        return new ArrayList<>(candidates);
    }

    @Nullable
    public static ResolvedMedia resolve(@NonNull Context context, @Nullable ExerciseGuide guide) {
        if (guide == null) {
            return null;
        }
        return resolve(context, guide.id, guide.motionType);
    }

    @Nullable
    public static ResolvedMedia resolve(@NonNull Context context,
                                        @Nullable String exerciseId,
                                        @Nullable String motionType) {
        Map<String, String> available = getAvailableMediaFiles(context);
        if (available.isEmpty()) {
            return null;
        }
        List<String> candidates = buildCandidateFileNames(exerciseId, motionType);
        for (String candidateLower : candidates) {
            String exactName = available.get(candidateLower);
            if (exactName != null) {
                return new ResolvedMedia(exactName, detectFormat(exactName));
            }
        }
        return null;
    }

    @NonNull
    private static Map<String, String> getAvailableMediaFiles(@NonNull Context context) {
        Map<String, String> existing = cachedAssetFilesByLower;
        if (existing != null) {
            return existing;
        }
        synchronized (ExerciseMediaLoader.class) {
            if (cachedAssetFilesByLower != null) {
                return cachedAssetFilesByLower;
            }
            Map<String, String> discovered = new HashMap<>();
            try {
                String[] entries = context.getAssets().list(ASSETS_DIR);
                if (entries != null) {
                    for (String name : entries) {
                        if (name == null) continue;
                        String trimmed = name.trim();
                        String lower = trimmed.toLowerCase(Locale.US);
                        if (lower.endsWith(".json") || lower.endsWith(".webp") || lower.endsWith(".gif")) {
                            discovered.put(lower, trimmed);
                        }
                    }
                }
            } catch (IOException ignored) {
            }
            cachedAssetFilesByLower = Collections.unmodifiableMap(discovered);
            return cachedAssetFilesByLower;
        }
    }
}
