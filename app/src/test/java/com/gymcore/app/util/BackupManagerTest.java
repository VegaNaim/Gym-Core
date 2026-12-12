package com.gymcore.app.util;

import com.gymcore.app.data.local.RoutineEntity;
import com.gymcore.app.data.local.SetLogEntity;
import com.gymcore.app.data.local.WorkoutSessionEntity;
import com.gymcore.app.data.repository.GymRepository;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class BackupManagerTest {
    @Test
    public void jsonExportAndImportPreserveTrainingRecordsAndStableIdentities() throws Exception {
        GymRepository.BackupSnapshot original = snapshot();

        String json = BackupManager.serializeJson(original);
        GymRepository.BackupSnapshot imported = BackupManager.parseJson(json);
        GymRepository.BackupSnapshot importedAgain = BackupManager.parseJson(json);
        RoutineEntity routineWithNewUuid = new RoutineEntity();
        routineWithNewUuid.name = imported.routines.get(0).name;
        routineWithNewUuid.exerciseNames = imported.routines.get(0).exerciseNames;
        routineWithNewUuid.uuid = "restored-routine-uuid";
        WorkoutSessionEntity sessionWithNewUuid = new WorkoutSessionEntity();
        sessionWithNewUuid.routineUuid = imported.sessions.get(0).routineUuid;
        sessionWithNewUuid.sessionName = imported.sessions.get(0).sessionName;
        sessionWithNewUuid.startTimestamp = imported.sessions.get(0).startTimestamp;
        sessionWithNewUuid.uuid = "restored-session-uuid";
        SetLogEntity setWithNewUuid = new SetLogEntity();
        setWithNewUuid.sessionUuid = imported.sets.get(0).sessionUuid;
        setWithNewUuid.exerciseName = imported.sets.get(0).exerciseName;
        setWithNewUuid.setNumber = imported.sets.get(0).setNumber;
        setWithNewUuid.uuid = "restored-set-uuid";

        assertEquals(1, imported.routines.size());
        assertEquals(1, imported.sessions.size());
        assertEquals(1, imported.sets.size());
        assertEquals("routine-uuid", imported.routines.get(0).uuid);
        assertEquals(1234L, imported.routines.get(0).updatedAt);
        assertEquals("Press, \"inclinado\"", imported.routines.get(0).exerciseNames);
        assertEquals("set-uuid", imported.sets.get(0).uuid);
        assertEquals("DROPSET", imported.sets.get(0).setType);
        assertEquals(72.5, imported.sets.get(0).weightKg, 0.0001);
        assertEquals("Última serie, \"fuerte\"", imported.sets.get(0).notes);

        assertTrue(BackupManager.sameRoutineSignature(
                imported.routines.get(0), importedAgain.routines.get(0)));
        assertTrue(BackupManager.sameRoutineSignature(
                imported.routines.get(0), routineWithNewUuid));
        assertTrue(BackupManager.sameSessionSignature(
                imported.sessions.get(0), importedAgain.sessions.get(0)));
        assertTrue(BackupManager.sameSessionSignature(
                imported.sessions.get(0), sessionWithNewUuid));
        assertTrue(BackupManager.sameSetSignature(
                imported.sets.get(0), importedAgain.sets.get(0)));
        assertTrue(BackupManager.sameSetSignature(imported.sets.get(0), setWithNewUuid));
    }

    @Test
    public void csvUsesStandardColumnsAndEscapesQuotesAndCommas() {
        String csv = BackupManager.serializeCsv(snapshot());

        assertTrue(csv.startsWith(
                "fecha,rutina,ejercicio,serie,tipo_serie,peso_kg,repeticiones,volumen_kg,notas\n"));
        assertTrue(csv.contains("\"Press, \"\"inclinado\"\"\""));
        assertTrue(csv.contains("\"Última serie, \"\"fuerte\"\"\""));
        assertTrue(csv.contains("\"72.5\",\"8\",\"580.0\""));
    }

    private static GymRepository.BackupSnapshot snapshot() {
        RoutineEntity routine = new RoutineEntity();
        routine.uuid = "routine-uuid";
        routine.updatedAt = 1234L;
        routine.name = "Torso";
        routine.notes = "Rutina semanal";
        routine.exerciseNames = "Press, \"inclinado\"";

        WorkoutSessionEntity session = new WorkoutSessionEntity();
        session.uuid = "session-uuid";
        session.routineUuid = routine.uuid;
        session.sessionName = "Torso";
        session.startTimestamp = 1_700_000_000_000L;
        session.updatedAt = 2345L;
        session.isFinished = true;

        SetLogEntity set = new SetLogEntity();
        set.uuid = "set-uuid";
        set.sessionUuid = session.uuid;
        set.exerciseName = "Press, \"inclinado\"";
        set.setNumber = 3;
        set.setType = "DROPSET";
        set.weightKg = 72.5;
        set.reps = 8;
        set.notes = "Última serie, \"fuerte\"";
        set.updatedAt = 3456L;
        set.isCompleted = true;

        return new GymRepository.BackupSnapshot(
                Collections.singletonList(routine),
                Collections.singletonList(session),
                Arrays.asList(set)
        );
    }
}
