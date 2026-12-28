package com.gymcore.app.util

import android.content.Context
import com.gymcore.app.models.ExerciseGuide
import java.util.Locale

/**
 * Legacy exercise media resolver retained for API compatibility.
 *
 * All exercise demonstrations are now rendered natively by the proprietary vector engine
 * (`ExerciseVectorMotionView` + `ExerciseBiomechanicsRenderer`), so [resolve] intentionally
 * returns `null` without reading external WebP/GIF/JSON assets.
 */
object ExerciseMediaLoader {

    const val ASSETS_DIR = "exercises_media"

    enum class MediaFormat {
        LOTTIE_JSON,
        ANIMATED_WEBP,
        ANIMATED_GIF
    }

    class ResolvedMedia internal constructor(
        @JvmField val fileName: String,
        @JvmField val format: MediaFormat
    ) {
        @JvmField val assetRelativePath: String = "$ASSETS_DIR/$fileName"
        @JvmField val assetUri: String = "file:///android_asset/$ASSETS_DIR/$fileName"
        @JvmField val isWebp: Boolean = format == MediaFormat.ANIMATED_WEBP
    }

    @JvmStatic
    fun detectFormat(fileName: String): MediaFormat {
        val lower = fileName.trim().lowercase(Locale.US)
        return when {
            lower.endsWith(".json") -> MediaFormat.LOTTIE_JSON
            lower.endsWith(".webp") -> MediaFormat.ANIMATED_WEBP
            else -> MediaFormat.ANIMATED_GIF
        }
    }

    @JvmStatic
    fun buildCandidateFileNames(
        exerciseId: String?,
        motionType: String?
    ): List<String> = emptyList()

    @JvmStatic
    fun resolve(context: Context, guide: ExerciseGuide?): ResolvedMedia? = null

    @JvmStatic
    fun resolve(
        context: Context,
        exerciseId: String?,
        motionType: String?
    ): ResolvedMedia? = null
}
