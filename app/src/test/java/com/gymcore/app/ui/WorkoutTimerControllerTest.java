package com.gymcore.app.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.gymcore.app.data.repository.FirebaseSyncManager;
import com.gymcore.app.service.RestTimerService;

import org.junit.Test;

public class WorkoutTimerControllerTest {

    @Test
    public void computesExactElapsedSecondsAcrossDozeAndScreenOffJumps() {
        long startElapsed = 100_000L;
        // Simula 45 minutos y 12.8 segundos en modo Doze sin ningún tick del Handler
        long afterDozeElapsed = startElapsed + (45L * 60L * 1000L) + 12_800L;

        long elapsedSec = WorkoutTimerController.computeElapsedSeconds(
                startElapsed, afterDozeElapsed, 0L);
        assertEquals(2712L, elapsedSec);

        // Con 3 minutos de pausa acumulada
        long pausedMs = 3L * 60L * 1000L;
        long activeSec = WorkoutTimerController.computeElapsedSeconds(
                startElapsed, afterDozeElapsed, pausedMs);
        assertEquals(2532L, activeSec);
    }

    @Test
    public void clampsNegativeElapsedAndPausedOverflowSafely() {
        assertEquals(0L, WorkoutTimerController.computeElapsedSeconds(50_000L, 40_000L, 0L));
        assertEquals(0L, WorkoutTimerController.computeElapsedSeconds(10_000L, 20_000L, 99_000L));
        assertEquals(10L, WorkoutTimerController.computeElapsedSeconds(10_000L, 20_000L, -5_000L));
    }

    @Test
    public void restoresMonotonicStartFromWallClockTimestamp() {
        long nowWall = 1_700_000_600_000L;
        long wallStart = nowWall - 125_000L; // started 125 seconds ago
        long nowElapsed = 500_000L;

        long restoredStartElapsed = WorkoutTimerController.computeStartElapsedFromWallClock(
                wallStart, nowWall, nowElapsed);
        assertEquals(375_000L, restoredStartElapsed);
        assertEquals(125L, WorkoutTimerController.computeElapsedSeconds(
                restoredStartElapsed, nowElapsed, 0L));
    }

    @Test
    public void parsesRestInputsAndComputesRestRemainingMillisImmuneToDoze() {
        assertEquals(90_000L, WorkoutTimerController.parseRestToMillis("90", 60_000L));
        assertEquals(90_000L, WorkoutTimerController.parseRestToMillis("1:30", 60_000L));
        assertEquals(120_000L, WorkoutTimerController.parseRestToMillis("2m", 60_000L));
        assertEquals(WorkoutTimerController.MIN_REST_MILLIS,
                WorkoutTimerController.parseRestToMillis("2", 60_000L));
        assertEquals(WorkoutTimerController.MAX_REST_MILLIS,
                WorkoutTimerController.parseRestToMillis("999", 60_000L));
        assertEquals(60_000L, WorkoutTimerController.parseRestToMillis("invalid", 60_000L));

        assertEquals(15_000L, RestTimerService.computeRemainingMillis(215_000L, 200_000L));
        assertEquals(0L, RestTimerService.computeRemainingMillis(200_000L, 250_000L));
    }

    @Test
    public void formatsAndParsesRestDurationsInMmSsFormat() {
        assertEquals("1:30", WorkoutTimerController.formatRestSecondsMmSs(90));
        assertEquals("0:45", WorkoutTimerController.formatRestSecondsMmSs(45));
        assertEquals("2:00", WorkoutTimerController.formatRestSecondsMmSs(120));
        assertEquals("0:05", WorkoutTimerController.formatRestSecondsMmSs(2));
        assertEquals("10:00", WorkoutTimerController.formatRestSecondsMmSs(900));
        assertEquals("1:30", WorkoutTimerController.formatRestMillisMmSs(90_000L));

        assertEquals(90, WorkoutTimerController.parseRestToSeconds("1:30", 60));
        assertEquals(90, WorkoutTimerController.parseRestToSeconds("90", 60));
        assertEquals(45, WorkoutTimerController.parseRestToSeconds("0:45", 60));
        assertEquals(125, WorkoutTimerController.parseRestToSeconds("2:05", 60));
        assertEquals(60, WorkoutTimerController.parseRestToSeconds("", 60));
    }

    @Test
    public void computesPausedAndActiveElapsedSecondsAccurately() {
        long start = 100_000L;
        long pauseAt = 220_000L; // 120s active
        long later = 500_000L;   // 280s later while paused

        assertEquals(120L, WorkoutTimerController.computeActiveElapsedSeconds(
                start, later, 0L, true, pauseAt));
        assertEquals(400L, WorkoutTimerController.computeActiveElapsedSeconds(
                start, later, 0L, false, -1L));
        assertEquals(120L, WorkoutTimerController.computeActiveElapsedSeconds(
                start, later, 280_000L, false, -1L));
    }

    @Test
    public void computesManualAdjustedClockWhenRunningAndWhenPaused() {
        long nowElapsed = 500_000L;
        long nowWall = 1_700_000_500_000L;
        long desiredSec = 1L * 3600L + 15L * 60L + 30L; // 01:15:30 = 4530s

        // Running: immediately shows edited time and keeps advancing
        long[] runningClock = WorkoutTimerController.computeManualAdjustedClock(
                desiredSec, nowElapsed, nowWall, false);
        assertEquals(desiredSec, WorkoutTimerController.computeActiveElapsedSeconds(
                runningClock[0], nowElapsed, runningClock[2], false, runningClock[3]));
        assertEquals(desiredSec + 45L, WorkoutTimerController.computeActiveElapsedSeconds(
                runningClock[0], nowElapsed + 45_000L, runningClock[2], false, runningClock[3]));

        // Paused: stays frozen at edited time until resumed, then advances cleanly
        long[] pausedClock = WorkoutTimerController.computeManualAdjustedClock(
                desiredSec, nowElapsed, nowWall, true);
        assertEquals(desiredSec, WorkoutTimerController.computeActiveElapsedSeconds(
                pausedClock[0], nowElapsed + 120_000L, pausedClock[2], true, pausedClock[3]));
        long resumedAccumulated = pausedClock[2] + 120_000L;
        assertEquals(desiredSec + 10L, WorkoutTimerController.computeActiveElapsedSeconds(
                pausedClock[0], nowElapsed + 130_000L, resumedAccumulated, false, -1L));

        // Clamps negative and >24h inputs safely
        long[] negClock = WorkoutTimerController.computeManualAdjustedClock(-50L, nowElapsed, nowWall, false);
        assertEquals(0L, WorkoutTimerController.computeActiveElapsedSeconds(
                negClock[0], nowElapsed, negClock[2], false, negClock[3]));
        long[] overClock = WorkoutTimerController.computeManualAdjustedClock(999_999L, nowElapsed, nowWall, false);
        assertEquals(24L * 3600L - 1L, WorkoutTimerController.computeActiveElapsedSeconds(
                overClock[0], nowElapsed, overClock[2], false, overClock[3]));
    }

    @Test
    public void freshRestTimerStartsCleanlyAndDecrementsWithoutStalling() {
        long startNow = 300_000L;
        long endElapsed = WorkoutTimerController.computeFreshRestEndElapsed(90_000L, startNow);
        assertEquals(390_000L, endElapsed);

        // Immediately at start: 90s remaining
        assertEquals(90_000L, RestTimerService.computeRemainingMillis(endElapsed, startNow));
        // After 17 seconds: 73s remaining
        assertEquals(73_000L, RestTimerService.computeRemainingMillis(endElapsed, startNow + 17_000L));
        // After full 90 seconds: 0ms remaining
        assertEquals(0L, RestTimerService.computeRemainingMillis(endElapsed, startNow + 90_000L));

        // Clamps below MIN_REST_MILLIS and above MAX_REST_MILLIS
        assertEquals(startNow + WorkoutTimerController.MIN_REST_MILLIS,
                WorkoutTimerController.computeFreshRestEndElapsed(1_000L, startNow));
        assertEquals(startNow + WorkoutTimerController.MAX_REST_MILLIS,
                WorkoutTimerController.computeFreshRestEndElapsed(999_000L, startNow));
    }

    @Test
    public void computesIncrementalSyncWatermarkMonotonically() {
        long now = 1_700_000_100_000L;
        // Primera sincronización con colección vacía: retrocede margen de seguridad para no perder escrituras cercanas
        long initialEmpty = FirebaseSyncManager.computeNextWatermark(0L, 0L, 0L, now);
        assertTrue(initialEmpty > 0L && initialEmpty < now);

        // Avanza al máximo entre previo, remoto y subido
        assertEquals(5000L, FirebaseSyncManager.computeNextWatermark(2000L, 5000L, 4000L, now));
        assertEquals(6000L, FirebaseSyncManager.computeNextWatermark(2000L, 5000L, 6000L, now));
        assertEquals(7000L, FirebaseSyncManager.computeNextWatermark(7000L, 0L, 0L, now));
    }
}
