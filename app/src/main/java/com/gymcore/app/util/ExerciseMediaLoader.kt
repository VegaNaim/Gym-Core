package com.gymcore.app.util

import android.content.Context
import com.gymcore.app.models.ExerciseGuide
import java.io.IOException
import java.util.Collections
import java.util.Locale

/**
 * Universal exercise media resolver for optional high-definition animations stored under
 * `app/src/main/assets/exercises_media/`.
 */
object ExerciseMediaLoader {

    const val ASSETS_DIR = "exercises_media"
    private const val ASSET_URI_PREFIX = "file:///android_asset/$ASSETS_DIR/"

    @Volatile
    private var cachedAssetFilesByLower: Map<String, String>? = null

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
        @JvmField val assetUri: String = "$ASSET_URI_PREFIX$fileName"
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
    ): List<String> {
        val candidates = LinkedHashSet<String>()
        val cleanMotion = motionType?.trim()?.lowercase(Locale.US) ?: ""
        val cleanId = exerciseId?.trim()?.lowercase(Locale.US) ?: ""

        if (cleanMotion.isNotEmpty()) candidates.add("$cleanMotion.webp")
        if (cleanId.isNotEmpty()) candidates.add("$cleanId.webp")
        if (cleanMotion.isNotEmpty()) candidates.add("$cleanMotion.gif")
        if (cleanId.isNotEmpty()) candidates.add("$cleanId.gif")
        if (cleanMotion.isNotEmpty()) candidates.add("$cleanMotion.json")
        if (cleanId.isNotEmpty()) candidates.add("$cleanId.json")
        return ArrayList(candidates)
    }

    @JvmStatic
    fun resolve(context: Context, guide: ExerciseGuide?): ResolvedMedia? {
        if (guide == null) return null
        return resolve(context, guide.id, guide.motionType)
    }

    @JvmStatic
    fun resolve(
        context: Context,
        exerciseId: String?,
        motionType: String?
    ): ResolvedMedia? {
        val available = getAvailableMediaFiles(context)
        if (available.isEmpty()) return null
        for (candidateLower in buildCandidateFileNames(exerciseId, motionType)) {
            val exactName = available[candidateLower]
            if (exactName != null) {
                return ResolvedMedia(exactName, detectFormat(exactName))
            }
        }
        return null
    }

    private fun getAvailableMediaFiles(context: Context): Map<String, String> {
        cachedAssetFilesByLower?.let { return it }
        synchronized(this) {
            cachedAssetFilesByLower?.let { return it }
            val discovered = HashMap<String, String>()
            try {
                context.assets.list(ASSETS_DIR)?.forEach { name ->
                    val trimmed = name.trim()
                    val lower = trimmed.lowercase(Locale.US)
                    if (lower.endsWith(".json") || lower.endsWith(".webp") || lower.endsWith(".gif")) {
                        discovered[lower] = trimmed
                    }
                }
            } catch (_: IOException) {
            }
            val unmodifiable = Collections.unmodifiableMap(discovered)
            cachedAssetFilesByLower = unmodifiable
            return unmodifiable
        }
    }
}
