package com.gymcore.app.models;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class PresetRoutine {
    public final String id;
    public final String categoryId;
    public final String categoryEs;
    public final String categoryEn;
    public final String nameEs;
    public final String nameEn;
    public final String descriptionEs;
    public final String descriptionEn;
    public final String level;
    public final int daysPerWeek;
    public final List<PresetExercise> exercises;

    public PresetRoutine(String id, String categoryId, String categoryEs, String categoryEn,
                         String nameEs, String nameEn, String descriptionEs, String descriptionEn,
                         String level, int daysPerWeek, List<PresetExercise> exercises) {
        this.id = id;
        this.categoryId = categoryId;
        this.categoryEs = categoryEs;
        this.categoryEn = categoryEn;
        this.nameEs = nameEs;
        this.nameEn = nameEn;
        this.descriptionEs = descriptionEs;
        this.descriptionEn = descriptionEn;
        this.level = level;
        this.daysPerWeek = daysPerWeek;
        this.exercises = Collections.unmodifiableList(new ArrayList<>(exercises));
    }

    public String getLocalizedName(boolean english) {
        return english && nameEn != null && !nameEn.isEmpty() ? nameEn : nameEs;
    }

    public String getLocalizedDescription(boolean english) {
        return english && descriptionEn != null && !descriptionEn.isEmpty()
                ? descriptionEn : descriptionEs;
    }

    public String getLocalizedCategory(boolean english) {
        return english && categoryEn != null && !categoryEn.isEmpty()
                ? categoryEn : categoryEs;
    }

    public List<String> getLocalizedExerciseNames(boolean english) {
        List<String> names = new ArrayList<>(exercises.size());
        for (PresetExercise exercise : exercises) {
            names.add(exercise.getLocalizedName(english));
        }
        return names;
    }

    public static final class PresetCategory {
        public final String id;
        public final String nameEs;
        public final String nameEn;

        public PresetCategory(String id, String nameEs, String nameEn) {
            this.id = id;
            this.nameEs = nameEs;
            this.nameEn = nameEn;
        }

        public String getLocalizedName(boolean english) {
            return english && nameEn != null && !nameEn.isEmpty() ? nameEn : nameEs;
        }
    }

    public static final class PresetExercise {
        public final String nameEs;
        public final String nameEn;
        public final String sets;
        public final int restSeconds;

        public PresetExercise(String nameEs, String nameEn, String sets, int restSeconds) {
            this.nameEs = nameEs;
            this.nameEn = nameEn;
            this.sets = sets;
            this.restSeconds = restSeconds;
        }

        public String getLocalizedName(boolean english) {
            return english && nameEn != null && !nameEn.isEmpty() ? nameEn : nameEs;
        }
    }

    public static final class Catalog {
        public final List<PresetCategory> categories;
        public final List<PresetRoutine> routines;

        public Catalog(List<PresetCategory> categories, List<PresetRoutine> routines) {
            this.categories = Collections.unmodifiableList(new ArrayList<>(categories));
            this.routines = Collections.unmodifiableList(new ArrayList<>(routines));
        }
    }
}
