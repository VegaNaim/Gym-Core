package com.gymcore.app.service;

import com.gymcore.app.ui.workout.ActiveWorkoutDraftStore;

import org.junit.Test;

import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ActiveSessionNotificationHelperTest {

    @Test
    public void chronometerTimestamps_computeAscendingAndCountdownAccurately() {
        long nowWall = 1_700_000_000_000L;
        assertEquals(nowWall - 125_000L,
                ActiveSessionNotificationHelper.computeAscendingChronometerBaseWallMs(nowWall, 125_000L));
        assertEquals(nowWall + 90_000L,
                ActiveSessionNotificationHelper.computeCountdownChronometerTargetWallMs(nowWall, 90_000L));
    }

    @Test
    public void formatRestMmSs_formatsCeiledSecondsCleanly() {
        assertEquals("00:00", ActiveSessionNotificationHelper.formatRestMmSs(0L));
        assertEquals("01:30", ActiveSessionNotificationHelper.formatRestMmSs(90_000L));
        assertEquals("00:15", ActiveSessionNotificationHelper.formatRestMmSs(14_200L));
    }

    @Test
    public void toggleDraftPause_pausesAndResumesAccumulatingPausedDuration() {
        ActiveWorkoutDraftStore.ActiveWorkoutDraft runningDraft =
                new ActiveWorkoutDraftStore.ActiveWorkoutDraft(
                        42L, 7L, "Torso Fuerza", "STRENGTH",
                        1_700_000_000_000L, 1_700_000_000_000L,
                        10_000L, 70_000L, 0L,
                        false, -1L, -1L, false, "KG", Collections.emptyList());

        // Pause at elapsedRealtime = 130_000 (120s active)
        ActiveWorkoutDraftStore.ActiveWorkoutDraft paused =
                ActiveSessionNotificationHelper.toggleDraftPause(
                        runningDraft, 130_000L, 1_700_000_120_000L);
        assertTrue(paused.paused);
        assertEquals(130_000L, paused.pausedAtElapsedRealtimeMs);
        assertEquals(0L, paused.accumulatedPausedMs);

        // Resume 45s later at elapsedRealtime = 175_000
        ActiveWorkoutDraftStore.ActiveWorkoutDraft resumed =
                ActiveSessionNotificationHelper.toggleDraftPause(
                        paused, 175_000L, 1_700_000_165_000L);
        assertFalse(resumed.paused);
        assertEquals(-1L, resumed.pausedAtElapsedRealtimeMs);
        assertEquals(45_000L, resumed.accumulatedPausedMs);
        assertEquals(120L, ActiveWorkoutDraftStore.computeElapsedSeconds(
                resumed, 175_000L, 1_700_000_165_000L));
    }
}
