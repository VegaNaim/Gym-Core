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
