package com.gymcore.app.util

import com.gymcore.app.data.local.SetLogEntity
import com.gymcore.app.data.local.SetType
import com.gymcore.app.util.PastSessionEditorEngine.EditedExerciseBlock
import com.gymcore.app.util.PastSessionEditorEngine.EditedSessionPayload
import com.gymcore.app.util.PastSessionEditorEngine.EditedSetItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class PastSessionEditorEngineTest {

    @Test
    fun parsesAndFormatsDurationsAcrossHmsMmSsMinutesAndEndTime() {
        assertEquals(3930L, PastSessionEditorEngine.parseDurationToSeconds("01:05:30", 0L))
        assertEquals(2700L, PastSessionEditorEngine.parseDurationToSeconds("45:00", 0L))
        assertEquals(3600L, PastSessionEditorEngine.parseDurationToSeconds("60", 0L))
        assertEquals(1800L, PastSessionEditorEngine.parseDurationToSeconds("invalid", 1800L))
        assertEquals("01:05:30", PastSessionEditorEngine.formatDurationHms(3930L))

        val start = 1_760_000_000_000L
        val end = start + (52L * 60L * 1000L)
        assertEquals(3120L, PastSessionEditorEngine.computeDurationSecondsFromEnd(start, end))
        assertEquals(0L, PastSessionEditorEngine.computeDurationSecondsFromEnd(start, start - 5000L))
    }

    @Test
    fun synchronizesStartDurationAndEndWithoutChangingTheFixedValue() {
        val calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(2025, Calendar.JANUARY, 2, 1, 0, 0)
        }
        val fixedEnd = calendar.timeInMillis

        val newDurationSeconds = 2L * 60L * 60L
        val recalculatedStart = PastSessionEditorEngine.computeStartTimestampFromEnd(fixedEnd, newDurationSeconds)
        assertEquals(fixedEnd, PastSessionEditorEngine.computeEndTimestampFromStart(recalculatedStart, newDurationSeconds))
        calendar.timeInMillis = recalculatedStart
        assertEquals(Calendar.JANUARY, calendar.get(Calendar.MONTH))
        assertEquals(1, calendar.get(Calendar.DAY_OF_MONTH))
        assertEquals(23, calendar.get(Calendar.HOUR_OF_DAY))

        val start = calendar.timeInMillis
        calendar.timeInMillis = start
        calendar.add(Calendar.HOUR_OF_DAY, 3)
        val pickedEnd = calendar.timeInMillis
        assertEquals(3L * 60L * 60L, PastSessionEditorEngine.computeDurationSecondsFromEnd(start, pickedEnd))
        assertEquals(0L, PastSessionEditorEngine.computeDurationSecondsFromEnd(start, start - 1000L))

        val fixedDurationSeconds = 45L * 60L
        val changedStart = start + (30L * 60L * 1000L)
        val recalculatedEnd = PastSessionEditorEngine.computeEndTimestampFromStart(changedStart, fixedDurationSeconds)
        assertEquals(fixedDurationSeconds, PastSessionEditorEngine.computeDurationSecondsFromEnd(changedStart, recalculatedEnd))
        assertEquals(changedStart + fixedDurationSeconds * 1000L, recalculatedEnd)
    }

    @Test
    fun plansExactAtomicDiffForRenameReorderAddAndDeleteSetsAndExercises() {
        val s1 = makeSet(10L, 1L, "Press banca", 1, 80.0, 8, SetType.NORMAL, true, false)
        val s2 = makeSet(11L, 1L, "Press banca", 2, 82.5, 6, SetType.NORMAL, true, false)
        val s3 = makeSet(12L, 1L, "Remo con barra", 1, 70.0, 10, SetType.NORMAL, true, false)

        val deleted = makeSet(13L, 1L, "Borrado", 1, 50.0, 10, SetType.NORMAL, true, true)
        val grouped = PastSessionEditorEngine.groupSetsIntoExerciseBlocks(listOf(s1, s2, s3, deleted))
        assertEquals(2, grouped.size)
        assertEquals("Press banca", grouped[0].exerciseName)
        assertEquals(2, grouped[0].sets.size)

        val renamedBench = EditedExerciseBlock(
            "Press de banca plano",
            listOf(
                EditedSetItem(10L, 85.0, 8, SetType.FAILURE.name, true, "Corregido"),
                EditedSetItem(-1L, 85.0, 6, SetType.DROPSET.name, true, "Nueva serie")
            )
        )
        val addedCurl = EditedExerciseBlock(
            "Curl martillo",
            listOf(EditedSetItem(-1L, 16.0, 12, SetType.NORMAL.name, true, ""))
        )

        val payload = EditedSessionPayload(
            1L, "Torso editado", "Fuerza", 1_760_000_000_000L, 3300L,
            listOf(renamedBench, addedCurl)
        )

        val plan = PastSessionEditorEngine.planDiff(listOf(s1, s2, s3), payload)

        assertEquals(1, plan.updates.size)
        assertEquals(10L, plan.updates[0].setId)
        assertEquals("Press de banca plano", plan.updates[0].exerciseName)
        assertEquals(85.0, plan.updates[0].weightKg, 0.0001)
        assertEquals("FAILURE", plan.updates[0].setType)

        assertEquals(2, plan.inserts.size)
        assertEquals(2, plan.inserts[0].setNumber)
        assertEquals("Curl martillo", plan.inserts[1].exerciseName)

        assertEquals(2, plan.softDeleteSetIds.size)
        assertTrue(plan.softDeleteSetIds.contains(11L))
        assertTrue(plan.softDeleteSetIds.contains(12L))

        assertTrue(plan.affectedExercises.contains("Press banca"))
        assertTrue(plan.affectedExercises.contains("Press de banca plano"))
        assertTrue(plan.affectedExercises.contains("Remo con barra"))
        assertTrue(plan.affectedExercises.contains("Curl martillo"))
    }

    @Test
    fun recalculatesPersonalRecordsAfterHistoricalWeightCorrectionExcludingWarmups() {
        val baseline = makeSet(1L, 1L, "Press de banca plano", 1, 80.0, 5, SetType.NORMAL, true, false)
        val editedUp = makeSet(2L, 2L, "Press de banca plano", 1, 90.0, 5, SetType.NORMAL, true, false)
        val warmup = makeSet(3L, 2L, "Press de banca plano", 2, 150.0, 10, SetType.WARMUP, true, false)

        val prUp = PastSessionEditorEngine.recomputeExercisePrSummary(
            "Press de banca plano", 2L, listOf(baseline, editedUp, warmup)
        )
        assertTrue(prUp.sessionHoldsPr)
        assertEquals(90.0, prUp.bestWeightKg, 0.001)

        val editedDown = makeSet(2L, 2L, "Press de banca plano", 1, 75.0, 5, SetType.NORMAL, true, false)
        val prDown = PastSessionEditorEngine.recomputeExercisePrSummary(
            "Press de banca plano", 2L, listOf(baseline, editedDown)
        )
        assertFalse(prDown.sessionHoldsPr)
        assertEquals(80.0, prDown.bestWeightKg, 0.001)
    }

    private fun makeSet(
        id: Long, sessionId: Long, name: String, setNum: Int,
        weightKg: Double, reps: Int, type: SetType,
        completed: Boolean, deleted: Boolean
    ): SetLogEntity = SetLogEntity().apply {
        this.id = id
        this.sessionId = sessionId
        this.exerciseName = name
        this.setNumber = setNum
        this.weightKg = weightKg
        this.reps = reps
        this.setType = type.name
        this.isCompleted = completed
        this.isDeleted = deleted
    }
}
