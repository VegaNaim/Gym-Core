package com.gymcore.app.ui.workout

import com.gymcore.app.data.local.SetType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActiveWorkoutDraftStoreTest {

    @Test
    fun serializesAndRestoresFullDraftIncludingUnmarkedTypedValues() {
        val benchRows = listOf(
            ActiveWorkoutDraftStore.SetRowDraft(101L, true, "80.0", "8", SetType.NORMAL.name, "buena pausa"),
            ActiveWorkoutDraftStore.SetRowDraft(-1L, false, "82.5", "6", SetType.DROPSET.name, "por marcar")
        )
        val exercises = listOf(
            ActiveWorkoutDraftStore.ExerciseDraft("blk-1", "Press banca", 105, benchRows),
            ActiveWorkoutDraftStore.ExerciseDraft(
                "blk-2", "Aperturas", 60,
                listOf(ActiveWorkoutDraftStore.SetRowDraft(-1L, false, "16", "12", SetType.NORMAL.name, ""))
            )
        )

        val original = ActiveWorkoutDraftStore.ActiveWorkoutDraft(
            42L, 7L, "Empuje A", "HYPERTROPHY",
            1_700_000_000_000L, 1_700_000_000_000L,
            500_000L, 620_000L, 15_000L,
            false, -1L, -1L, true, "KG", exercises
        )

        val json = ActiveWorkoutDraftStore.toJson(original)
        val restored = ActiveWorkoutDraftStore.fromJson(json)

        assertNotNull(restored)
        assertEquals(42L, restored!!.sessionId)
        assertEquals(7L, restored.routineId)
        assertEquals("Empuje A", restored.sessionName)
        assertEquals("HYPERTROPHY", restored.category)
        assertEquals(15_000L, restored.accumulatedPausedMs)
        assertTrue(restored.modifiedRoutine)
        assertEquals("KG", restored.weightUnit)
        assertEquals(2, restored.exercises.size)

        val restoredBench = restored.exercises[0]
        assertEquals("blk-1", restoredBench.blockId)
        assertEquals("Press banca", restoredBench.name)
        assertEquals(105, restoredBench.restSeconds)
        assertEquals(2, restoredBench.rows.size)
        assertTrue(restoredBench.rows[0].completed)
        assertEquals(101L, restoredBench.rows[0].setLogId)
        assertFalse(restoredBench.rows[1].completed)
        assertEquals("82.5", restoredBench.rows[1].weightText)
        assertEquals("6", restoredBench.rows[1].repsText)
        assertEquals(SetType.DROPSET.name, restoredBench.rows[1].setType)
        assertEquals("por marcar", restoredBench.rows[1].notes)
    }

    @Test
    fun applyLiveRoutineEditsReordersRenamesAndAddsWithoutLosingLoggedOrUnmarkedValues() {
        val exA = ActiveWorkoutDraftStore.ExerciseDraft(
            "blk-a", "Press banca", 120,
            listOf(
                ActiveWorkoutDraftStore.SetRowDraft(101L, true, "80.0", "8", SetType.NORMAL.name, ""),
                ActiveWorkoutDraftStore.SetRowDraft(102L, true, "80.0", "7", SetType.NORMAL.name, ""),
                ActiveWorkoutDraftStore.SetRowDraft(-1L, false, "82.5", "6", SetType.FAILURE.name, "borrador")
            )
        )
        val exB = ActiveWorkoutDraftStore.ExerciseDraft(
            "blk-b", "Press inclinado", 90,
            listOf(ActiveWorkoutDraftStore.SetRowDraft(-1L, false, "30", "10", SetType.NORMAL.name, ""))
        )
        val exC = ActiveWorkoutDraftStore.ExerciseDraft(
            "blk-c", "Fondos", 75,
            listOf(ActiveWorkoutDraftStore.SetRowDraft(301L, true, "15.0", "10", SetType.NORMAL.name, ""))
        )

        val draft = ActiveWorkoutDraftStore.ActiveWorkoutDraft(
            10L, 3L, "Pecho", "STRENGTH",
            1_700_000_000_000L, 1_700_000_000_000L, 100_000L, 200_000L,
            0L, false, -1L, -1L, false, "KG", listOf(exA, exB, exC)
        )

        val edits = listOf(
            ActiveWorkoutDraftStore.LiveEditItem("blk-b", "Press inclinado", 90),
            ActiveWorkoutDraftStore.LiveEditItem("blk-a", "Press banca plano", 120),
            ActiveWorkoutDraftStore.LiveEditItem(null, "Cruces en polea", 60)
        )

        val result = ActiveWorkoutDraftStore.applyLiveRoutineEdits(draft, "Pecho pesado", edits)

        assertTrue(result.structureChanged)
        assertTrue(result.updatedDraft.modifiedRoutine)
        assertEquals("Pecho pesado", result.updatedDraft.sessionName)
        assertEquals(3, result.updatedDraft.exercises.size)

        val out0 = result.updatedDraft.exercises[0]
        assertEquals("blk-b", out0.blockId)
        assertEquals("30", out0.rows[0].weightText)
        assertEquals("10", out0.rows[0].repsText)

        val out1 = result.updatedDraft.exercises[1]
        assertEquals("blk-a", out1.blockId)
        assertEquals("Press banca plano", out1.name)
        assertEquals(3, out1.rows.size)
        assertEquals(101L, out1.rows[0].setLogId)
        assertEquals(102L, out1.rows[1].setLogId)
        assertFalse(out1.rows[2].completed)
        assertEquals("82.5", out1.rows[2].weightText)
        assertEquals("6", out1.rows[2].repsText)
        assertEquals("borrador", out1.rows[2].notes)

        val out2 = result.updatedDraft.exercises[2]
        assertEquals("Cruces en polea", out2.name)
        assertEquals(60, out2.restSeconds)

        assertEquals(1, result.renamedExercises.size)
        assertEquals("Press banca", result.renamedExercises[0].oldName)
        assertEquals("Press banca plano", result.renamedExercises[0].newName)
        assertEquals(listOf(301L), result.deletedCompletedSetIds)
    }

    @Test
    fun removeSpecificSetPreservesRemainingRowsInOrderForRenumbering() {
        val rows = listOf(
            ActiveWorkoutDraftStore.SetRowDraft(1L, true, "20", "10", "NORMAL", "primera"),
            ActiveWorkoutDraftStore.SetRowDraft(2L, true, "25", "8", "NORMAL", "segunda"),
            ActiveWorkoutDraftStore.SetRowDraft(3L, false, "30", "6", "NORMAL", "tercera")
        )

        val afterRemoveFirst = WorkoutExerciseListController.removeSetAtAndKeepOrder(rows, 0)
        assertEquals(2, afterRemoveFirst.size)
        assertEquals("25", afterRemoveFirst[0].weightText)
        assertEquals("30", afterRemoveFirst[1].weightText)

        val afterRemoveSecond = WorkoutExerciseListController.removeSetAtAndKeepOrder(rows, 1)
        assertEquals(2, afterRemoveSecond.size)
        assertEquals("20", afterRemoveSecond[0].weightText)
        assertEquals("30", afterRemoveSecond[1].weightText)
    }

    @Test
    fun pauseAndResumeFreezeElapsedAndResumeAccurately() {
        val startWall = 1_700_000_000_000L
        val startElapsed = 100_000L

        val running = ActiveWorkoutDraftStore.ActiveWorkoutDraft(
            5L, -1L, "Libre", "",
            startWall, startWall, startElapsed, startElapsed,
            0L, false, -1L, -1L, false, "KG", emptyList()
        )

        assertEquals(120L, ActiveWorkoutDraftStore.computeElapsedSeconds(running, startElapsed + 120_000L, startWall + 120_000L))

        val paused = ActiveWorkoutDraftStore.withPaused(running, startElapsed + 120_000L, startWall + 120_000L)
        assertTrue(paused.paused)

        assertEquals(120L, ActiveWorkoutDraftStore.computeElapsedSeconds(paused, startElapsed + 420_000L, startWall + 420_000L))

        val resumed = ActiveWorkoutDraftStore.withResumed(paused, startElapsed + 420_000L, startWall + 420_000L)
        assertFalse(resumed.paused)
        assertEquals(300_000L, resumed.accumulatedPausedMs)

        assertEquals(165L, ActiveWorkoutDraftStore.computeElapsedSeconds(resumed, startElapsed + 465_000L, startWall + 465_000L))
    }

    @Test
    fun minimizeAndRestoreSurvivesProcessKillAndDeviceRebootWhileRunning() {
        val startWall = 1_700_000_000_000L
        val startElapsed = 500_000L

        val minimized = ActiveWorkoutDraftStore.ActiveWorkoutDraft(
            88L, 2L, "Pierna", "STRENGTH",
            startWall, startWall, startElapsed, startElapsed + 180_000L,
            0L, false, -1L, -1L, false, "KG",
            listOf(
                ActiveWorkoutDraftStore.ExerciseDraft(
                    "sq-1", "Sentadilla", 150,
                    listOf(ActiveWorkoutDraftStore.SetRowDraft(-1L, false, "100", "5", SetType.NORMAL.name, ""))
                )
            )
        )

        val reloaded = ActiveWorkoutDraftStore.fromJson(ActiveWorkoutDraftStore.toJson(minimized))
        assertNotNull(reloaded)

        val afterRebootElapsed = 25_000L
        val afterRebootWall = startWall + 600_000L

        assertTrue(ActiveWorkoutDraftStore.didDeviceReboot(reloaded!!, afterRebootElapsed))
        val reanchored = ActiveWorkoutDraftStore.reanchorIfRebooted(reloaded, afterRebootElapsed, afterRebootWall)

        assertEquals(600L, ActiveWorkoutDraftStore.computeElapsedSeconds(reanchored, afterRebootElapsed, afterRebootWall))
        assertEquals(630L, ActiveWorkoutDraftStore.computeElapsedSeconds(reanchored, afterRebootElapsed + 30_000L, afterRebootWall + 30_000L))
        assertEquals("100", reanchored.exercises[0].rows[0].weightText)
        assertEquals("5", reanchored.exercises[0].rows[0].repsText)
    }

    @Test
    fun minimizeAndRestoreSurvivesDeviceRebootWhilePaused() {
        val startWall = 1_700_000_000_000L
        val startElapsed = 500_000L

        val running = ActiveWorkoutDraftStore.ActiveWorkoutDraft(
            99L, 4L, "Espalda", "",
            startWall, startWall, startElapsed, startElapsed,
            0L, false, -1L, -1L, false, "KG", emptyList()
        )

        val paused = ActiveWorkoutDraftStore.withPaused(running, startElapsed + 200_000L, startWall + 200_000L)

        val afterRebootElapsed = 15_000L
        val afterRebootWall = startWall + 1_100_000L
        val reanchored = ActiveWorkoutDraftStore.reanchorIfRebooted(paused, afterRebootElapsed, afterRebootWall)

        assertTrue(reanchored.paused)
        assertEquals(200L, ActiveWorkoutDraftStore.computeElapsedSeconds(reanchored, afterRebootElapsed, afterRebootWall))

        val resumed = ActiveWorkoutDraftStore.withResumed(reanchored, afterRebootElapsed + 10_000L, afterRebootWall + 10_000L)
        assertEquals(240L, ActiveWorkoutDraftStore.computeElapsedSeconds(resumed, afterRebootElapsed + 50_000L, afterRebootWall + 50_000L))
    }
}
