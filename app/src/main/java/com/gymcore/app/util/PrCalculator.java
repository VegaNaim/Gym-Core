package com.gymcore.app.util;

import com.gymcore.app.data.local.SetLogEntity;
import com.gymcore.app.data.local.SetType;

import java.util.List;

public final class PrCalculator {
    private PrCalculator() {
    }

    public static double estimateOneRepMax(double weightKg, int reps) {
        return weightKg * (1.0 + reps / 30.0);
    }

    public static double calculateSetVolume(double weightKg, int reps) {
        return weightKg * reps;
    }

    public static PersonalRecords detectPersonalRecords(
            SetLogEntity candidate,
            List<SetLogEntity> historicalSets
    ) {
        if (candidate == null || candidate.weightKg <= 0 || candidate.reps <= 0
                || SetType.fromValue(candidate.setType) == SetType.WARMUP) {
            return PersonalRecords.NONE;
        }

        double bestWeightKg = 0;
        double bestEstimatedOneRepMaxKg = 0;
        double bestSetVolumeKg = 0;
        if (historicalSets != null) {
            for (SetLogEntity historical : historicalSets) {
                if (historical == null || historical.isDeleted || !historical.isCompleted
                        || historical.weightKg <= 0 || historical.reps <= 0
                        || SetType.fromValue(historical.setType) == SetType.WARMUP) {
                    continue;
                }
                bestWeightKg = Math.max(bestWeightKg, historical.weightKg);
                bestEstimatedOneRepMaxKg = Math.max(
                        bestEstimatedOneRepMaxKg,
                        estimateOneRepMax(historical.weightKg, historical.reps)
                );
                bestSetVolumeKg = Math.max(
                        bestSetVolumeKg,
                        calculateSetVolume(historical.weightKg, historical.reps)
                );
            }
        }

        return new PersonalRecords(
                candidate.weightKg > bestWeightKg,
                estimateOneRepMax(candidate.weightKg, candidate.reps) > bestEstimatedOneRepMaxKg,
                calculateSetVolume(candidate.weightKg, candidate.reps) > bestSetVolumeKg
        );
    }

    public static final class PersonalRecords {
        public static final PersonalRecords NONE = new PersonalRecords(false, false, false);

        public final boolean maxWeight;
        public final boolean estimatedOneRepMax;
        public final boolean singleSetVolume;

        public PersonalRecords(boolean maxWeight, boolean estimatedOneRepMax, boolean singleSetVolume) {
            this.maxWeight = maxWeight;
            this.estimatedOneRepMax = estimatedOneRepMax;
            this.singleSetVolume = singleSetVolume;
        }

        public boolean hasAny() {
            return maxWeight || estimatedOneRepMax || singleSetVolume;
        }
    }
}
