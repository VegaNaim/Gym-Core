package com.gymcore.app.ui.workout;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.gymcore.app.data.local.SetType;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class ActiveWorkoutDraftStoreTest {

    @Test
    public void serializesAndRestoresFullDraftIncludingUnmarkedTypedValues() throws Exception {
        List<ActiveWorkoutDraftStore.SetRowDraft> benchRows = Arrays.asList(
                new ActiveWorkoutDraftStore.SetRowDraft(101L, true, "80.0", "8", SetType.NORMAL.name(), "buena pausa"),
                new ActiveWorkoutDraftStore.SetRowDraft(-1L, false, "82.5", "6", SetType.DROPSET.name(), "por marcar")
        );
        List<ActiveWorkoutDraftStore.ExerciseDraft> exercises = Arrays.asList(
                new ActiveWorkoutDraftStore.ExerciseDraft("blk-1", "Press banca", 105, benchRows),
                new ActiveWorkoutDraftStore.ExerciseDraft("blk-2", "Aperturas", 60, Collections.singletonList(
                        new ActiveWorkoutDraftStore.SetRowDraft(-1L, false, "16", "12", SetType.NORMAL.name(), "")
                ))
        );

        ActiveWorkoutDraftStore.ActiveWorkoutDraft original =
                new ActiveWorkoutDraftStore.ActiveWorkoutDraft(
                        42L, 7L, "Empuje A", "HYPERTROPHY",
                        1_700_000_000_000L,
                        1_700_000_000_000L,
                        500_000L,
                        620_000L,
                        15_000L,
                        false, -1L, -1L,
                        true, "KG", exercises
                );

        String json = ActiveWorkoutDraftStore.toJson(original);
        ActiveWorkoutDraftStore.ActiveWorkoutDraft restored = ActiveWorkoutDraftStore.fromJson(json);

        assertNotNull(restored);
        assertEquals(42L, restored.sessionId);
        assertEquals(7L, restored.routineId);
        assertEquals("Empuje A", restored.sessionName);
        assertEquals("HYPERTROPHY", restored.category);
        assertEquals(15_000L, restored.accumulatedPausedMs);
        assertTrue(restored.modifiedRoutine);
        assertEquals("KG", restored.weightUnit);
        assertEquals(2, restored.exercises.size());

        ActiveWorkoutDraftStore.ExerciseDraft restoredBench = restored.exercises.get(0);
        assertEquals("blk-1", restoredBench.blockId);
        assertEquals("Press banca", restoredBench.name);
        assertEquals(105, restoredBench.restSeconds);
        assertEquals(2, restoredBench.rows.size());
        assertTrue(restoredBench.rows.get(0).completed);
        assertEquals(101L, restoredBench.rows.get(0).setLogId);
        assertFalse(restoredBench.rows.get(1).completed);
        assertEquals("82.5", restoredBench.rows.get(1).weightText);
        assertEquals("6", restoredBench.rows.get(1).repsText);
        assertEquals(SetType.DROPSET.name(), restoredBench.rows.get(1).setType);
        assertEquals("por marcar", restoredBench.rows.get(1).notes);
    }

    @Test
    public void applyLiveRoutineEditsReordersRenamesAndAddsWithoutLosingLoggedOrUnmarkedValues() {
        ActiveWorkoutDraftStore.ExerciseDraft exA = new ActiveWorkoutDraftStore.ExerciseDraft(
                "blk-a", "Press banca", 120, Arrays.asList(
                new ActiveWorkoutDraftStore.SetRowDraft(101L, true, "80.0", "8", SetType.NORMAL.name(), ""),
                new ActiveWorkoutDraftStore.SetRowDraft(102L, true, "80.0", "7", SetType.NORMAL.name(), ""),
                new ActiveWorkoutDraftStore.SetRowDraft(-1L, false, "82.5", "6", SetType.FAILURE.name(), "borrador")
        ));
        ActiveWorkoutDraftStore.ExerciseDraft exB = new ActiveWorkoutDraftStore.ExerciseDraft(
                "blk-b", "Press inclinado", 90, Collections.singletonList(
                new ActiveWorkoutDraftStore.SetRowDraft(-1L, false, "30", "10", SetType.NORMAL.name(), "")
        ));
        ActiveWorkoutDraftStore.ExerciseDraft exC = new ActiveWorkoutDraftStore.ExerciseDraft(
                "blk-c", "Fondos", 75, Collections.singletonList(
                new ActiveWorkoutDraftStore.SetRowDraft(301L, true, "15.0", "10", SetType.NORMAL.name(), "")
        ));

        ActiveWorkoutDraftStore.ActiveWorkoutDraft draft =
                new ActiveWorkoutDraftStore.ActiveWorkoutDraft(
                        10L, 3L, "Pecho", "STRENGTH",
                        1_700_000_000_000L, 1_700_000_000_000L, 100_000L, 200_000L,
                        0L, false, -1L, -1L, false, "KG",
                        Arrays.asList(exA, exB, exC)
                );

        // Reorder B before A, rename A, remove C, add D
        List<ActiveWorkoutDraftStore.LiveEditItem> edits = Arrays.asList(
                new ActiveWorkoutDraftStore.LiveEditItem("blk-b", "Press inclinado", 90),
                new ActiveWorkoutDraftStore.LiveEditItem("blk-a", "Press banca plano", 120),
                new ActiveWorkoutDraftStore.LiveEditItem(null, "Cruces en polea", 60)
        );

        ActiveWorkoutDraftStore.LiveEditResult result =
                ActiveWorkoutDraftStore.applyLiveRoutineEdits(draft, "Pecho pesado", edits);

        assertTrue(result.structureChanged);
        assertTrue(result.updatedDraft.modifiedRoutine);
        assertEquals("Pecho pesado", result.updatedDraft.sessionName);
        assertEquals(3, result.updatedDraft.exercises.size());

        // Exercise B moved to index 0 keeping its unmarked typed draft intact
        ActiveWorkoutDraftStore.ExerciseDraft out0 = result.updatedDraft.exercises.get(0);
        assertEquals("blk-b", out0.blockId);
        assertEquals("30", out0.rows.get(0).weightText);
        assertEquals("10", out0.rows.get(0).repsText);

        // Exercise A moved to index 1 and renamed keeping both logged Room sets AND unmarked draft row
        ActiveWorkoutDraftStore.ExerciseDraft out1 = result.updatedDraft.exercises.get(1);
        assertEquals("blk-a", out1.blockId);
        assertEquals("Press banca plano", out1.name);
        assertEquals(3, out1.rows.size());
        assertEquals(101L, out1.rows.get(0).setLogId);
        assertEquals(102L, out1.rows.get(1).setLogId);
        assertFalse(out1.rows.get(2).completed);
        assertEquals("82.5", out1.rows.get(2).weightText);
        assertEquals("6", out1.rows.get(2).repsText);
        assertEquals("borrador", out1.rows.get(2).notes);

        // Newly added exercise D at index 2
        ActiveWorkoutDraftStore.ExerciseDraft out2 = result.updatedDraft.exercises.get(2);
        assertEquals("Cruces en polea", out2.name);
        assertEquals(60, out2.restSeconds);

        // Rename & deleted completed set tracking for Room sync
        assertEquals(1, result.renamedExercises.size());
        assertEquals("Press banca", result.renamedExercises.get(0).oldName);
        assertEquals("Press banca plano", result.renamedExercises.get(0).newName);
        assertEquals(Collections.singletonList(301L), result.deletedCompletedSetIds);
    }

    @Test
    public void removeSpecificSetPreservesRemainingRowsInOrderForRenumbering() {
        java.util.List<ActiveWorkoutDraftStore.SetRowDraft> rows = java.util.Arrays.asList(
                new ActiveWorkoutDraftStore.SetRowDraft(1L, true, "20", "10", "NORMAL", "primera"),
                new ActiveWorkoutDraftStore.SetRowDraft(2L, true, "25", "8", "NORMAL", "segunda"),
                new ActiveWorkoutDraftStore.SetRowDraft(3L, false, "30", "6", "NORMAL", "tercera")
        );

        // Remove Set 1 (index 0) -> remaining are Set 2 and Set 3 in exact order
        java.util.List<ActiveWorkoutDraftStore.SetRowDraft> afterRemoveFirst =
                WorkoutExerciseListController.removeSetAtAndKeepOrder(rows, 0);
        assertEquals(2, afterRemoveFirst.size());
        assertEquals("25", afterRemoveFirst.get(0).weightText);
        assertEquals("30", afterRemoveFirst.get(1).weightText);

        // Remove Set 2 (index 1) -> remaining are Set 1 and Set 3 in exact order
        java.util.List<ActiveWorkoutDraftStore.SetRowDraft> afterRemoveSecond =
                WorkoutExerciseListController.removeSetAtAndKeepOrder(rows, 1);
        assertEquals(2, afterRemoveSecond.size());
        assertEquals("20", afterRemoveSecond.get(0).weightText);
        assertEquals("30", afterRemoveSecond.get(1).weightText);
    }

    @Test
    public void pauseAndResumeFreezeElapsedAndResumeAccurately() {
        long startWall = 1_700_000_000_000L;
        long startElapsed = 100_000L;

        ActiveWorkoutDraftStore.ActiveWorkoutDraft running =
                new ActiveWorkoutDraftStore.ActiveWorkoutDraft(
                        5L, -1L, "Libre", "",
                        startWall, startWall, startElapsed, startElapsed,
                        0L, false, -1L, -1L, false, "KG", Collections.emptyList()
                );

        // After 120 seconds running
        assertEquals(120L, ActiveWorkoutDraftStore.computeElapsedSeconds(
                running, startElapsed + 120_000L, startWall + 120_000L));

        // Pause at t = 120s
        ActiveWorkoutDraftStore.ActiveWorkoutDraft paused = ActiveWorkoutDraftStore.withPaused(
                running, startElapsed + 120_000L, startWall + 120_000L);
        assertTrue(paused.paused);

        // 5 minutes pass while paused -> elapsed stays frozen at 120s
        assertEquals(120L, ActiveWorkoutDraftStore.computeElapsedSeconds(
                paused, startElapsed + 420_000L, startWall + 420_000L));

        // Resume at t = 420s -> 300s pause accumulated
        ActiveWorkoutDraftStore.ActiveWorkoutDraft resumed = ActiveWorkoutDraftStore.withResumed(
                paused, startElapsed + 420_000L, startWall + 420_000L);
        assertFalse(resumed.paused);
        assertEquals(300_000L, resumed.accumulatedPausedMs);

        // 45 seconds after resuming -> 165s active elapsed
        assertEquals(165L, ActiveWorkoutDraftStore.computeElapsedSeconds(
                resumed, startElapsed + 465_000L, startWall + 465_000L));
    }

    @Test
    public void minimizeAndRestoreSurvivesProcessKillAndDeviceRebootWhileRunning() throws Exception {
        long startWall = 1_700_000_000_000L;
        long startElapsed = 500_000L;

        ActiveWorkoutDraftStore.ActiveWorkoutDraft minimized =
                new ActiveWorkoutDraftStore.ActiveWorkoutDraft(
                        88L, 2L, "Pierna", "STRENGTH",
                        startWall, startWall, startElapsed, startElapsed + 180_000L,
                        0L, false, -1L, -1L, false, "KG",
                        Collections.singletonList(new ActiveWorkoutDraftStore.ExerciseDraft(
                                "sq-1", "Sentadilla", 150,
                                Collections.singletonList(new ActiveWorkoutDraftStore.SetRowDraft(
                                        -1L, false, "100", "5", SetType.NORMAL.name(), ""
                                ))
                        ))
                );

        // Simulate app process kill via JSON persistence round-trip
        ActiveWorkoutDraftStore.ActiveWorkoutDraft reloaded =
                ActiveWorkoutDraftStore.fromJson(ActiveWorkoutDraftStore.toJson(minimized));
        assertNotNull(reloaded);

        // Simulate device reboot: elapsedRealtime resets to 25_000ms while 10 minutes passed in wall time
        long afterRebootElapsed = 25_000L;
        long afterRebootWall = startWall + 600_000L;

        assertTrue(ActiveWorkoutDraftStore.didDeviceReboot(reloaded, afterRebootElapsed));
        ActiveWorkoutDraftStore.ActiveWorkoutDraft reanchored =
                ActiveWorkoutDraftStore.reanchorIfRebooted(reloaded, afterRebootElapsed, afterRebootWall);

        assertEquals(600L, ActiveWorkoutDraftStore.computeElapsedSeconds(
                reanchored, afterRebootElapsed, afterRebootWall));
        // Advances smoothly after reboot
        assertEquals(630L, ActiveWorkoutDraftStore.computeElapsedSeconds(
                reanchored, afterRebootElapsed + 30_000L, afterRebootWall + 30_000L));
        // Unmarked values survived kill + reboot
        assertEquals("100", reanchored.exercises.get(0).rows.get(0).weightText);
        assertEquals("5", reanchored.exercises.get(0).rows.get(0).repsText);
    }

    @Test
    public void minimizeAndRestoreSurvivesDeviceRebootWhilePaused() {
        long startWall = 1_700_000_000_000L;
        long startElapsed = 500_000L;

        ActiveWorkoutDraftStore.ActiveWorkoutDraft running =
                new ActiveWorkoutDraftStore.ActiveWorkoutDraft(
                        99L, 4L, "Espalda", "",
                        startWall, startWall, startElapsed, startElapsed,
                        0L, false, -1L, -1L, false, "KG", Collections.emptyList()
                );

        // Pause after 200 seconds
        ActiveWorkoutDraftStore.ActiveWorkoutDraft paused = ActiveWorkoutDraftStore.withPaused(
                running, startElapsed + 200_000L, startWall + 200_000L);

        // Reboot occurs 15 minutes later while still paused
        long afterRebootElapsed = 15_000L;
        long afterRebootWall = startWall + 1_100_000L;
        ActiveWorkoutDraftStore.ActiveWorkoutDraft reanchored =
                ActiveWorkoutDraftStore.reanchorIfRebooted(paused, afterRebootElapsed, afterRebootWall);

        assertTrue(reanchored.paused);
        assertEquals(200L, ActiveWorkoutDraftStore.computeElapsedSeconds(
                reanchored, afterRebootElapsed, afterRebootWall));

        // Resume 10 seconds later and train for 40 seconds -> 240s total active time
        ActiveWorkoutDraftStore.ActiveWorkoutDraft resumed =
                ActiveWorkoutDraftStore.withResumed(reanchored, afterRebootElapsed + 10_000L, afterRebootWall + 10_000L);
        assertEquals(240L, ActiveWorkoutDraftStore.computeElapsedSeconds(
                resumed, afterRebootElapsed + 50_000L, afterRebootWall + 50_000L));
    }
}
