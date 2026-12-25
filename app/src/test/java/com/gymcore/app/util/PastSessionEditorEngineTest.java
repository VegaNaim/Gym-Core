package com.gymcore.app.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.gymcore.app.data.local.SetLogEntity;
import com.gymcore.app.data.local.SetType;
import com.gymcore.app.util.PastSessionEditorEngine.EditedExerciseBlock;
import com.gymcore.app.util.PastSessionEditorEngine.EditedSessionPayload;
import com.gymcore.app.util.PastSessionEditorEngine.EditedSetItem;
import com.gymcore.app.util.PastSessionEditorEngine.ExercisePrSummary;
import com.gymcore.app.util.PastSessionEditorEngine.SessionDiffPlan;

import org.junit.Test;

import java.util.Calendar;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.TimeZone;

public class PastSessionEditorEngineTest {

    @Test
    public void parsesAndFormatsDurationsAcrossHmsMmSsMinutesAndEndTime() {
        assertEquals(3930L, PastSessionEditorEngine.parseDurationToSeconds("01:05:30", 0L));
        assertEquals(2700L, PastSessionEditorEngine.parseDurationToSeconds("45:00", 0L));
        assertEquals(3600L, PastSessionEditorEngine.parseDurationToSeconds("60", 0L));
        assertEquals(1800L, PastSessionEditorEngine.parseDurationToSeconds("invalid", 1800L));
        assertEquals("01:05:30", PastSessionEditorEngine.formatDurationHms(3930L));

        long start = 1_760_000_000_000L;
        long end = start + (52L * 60L * 1000L);
        assertEquals(3120L, PastSessionEditorEngine.computeDurationSecondsFromEnd(start, end));
        assertEquals(0L, PastSessionEditorEngine.computeDurationSecondsFromEnd(start, start - 5000L));
    }

    @Test
    public void synchronizesStartDurationAndEndWithoutChangingTheFixedValue() {
        Calendar calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        calendar.clear();
        calendar.set(2025, Calendar.JANUARY, 2, 1, 0, 0);
        long fixedEnd = calendar.getTimeInMillis();

        long newDurationSeconds = 2L * 60L * 60L;
        long recalculatedStart = PastSessionEditorEngine.computeStartTimestampFromEnd(
                fixedEnd, newDurationSeconds);
        assertEquals(fixedEnd, PastSessionEditorEngine.computeEndTimestampFromStart(
                recalculatedStart, newDurationSeconds));
        calendar.setTimeInMillis(recalculatedStart);
        assertEquals(Calendar.JANUARY, calendar.get(Calendar.MONTH));
        assertEquals(1, calendar.get(Calendar.DAY_OF_MONTH));
        assertEquals(23, calendar.get(Calendar.HOUR_OF_DAY));

        long start = calendar.getTimeInMillis();
        calendar.setTimeInMillis(start);
        calendar.add(Calendar.HOUR_OF_DAY, 3);
        long pickedEnd = calendar.getTimeInMillis();
        assertEquals(3L * 60L * 60L,
                PastSessionEditorEngine.computeDurationSecondsFromEnd(start, pickedEnd));
        assertEquals(0L, PastSessionEditorEngine.computeDurationSecondsFromEnd(
                start, start - 1000L));

        long fixedDurationSeconds = 45L * 60L;
        long changedStart = start + (30L * 60L * 1000L);
        long recalculatedEnd = PastSessionEditorEngine.computeEndTimestampFromStart(
                changedStart, fixedDurationSeconds);
        assertEquals(fixedDurationSeconds,
                PastSessionEditorEngine.computeDurationSecondsFromEnd(changedStart, recalculatedEnd));
        assertEquals(changedStart + fixedDurationSeconds * 1000L, recalculatedEnd);
    }

    @Test
    public void plansExactAtomicDiffForRenameReorderAddAndDeleteSetsAndExercises() {
        SetLogEntity s1 = makeSet(10L, 1L, "Press banca", 1, 80.0, 8, SetType.NORMAL, true, false);
        SetLogEntity s2 = makeSet(11L, 1L, "Press banca", 2, 82.5, 6, SetType.NORMAL, true, false);
        SetLogEntity s3 = makeSet(12L, 1L, "Remo con barra", 1, 70.0, 10, SetType.NORMAL, true, false);

        // Verify grouping ignores deleted rows and preserves insertion order
        SetLogEntity deleted = makeSet(13L, 1L, "Borrado", 1, 50.0, 10, SetType.NORMAL, true, true);
        List<EditedExerciseBlock> grouped = PastSessionEditorEngine.groupSetsIntoExerciseBlocks(
                Arrays.asList(s1, s2, s3, deleted));
        assertEquals(2, grouped.size());
        assertEquals("Press banca", grouped.get(0).exerciseName);
        assertEquals(2, grouped.get(0).sets.size());

        // Edit session:
        // - Rename "Press banca" -> "Press de banca plano", update s1, delete s2, insert new set
        // - Remove "Remo con barra" (s3 soft-deleted)
        // - Add brand new exercise "Curl martillo" with 1 set
        EditedExerciseBlock renamedBench = new EditedExerciseBlock("Press de banca plano", Arrays.asList(
                new EditedSetItem(10L, 85.0, 8, SetType.FAILURE.name(), true, "Corregido"),
                new EditedSetItem(-1L, 85.0, 6, SetType.DROPSET.name(), true, "Nueva serie")
        ));
        EditedExerciseBlock addedCurl = new EditedExerciseBlock("Curl martillo", Collections.singletonList(
                new EditedSetItem(-1L, 16.0, 12, SetType.NORMAL.name(), true, "")
        ));

        EditedSessionPayload payload = new EditedSessionPayload(
                1L, "Torso editado", "Fuerza", 1_760_000_000_000L, 3300L,
                Arrays.asList(renamedBench, addedCurl));

        SessionDiffPlan plan = PastSessionEditorEngine.planDiff(Arrays.asList(s1, s2, s3), payload);

        assertEquals(1, plan.updates.size());
        assertEquals(10L, plan.updates.get(0).setId);
        assertEquals("Press de banca plano", plan.updates.get(0).exerciseName);
        assertEquals(85.0, plan.updates.get(0).weightKg, 0.0001);
        assertEquals("FAILURE", plan.updates.get(0).setType);

        assertEquals(2, plan.inserts.size());
        assertEquals(2, plan.inserts.get(0).setNumber);
        assertEquals("Curl martillo", plan.inserts.get(1).exerciseName);

        assertEquals(2, plan.softDeleteSetIds.size());
        assertTrue(plan.softDeleteSetIds.contains(11L));
        assertTrue(plan.softDeleteSetIds.contains(12L));

        // Affected exercises must cover old names AND new names so PRs recalculate for all
        assertTrue(plan.affectedExercises.contains("Press banca"));
        assertTrue(plan.affectedExercises.contains("Press de banca plano"));
        assertTrue(plan.affectedExercises.contains("Remo con barra"));
        assertTrue(plan.affectedExercises.contains("Curl martillo"));
    }

    @Test
    public void recalculatesPersonalRecordsAfterHistoricalWeightCorrectionExcludingWarmups() {
        // Older session 1: 80 kg x 5
        SetLogEntity baseline = makeSet(1L, 1L, "Press de banca plano", 1, 80.0, 5, SetType.NORMAL, true, false);
        // Edited session 2: typo fixed upward to 90 kg x 5 -> holds PR!
        SetLogEntity editedUp = makeSet(2L, 2L, "Press de banca plano", 1, 90.0, 5, SetType.NORMAL, true, false);
        // Warmup outlier 150 kg x 10 must never count toward PR
        SetLogEntity warmup = makeSet(3L, 2L, "Press de banca plano", 2, 150.0, 10, SetType.WARMUP, true, false);

        ExercisePrSummary prUp = PastSessionEditorEngine.recomputeExercisePrSummary(
                "Press de banca plano", 2L, Arrays.asList(baseline, editedUp, warmup));
        assertTrue(prUp.sessionHoldsPr);
        assertEquals(90.0, prUp.bestWeightKg, 0.001);

        // Edited session 2 corrected downward to 75 kg x 5 -> no longer holds PR!
        SetLogEntity editedDown = makeSet(2L, 2L, "Press de banca plano", 1, 75.0, 5, SetType.NORMAL, true, false);
        ExercisePrSummary prDown = PastSessionEditorEngine.recomputeExercisePrSummary(
                "Press de banca plano", 2L, Arrays.asList(baseline, editedDown));
        assertFalse(prDown.sessionHoldsPr);
        assertEquals(80.0, prDown.bestWeightKg, 0.001);
    }

    private static SetLogEntity makeSet(long id, long sessionId, String name, int setNum,
                                        double weightKg, int reps, SetType type,
                                        boolean completed, boolean deleted) {
        SetLogEntity e = new SetLogEntity();
        e.id = id;
        e.sessionId = sessionId;
        e.exerciseName = name;
        e.setNumber = setNum;
        e.weightKg = weightKg;
        e.reps = reps;
        e.setType = type.name();
        e.isCompleted = completed;
        e.isDeleted = deleted;
        return e;
    }
}
