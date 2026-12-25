package com.gymcore.app.models

import java.util.Collections

class PresetRoutine(
    @JvmField val id: String?,
    @JvmField val categoryId: String?,
    @JvmField val categoryEs: String?,
    @JvmField val categoryEn: String?,
    @JvmField val nameEs: String?,
    @JvmField val nameEn: String?,
    @JvmField val descriptionEs: String?,
    @JvmField val descriptionEn: String?,
    @JvmField val level: String?,
    @JvmField val daysPerWeek: Int,
    exercises: List<PresetExercise>
) {
    @JvmField
    val exercises: List<PresetExercise> = Collections.unmodifiableList(ArrayList(exercises))

    fun getLocalizedName(english: Boolean): String? =
        if (english && !nameEn.isNullOrEmpty()) nameEn else nameEs

    fun getLocalizedDescription(english: Boolean): String? =
        if (english && !descriptionEn.isNullOrEmpty()) descriptionEn else descriptionEs

    fun getLocalizedCategory(english: Boolean): String? =
        if (english && !categoryEn.isNullOrEmpty()) categoryEn else categoryEs

    fun getLocalizedExerciseNames(english: Boolean): List<String> =
        exercises.map { it.getLocalizedName(english).orEmpty() }

    class PresetCategory(
        @JvmField val id: String?,
        @JvmField val nameEs: String?,
        @JvmField val nameEn: String?
    ) {
        fun getLocalizedName(english: Boolean): String? =
            if (english && !nameEn.isNullOrEmpty()) nameEn else nameEs
    }

    class PresetExercise(
        @JvmField val nameEs: String?,
        @JvmField val nameEn: String?,
        @JvmField val sets: String?,
        @JvmField val restSeconds: Int
    ) {
        fun getLocalizedName(english: Boolean): String? =
            if (english && !nameEn.isNullOrEmpty()) nameEn else nameEs
    }

    class Catalog(
        categories: List<PresetCategory>,
        routines: List<PresetRoutine>
    ) {
        @JvmField
        val categories: List<PresetCategory> = Collections.unmodifiableList(ArrayList(categories))

        @JvmField
        val routines: List<PresetRoutine> = Collections.unmodifiableList(ArrayList(routines))
    }
}
