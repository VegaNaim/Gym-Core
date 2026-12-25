package com.gymcore.app.util;

import com.gymcore.app.data.local.SetLogEntity;
import com.gymcore.app.data.local.SetType;

import org.junit.Test;

import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PrCalculatorTest {
    @Test
    public void calculatesEstimatedOneRepMaxAndSetVolume() {
        assertEquals(110.0, PrCalculator.estimateOneRepMax(100.0, 3), 0.0001);
        assertEquals(300.0, PrCalculator.calculateSetVolume(100.0, 3), 0.0001);
    }

    @Test
    public void detectsEachRecordAgainstTheBestHistoricalSet() {
        SetLogEntity historical = set(100, 5, SetType.NORMAL);
        SetLogEntity candidate = set(105, 4, SetType.NORMAL);

        PrCalculator.PersonalRecords records = PrCalculator.detectPersonalRecords(
                candidate, Collections.singletonList(historical)
        );

        assertTrue(records.maxWeight);
        assertTrue(records.estimatedOneRepMax);
        assertFalse(records.singleSetVolume);
    }

    @Test
    public void excludesWarmupSetsAsCandidatesAndHistory() {
        SetLogEntity warmupCandidate = set(200, 10, SetType.WARMUP);
        SetLogEntity workingSet = set(50, 5, SetType.NORMAL);
        SetLogEntity warmupHistory = set(300, 10, SetType.WARMUP);

        PrCalculator.PersonalRecords warmupRecords = PrCalculator.detectPersonalRecords(
                warmupCandidate, Collections.singletonList(workingSet)
        );
        PrCalculator.PersonalRecords workingRecords = PrCalculator.detectPersonalRecords(
                workingSet, Collections.singletonList(warmupHistory)
        );

        assertFalse(warmupRecords.hasAny());
        assertTrue(workingRecords.maxWeight);
        assertTrue(workingRecords.estimatedOneRepMax);
        assertTrue(workingRecords.singleSetVolume);
    }

    private static SetLogEntity set(double weightKg, int reps, SetType type) {
        SetLogEntity set = new SetLogEntity();
        set.weightKg = weightKg;
        set.reps = reps;
        set.setType = type.name();
        set.isCompleted = true;
        return set;
    }
}
