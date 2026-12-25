package com.gymcore.app.ui

import com.gymcore.app.data.repository.FirebaseSyncManager
import com.gymcore.app.service.RestTimerService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkoutTimerControllerTest {

    @Test
    fun computesExactElapsedSecondsAcrossDozeAndScreenOffJumps() {
        val startElapsed = 100_000L
        val afterDozeElapsed = startElapsed + (45L * 60L * 1000L) + 12_800L

        assertEquals(2712L, WorkoutTimerController.computeElapsedSeconds(startElapsed, afterDozeElapsed, 0L))

        val pausedMs = 3L * 60L * 1000L
        assertEquals(2532L, WorkoutTimerController.computeElapsedSeconds(startElapsed, afterDozeElapsed, pausedMs))
    }

    @Test
    fun clampsNegativeElapsedAndPausedOverflowSafely() {
        assertEquals(0L, WorkoutTimerController.computeElapsedSeconds(50_000L, 40_000L, 0L))
        assertEquals(0L, WorkoutTimerController.computeElapsedSeconds(10_000L, 20_000L, 99_000L))
        assertEquals(10L, WorkoutTimerController.computeElapsedSeconds(10_000L, 20_000L, -5_000L))
    }

    @Test
    fun restoresMonotonicStartFromWallClockTimestamp() {
        val nowWall = 1_700_000_600_000L
        val wallStart = nowWall - 125_000L
        val nowElapsed = 500_000L

        val restoredStartElapsed = WorkoutTimerController.computeStartElapsedFromWallClock(wallStart, nowWall, nowElapsed)
        assertEquals(375_000L, restoredStartElapsed)
        assertEquals(125L, WorkoutTimerController.computeElapsedSeconds(restoredStartElapsed, nowElapsed, 0L))
    }

    @Test
    fun parsesRestInputsAndComputesRestRemainingMillisImmuneToDoze() {
        assertEquals(90_000L, WorkoutTimerController.parseRestToMillis("90", 60_000L))
        assertEquals(90_000L, WorkoutTimerController.parseRestToMillis("1:30", 60_000L))
        assertEquals(120_000L, WorkoutTimerController.parseRestToMillis("2m", 60_000L))
        assertEquals(WorkoutTimerController.MIN_REST_MILLIS, WorkoutTimerController.parseRestToMillis("2", 60_000L))
        assertEquals(WorkoutTimerController.MAX_REST_MILLIS, WorkoutTimerController.parseRestToMillis("999", 60_000L))
        assertEquals(60_000L, WorkoutTimerController.parseRestToMillis("invalid", 60_000L))

        assertEquals(15_000L, RestTimerService.computeRemainingMillis(215_000L, 200_000L))
        assertEquals(0L, RestTimerService.computeRemainingMillis(200_000L, 250_000L))
    }

    @Test
    fun formatsAndParsesRestDurationsInMmSsFormat() {
        assertEquals("1:30", WorkoutTimerController.formatRestSecondsMmSs(90))
        assertEquals("0:45", WorkoutTimerController.formatRestSecondsMmSs(45))
        assertEquals("2:00", WorkoutTimerController.formatRestSecondsMmSs(120))
        assertEquals("0:05", WorkoutTimerController.formatRestSecondsMmSs(2))
        assertEquals("10:00", WorkoutTimerController.formatRestSecondsMmSs(900))
        assertEquals("1:30", WorkoutTimerController.formatRestMillisMmSs(90_000L))

        assertEquals(90, WorkoutTimerController.parseRestToSeconds("1:30", 60))
        assertEquals(90, WorkoutTimerController.parseRestToSeconds("90", 60))
        assertEquals(45, WorkoutTimerController.parseRestToSeconds("0:45", 60))
        assertEquals(125, WorkoutTimerController.parseRestToSeconds("2:05", 60))
        assertEquals(60, WorkoutTimerController.parseRestToSeconds("", 60))
    }

    @Test
    fun computesPausedAndActiveElapsedSecondsAccurately() {
        val start = 100_000L
        val pauseAt = 220_000L
        val later = 500_000L

        assertEquals(120L, WorkoutTimerController.computeActiveElapsedSeconds(start, later, 0L, true, pauseAt))
        assertEquals(400L, WorkoutTimerController.computeActiveElapsedSeconds(start, later, 0L, false, -1L))
        assertEquals(120L, WorkoutTimerController.computeActiveElapsedSeconds(start, later, 280_000L, false, -1L))
    }

    @Test
    fun computesManualAdjustedClockWhenRunningAndWhenPaused() {
        val nowElapsed = 500_000L
        val nowWall = 1_700_000_500_000L
        val desiredSec = 1L * 3600L + 15L * 60L + 30L

        val runningClock = WorkoutTimerController.computeManualAdjustedClock(desiredSec, nowElapsed, nowWall, false)
        assertEquals(
            desiredSec,
            WorkoutTimerController.computeActiveElapsedSeconds(runningClock[0], nowElapsed, runningClock[2], false, runningClock[3])
        )
        assertEquals(
            desiredSec + 45L,
            WorkoutTimerController.computeActiveElapsedSeconds(runningClock[0], nowElapsed + 45_000L, runningClock[2], false, runningClock[3])
        )

        val pausedClock = WorkoutTimerController.computeManualAdjustedClock(desiredSec, nowElapsed, nowWall, true)
        assertEquals(
            desiredSec,
            WorkoutTimerController.computeActiveElapsedSeconds(pausedClock[0], nowElapsed + 120_000L, pausedClock[2], true, pausedClock[3])
        )
        val resumedAccumulated = pausedClock[2] + 120_000L
        assertEquals(
            desiredSec + 10L,
            WorkoutTimerController.computeActiveElapsedSeconds(pausedClock[0], nowElapsed + 130_000L, resumedAccumulated, false, -1L)
        )

        val negClock = WorkoutTimerController.computeManualAdjustedClock(-50L, nowElapsed, nowWall, false)
        assertEquals(
            0L,
            WorkoutTimerController.computeActiveElapsedSeconds(negClock[0], nowElapsed, negClock[2], false, negClock[3])
        )
        val overClock = WorkoutTimerController.computeManualAdjustedClock(999_999L, nowElapsed, nowWall, false)
        assertEquals(
            24L * 3600L - 1L,
            WorkoutTimerController.computeActiveElapsedSeconds(overClock[0], nowElapsed, overClock[2], false, overClock[3])
        )
    }

    @Test
    fun freshRestTimerStartsCleanlyAndDecrementsWithoutStalling() {
        val startNow = 300_000L
        val endElapsed = WorkoutTimerController.computeFreshRestEndElapsed(90_000L, startNow)
        assertEquals(390_000L, endElapsed)

        assertEquals(90_000L, RestTimerService.computeRemainingMillis(endElapsed, startNow))
        assertEquals(73_000L, RestTimerService.computeRemainingMillis(endElapsed, startNow + 17_000L))
        assertEquals(0L, RestTimerService.computeRemainingMillis(endElapsed, startNow + 90_000L))

        assertEquals(startNow + WorkoutTimerController.MIN_REST_MILLIS, WorkoutTimerController.computeFreshRestEndElapsed(1_000L, startNow))
        assertEquals(startNow + WorkoutTimerController.MAX_REST_MILLIS, WorkoutTimerController.computeFreshRestEndElapsed(999_000L, startNow))
    }

    @Test
    fun computesIncrementalSyncWatermarkMonotonically() {
        val now = 1_700_000_100_000L
        val initialEmpty = FirebaseSyncManager.computeNextWatermark(0L, 0L, 0L, now)
        assertTrue(initialEmpty > 0L && initialEmpty < now)

        assertEquals(5000L, FirebaseSyncManager.computeNextWatermark(2000L, 5000L, 4000L, now))
        assertEquals(6000L, FirebaseSyncManager.computeNextWatermark(2000L, 5000L, 6000L, now))
        assertEquals(7000L, FirebaseSyncManager.computeNextWatermark(7000L, 0L, 0L, now))
    }
}
