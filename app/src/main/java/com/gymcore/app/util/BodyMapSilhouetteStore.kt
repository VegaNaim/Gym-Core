package com.gymcore.app.util

import android.content.Context

/**
 * Persists the user's preferred anatomical silhouette (Male / Female) for `BodyMuscleMapView`.
 * If the user has not chosen a silhouette explicitly, defaults to the biological sex configured
 * in [AnthropometricProfileStore].
 */
object BodyMapSilhouetteStore {
    private const val PREFS_NAME = "body_map_silhouette_prefs_v1"
    private const val KEY_SILHOUETTE = "selected_silhouette"

    enum class BodySilhouette(@JvmField val key: String) {
        MALE("MALE"),
        FEMALE("FEMALE");

        companion object {
            @JvmStatic
            fun fromKeyNullable(raw: String?): BodySilhouette? {
                if (raw == null) return null
                return when (raw.trim().uppercase()) {
                    "FEMALE" -> FEMALE
                    "MALE" -> MALE
                    else -> null
                }
            }

            @JvmStatic
            fun fromKey(raw: String?): BodySilhouette = fromKeyNullable(raw) ?: MALE
        }
    }

    /**
     * Pure JVM-testable resolution rule: manual map preference wins; otherwise falls back to
     * anthropometric profile gender.
     */
    @JvmStatic
    fun resolveInitial(
        savedMapPreference: String?,
        anthropometricGender: AnthropometricProfileStore.Gender?
    ): BodySilhouette {
        BodySilhouette.fromKeyNullable(savedMapPreference)?.let { return it }
        return if (anthropometricGender == AnthropometricProfileStore.Gender.FEMALE) {
            BodySilhouette.FEMALE
        } else {
            BodySilhouette.MALE
        }
    }

    @JvmStatic
    fun load(context: Context): BodySilhouette {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_SILHOUETTE, null)
        val profile = AnthropometricProfileStore.load(context)
        return resolveInitial(saved, profile.gender)
    }

    @JvmStatic
    fun save(context: Context, silhouette: BodySilhouette) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SILHOUETTE, silhouette.key)
            .apply()
    }
}
