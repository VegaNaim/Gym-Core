package com.gymcore.app.util;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.gymcore.app.models.ExerciseGuide;
import com.gymcore.app.models.MuscleGroup;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Resolves normalized primary and secondary {@link MuscleGroup}s for any exercise name:
 * 1) User custom assignment in {@link CustomExerciseMuscleStore} (takes precedence so custom
 *    exercises and explicit overrides always work).
 * 2) Built-in {@code exercises_catalog.json} (v5) via {@link ExerciseCatalogMatcher}.
 * 3) {@code null} when unmapped (never fabricates muscle groups).
 */
public final class ExerciseMuscleResolver {

    public static final class ResolvedMuscles {
        @NonNull
        public final MuscleGroup primary;
        @NonNull
        public final List<MuscleGroup> secondary;
        public final boolean fromCustomStore;

        public ResolvedMuscles(@NonNull MuscleGroup primary,
                               @Nullable List<MuscleGroup> secondary,
                               boolean fromCustomStore) {
            this.primary = primary;
            this.secondary = secondary == null
                    ? Collections.emptyList()
                    : Collections.unmodifiableList(secondary);
            this.fromCustomStore = fromCustomStore;
        }
    }

    private ExerciseMuscleResolver() {
    }

    @Nullable
    public static ResolvedMuscles resolve(@NonNull Context context, @Nullable String exerciseName) {
        return resolve(exerciseName,
                ExerciseCatalogMatcher.getCatalog(context),
                CustomExerciseMuscleStore.loadAll(context));
    }

    @Nullable
    public static ResolvedMuscles resolve(@Nullable String exerciseName,
                                          @Nullable List<ExerciseGuide> catalog,
                                          @Nullable Map<String, CustomExerciseMuscleStore.MuscleAssignment> customMap) {
        String norm = ExerciseCatalogMatcher.normalize(exerciseName);
        if (norm.isEmpty()) {
            return null;
        }
        if (customMap != null) {
            CustomExerciseMuscleStore.MuscleAssignment custom = customMap.get(norm);
            if (custom != null) {
                return new ResolvedMuscles(custom.primary, custom.secondary, true);
            }
        }
        ExerciseGuide guide = ExerciseCatalogMatcher.findBestMatch(exerciseName, catalog);
        if (guide != null && guide.primaryMuscleGroup != null) {
            return new ResolvedMuscles(guide.primaryMuscleGroup, guide.secondaryMuscleGroups, false);
        }
        // Deterministic fallback for wrist/forearm curls so they map to FOREARMS, never BICEPS.
        if (ExerciseCatalogMatcher.hasForearmQualifier(norm)) {
            return new ResolvedMuscles(MuscleGroup.FOREARMS, Collections.emptyList(), false);
        }
        return null;
    }
}
