package com.gymcore.app.util

import android.content.Context
import com.gymcore.app.models.ExerciseGuide
import com.gymcore.app.models.MuscleGroup
import java.util.Collections

/**
 * Resolves normalized primary and secondary [MuscleGroup]s for any exercise name:
 * 1) User custom assignment in [CustomExerciseMuscleStore] (takes precedence).
 * 2) Built-in `exercises_catalog.json` (v5) via [ExerciseCatalogMatcher].
 * 3) `null` when unmapped (never fabricates muscle groups).
 */
object ExerciseMuscleResolver {

    class ResolvedMuscles(
        @JvmField val primary: MuscleGroup,
        secondary: List<MuscleGroup>?,
        @JvmField val fromCustomStore: Boolean
    ) {
        @JvmField
        val secondary: List<MuscleGroup> =
            if (secondary == null) emptyList() else Collections.unmodifiableList(secondary)
    }

    @JvmStatic
    fun normalizeName(raw: String?): String = ExerciseCatalogMatcher.normalize(raw)

    @JvmStatic
    fun resolve(context: Context, exerciseName: String?): ResolvedMuscles? = resolve(
        exerciseName,
        ExerciseCatalogMatcher.getCatalog(context),
        CustomExerciseMuscleStore.loadAll(context)
    )

    @JvmStatic
    fun resolve(
        exerciseName: String?,
        catalog: List<ExerciseGuide>?,
        customMap: Map<String, CustomExerciseMuscleStore.MuscleAssignment>?
    ): ResolvedMuscles? {
        val norm = ExerciseCatalogMatcher.normalize(exerciseName)
        if (norm.isEmpty()) return null

        customMap?.get(norm)?.let { custom ->
            return ResolvedMuscles(custom.primary, custom.secondary, true)
        }

        val guide = ExerciseCatalogMatcher.findBestMatch(exerciseName, catalog)
        if (guide != null && guide.primaryMuscleGroup != null) {
            return ResolvedMuscles(guide.primaryMuscleGroup, guide.secondaryMuscleGroups, false)
        }

        if (ExerciseCatalogMatcher.hasForearmQualifier(norm)) {
            return ResolvedMuscles(MuscleGroup.FOREARMS, emptyList(), false)
        }
        if (norm.contains("cuello") || norm.contains("neck") || norm.contains("cervical")) {
            return ResolvedMuscles(MuscleGroup.NECK, emptyList(), false)
        }
        if (norm.contains("abduct") || norm.contains("abduc")) {
            return ResolvedMuscles(MuscleGroup.ABDUCTORS, listOf(MuscleGroup.GLUTES), false)
        }
        if (norm.contains("adduct") || norm.contains("aduct")) {
            return ResolvedMuscles(MuscleGroup.ADDUCTORS, emptyList(), false)
        }
        if (norm.contains("trapecio") || norm.contains("shrug") || norm.contains("encogimiento")) {
            return ResolvedMuscles(MuscleGroup.TRAPS, listOf(MuscleGroup.UPPER_BACK), false)
        }
        if (norm.contains("oblicu") || norm.contains("oblique")) {
            return ResolvedMuscles(MuscleGroup.OBLIQUES, listOf(MuscleGroup.ABS_CORE), false)
        }
        return null
    }
}
