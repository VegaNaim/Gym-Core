package com.gymcore.app.util

import com.gymcore.app.data.local.SetLogEntity
import com.gymcore.app.data.local.SetType
import kotlin.math.max

object PrCalculator {

    @JvmStatic
    fun estimateOneRepMax(weightKg: Double, reps: Int): Double =
        weightKg * (1.0 + reps / 30.0)

    @JvmStatic
    fun calculateSetVolume(weightKg: Double, reps: Int): Double =
        weightKg * reps

    @JvmStatic
    fun detectPersonalRecords(
        candidate: SetLogEntity?,
        historicalSets: List<SetLogEntity>?
    ): PersonalRecords {
        if (candidate == null || candidate.weightKg <= 0 || candidate.reps <= 0 ||
            SetType.fromValue(candidate.setType) == SetType.WARMUP
        ) {
            return PersonalRecords.NONE
        }

        var bestWeightKg = 0.0
        var bestEstimatedOneRepMaxKg = 0.0
        var bestSetVolumeKg = 0.0

        historicalSets?.forEach { historical ->
            if (historical == null || historical.isDeleted || !historical.isCompleted ||
                historical.weightKg <= 0 || historical.reps <= 0 ||
                SetType.fromValue(historical.setType) == SetType.WARMUP
            ) {
                return@forEach
            }
            bestWeightKg = max(bestWeightKg, historical.weightKg)
            bestEstimatedOneRepMaxKg = max(
                bestEstimatedOneRepMaxKg,
                estimateOneRepMax(historical.weightKg, historical.reps)
            )
            bestSetVolumeKg = max(
                bestSetVolumeKg,
                calculateSetVolume(historical.weightKg, historical.reps)
            )
        }

        return PersonalRecords(
            candidate.weightKg > bestWeightKg,
            estimateOneRepMax(candidate.weightKg, candidate.reps) > bestEstimatedOneRepMaxKg,
            calculateSetVolume(candidate.weightKg, candidate.reps) > bestSetVolumeKg
        )
    }

    class PersonalRecords(
        @JvmField val maxWeight: Boolean,
        @JvmField val estimatedOneRepMax: Boolean,
        @JvmField val singleSetVolume: Boolean
    ) {
        fun hasAny(): Boolean = maxWeight || estimatedOneRepMax || singleSetVolume

        companion object {
            @JvmField
            val NONE = PersonalRecords(false, false, false)
        }
    }
}
