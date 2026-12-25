package com.gymcore.app.models;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class ExerciseGuide {
    public final String id;
    public final String nameEs;
    public final String nameEn;
    public final List<String> aliases;
    public final String primaryMuscleEs;
    public final String primaryMuscleEn;
    public final String secondaryMusclesEs;
    public final String secondaryMusclesEn;
    @Nullable
    public final MuscleGroup primaryMuscleGroup;
    public final List<MuscleGroup> secondaryMuscleGroups;
    public final String equipmentEs;
    public final String equipmentEn;
    public final String animationAsset;
    public final String motionType;
    public final List<String> stepsEs;
    public final List<String> stepsEn;
    public final String tipEs;
    public final String tipEn;

    public ExerciseGuide(String id, String nameEs, String nameEn, List<String> aliases,
                         String primaryMuscleEs, String primaryMuscleEn,
                         String secondaryMusclesEs, String secondaryMusclesEn,
                         String equipmentEs, String equipmentEn,
                         String animationAsset, String motionType,
                         List<String> stepsEs, List<String> stepsEn,
                         String tipEs, String tipEn) {
        this(id, nameEs, nameEn, aliases, primaryMuscleEs, primaryMuscleEn,
                secondaryMusclesEs, secondaryMusclesEn, null, Collections.emptyList(),
                equipmentEs, equipmentEn, animationAsset, motionType,
                stepsEs, stepsEn, tipEs, tipEn);
    }

    public ExerciseGuide(String id, String nameEs, String nameEn, List<String> aliases,
                         String primaryMuscleEs, String primaryMuscleEn,
                         String secondaryMusclesEs, String secondaryMusclesEn,
                         @Nullable MuscleGroup primaryMuscleGroup,
                         List<MuscleGroup> secondaryMuscleGroups,
                         String equipmentEs, String equipmentEn,
                         String animationAsset, String motionType,
                         List<String> stepsEs, List<String> stepsEn,
                         String tipEs, String tipEn) {
        this.id = id;
        this.nameEs = nameEs;
        this.nameEn = nameEn;
        this.aliases = Collections.unmodifiableList(new ArrayList<>(aliases));
        this.primaryMuscleEs = primaryMuscleEs;
        this.primaryMuscleEn = primaryMuscleEn;
        this.secondaryMusclesEs = secondaryMusclesEs;
        this.secondaryMusclesEn = secondaryMusclesEn;
        this.primaryMuscleGroup = primaryMuscleGroup;
        this.secondaryMuscleGroups = Collections.unmodifiableList(new ArrayList<>(
                secondaryMuscleGroups == null ? Collections.emptyList() : secondaryMuscleGroups));
        this.equipmentEs = equipmentEs;
        this.equipmentEn = equipmentEn;
        this.animationAsset = animationAsset;
        this.motionType = motionType == null ? "" : motionType.trim();
        this.stepsEs = Collections.unmodifiableList(new ArrayList<>(stepsEs));
        this.stepsEn = Collections.unmodifiableList(new ArrayList<>(stepsEn));
        this.tipEs = tipEs;
        this.tipEn = tipEn;
    }

    public String getLocalizedName(boolean english) {
        return english && nameEn != null && !nameEn.isEmpty() ? nameEn : nameEs;
    }

    public String getLocalizedPrimaryMuscle(boolean english) {
        return english && primaryMuscleEn != null && !primaryMuscleEn.isEmpty()
                ? primaryMuscleEn : primaryMuscleEs;
    }

    public String getLocalizedSecondaryMuscles(boolean english) {
        return english && secondaryMusclesEn != null && !secondaryMusclesEn.isEmpty()
                ? secondaryMusclesEn : secondaryMusclesEs;
    }

    public String getLocalizedEquipment(boolean english) {
        return english && equipmentEn != null && !equipmentEn.isEmpty()
                ? equipmentEn : equipmentEs;
    }

    public List<String> getLocalizedSteps(boolean english) {
        return english && !stepsEn.isEmpty() ? stepsEn : stepsEs;
    }

    public String getLocalizedTip(boolean english) {
        return english && tipEn != null && !tipEn.isEmpty() ? tipEn : tipEs;
    }
}
