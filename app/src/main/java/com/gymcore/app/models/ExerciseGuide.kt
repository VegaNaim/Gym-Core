package com.gymcore.app.models

import java.util.Collections

class ExerciseGuide(
    @JvmField val id: String?,
    @JvmField val nameEs: String?,
    @JvmField val nameEn: String?,
    aliases: List<String>,
    @JvmField val primaryMuscleEs: String?,
    @JvmField val primaryMuscleEn: String?,
    @JvmField val secondaryMusclesEs: String?,
    @JvmField val secondaryMusclesEn: String?,
    @JvmField val primaryMuscleGroup: MuscleGroup?,
    secondaryMuscleGroups: List<MuscleGroup>?,
    @JvmField val equipmentEs: String?,
    @JvmField val equipmentEn: String?,
    @JvmField val animationAsset: String?,
    motionType: String?,
    stepsEs: List<String>,
    stepsEn: List<String>,
    @JvmField val tipEs: String?,
    @JvmField val tipEn: String?
) {
    @JvmField
    val aliases: List<String> = Collections.unmodifiableList(ArrayList(aliases))

    @JvmField
    val secondaryMuscleGroups: List<MuscleGroup> = Collections.unmodifiableList(
        ArrayList(secondaryMuscleGroups ?: emptyList())
    )

    @JvmField
    val motionType: String = motionType?.trim().orEmpty()

    @JvmField
    val stepsEs: List<String> = Collections.unmodifiableList(ArrayList(stepsEs))

    @JvmField
    val stepsEn: List<String> = Collections.unmodifiableList(ArrayList(stepsEn))

    constructor(
        id: String?,
        nameEs: String?,
        nameEn: String?,
        aliases: List<String>,
        primaryMuscleEs: String?,
        primaryMuscleEn: String?,
        secondaryMusclesEs: String?,
        secondaryMusclesEn: String?,
        equipmentEs: String?,
        equipmentEn: String?,
        animationAsset: String?,
        motionType: String?,
        stepsEs: List<String>,
        stepsEn: List<String>,
        tipEs: String?,
        tipEn: String?
    ) : this(
        id, nameEs, nameEn, aliases, primaryMuscleEs, primaryMuscleEn,
        secondaryMusclesEs, secondaryMusclesEn, null, emptyList(),
        equipmentEs, equipmentEn, animationAsset, motionType,
        stepsEs, stepsEn, tipEs, tipEn
    )

    fun getLocalizedName(english: Boolean): String? =
        if (english && !nameEn.isNullOrEmpty()) nameEn else nameEs

    fun getLocalizedPrimaryMuscle(english: Boolean): String? =
        if (english && !primaryMuscleEn.isNullOrEmpty()) primaryMuscleEn else primaryMuscleEs

    fun getLocalizedSecondaryMuscles(english: Boolean): String? =
        if (english && !secondaryMusclesEn.isNullOrEmpty()) secondaryMusclesEn else secondaryMusclesEs

    fun getLocalizedEquipment(english: Boolean): String? =
        if (english && !equipmentEn.isNullOrEmpty()) equipmentEn else equipmentEs

    fun getLocalizedSteps(english: Boolean): List<String> =
        if (english && stepsEn.isNotEmpty()) stepsEn else stepsEs

    fun getLocalizedTip(english: Boolean): String? =
        if (english && !tipEn.isNullOrEmpty()) tipEn else tipEs
}
