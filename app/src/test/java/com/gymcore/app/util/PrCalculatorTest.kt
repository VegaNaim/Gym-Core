package com.gymcore.app.util

import com.gymcore.app.data.local.SetLogEntity
import com.gymcore.app.data.local.SetType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrCalculatorTest {
    @Test
    fun calculatesEstimatedOneRepMaxAndSetVolume() {
        assertEquals(110.0, PrCalculator.estimateOneRepMax(100.0, 3), 0.0001)
        assertEquals(300.0, PrCalculator.calculateSetVolume(100.0, 3), 0.0001)
    }

    @Test
    fun detectsEachRecordAgainstTheBestHistoricalSet() {
        val historical = set(100.0, 5, SetType.NORMAL)
        val candidate = set(105.0, 4, SetType.NORMAL)

        val records = PrCalculator.detectPersonalRecords(candidate, listOf(historical))

        assertTrue(records.maxWeight)
        assertTrue(records.estimatedOneRepMax)
        assertFalse(records.singleSetVolume)
    }

    @Test
    fun excludesWarmupSetsAsCandidatesAndHistory() {
        val warmupCandidate = set(200.0, 10, SetType.WARMUP)
        val workingSet = set(50.0, 5, SetType.NORMAL)
        val warmupHistory = set(300.0, 10, SetType.WARMUP)

        val warmupRecords = PrCalculator.detectPersonalRecords(warmupCandidate, listOf(workingSet))
        val workingRecords = PrCalculator.detectPersonalRecords(workingSet, listOf(warmupHistory))

        assertFalse(warmupRecords.hasAny())
        assertTrue(workingRecords.maxWeight)
        assertTrue(workingRecords.estimatedOneRepMax)
        assertTrue(workingRecords.singleSetVolume)
    }

    private fun set(weightKg: Double, reps: Int, type: SetType): SetLogEntity =
        SetLogEntity().apply {
            this.weightKg = weightKg
            this.reps = reps
            this.setType = type.name
            this.isCompleted = true
        }
}
