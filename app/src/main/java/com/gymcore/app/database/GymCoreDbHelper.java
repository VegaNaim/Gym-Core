package com.gymcore.app.database;

import android.content.Context;

import com.gymcore.app.data.local.AppDatabase;
import com.gymcore.app.data.local.RoutineEntity;
import com.gymcore.app.data.local.SetLogDao;
import com.gymcore.app.data.local.SetLogEntity;
import com.gymcore.app.data.local.SetType;
import com.gymcore.app.data.local.WorkoutSessionEntity;
import com.gymcore.app.models.ExerciseProgress;
import com.gymcore.app.models.Routine;
import com.gymcore.app.models.SetLog;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public class GymCoreDbHelper {
    private final AppDatabase database;

    public GymCoreDbHelper(Context context) {
        database = AppDatabase.getInstance(context);
    }

    public long createRoutine(String name, String notes, List<String> exerciseList) {
        RoutineEntity routine = new RoutineEntity();
        routine.name = name;
        routine.notes = notes != null ? notes : "";
        routine.exerciseNames = String.join(", ", exerciseList);
        routine.uuid = UUID.randomUUID().toString();
        routine.updatedAt = System.currentTimeMillis();
        routine.isSynced = false;
        routine.isDeleted = false;
        return database.routineDao().insert(routine);
    }

    public void updateRoutine(long routineId, String name, List<String> exerciseList) {
        database.routineDao().update(
                routineId,
                name,
                String.join(", ", exerciseList),
                System.currentTimeMillis()
        );
    }

    public void deleteRoutine(long routineId) {
        database.routineDao().markDeleted(routineId, System.currentTimeMillis());
    }

    public List<Routine> getAllRoutines() {
        List<Routine> routines = new ArrayList<>();
        for (RoutineEntity entity : database.routineDao().getAll()) {
            Routine routine = new Routine(entity.id, entity.name,
                    entity.notes != null ? entity.notes : "");
            if (entity.exerciseNames != null && !entity.exerciseNames.trim().isEmpty()) {
                for (String exercise : entity.exerciseNames.split(",")) {
                    String clean = exercise.trim();
                    if (!clean.isEmpty()) {
                        routine.exerciseNames.add(clean);
                    }
                }
            }
            routines.add(routine);
        }
        return routines;
    }

    public long startWorkoutSession(Long routineId, String sessionName) {
        WorkoutSessionEntity session = new WorkoutSessionEntity();
        session.routineId = routineId != null && routineId > 0 ? routineId : null;
        session.sessionName = sessionName;
        session.startTimestamp = System.currentTimeMillis();
        session.durationSeconds = 0;
        session.isFinished = false;
        session.uuid = UUID.randomUUID().toString();
        session.updatedAt = System.currentTimeMillis();
        session.isSynced = false;
        session.isDeleted = false;
        return database.workoutSessionDao().insert(session);
    }

    public void finishWorkoutSession(long sessionId, long durationSeconds) {
        database.workoutSessionDao().finish(sessionId, durationSeconds, System.currentTimeMillis());
    }

    public long logSet(long sessionId, String exerciseName, int setNumber, double weightKg, int reps) {
        return logSet(sessionId, exerciseName, setNumber, weightKg, reps, SetType.NORMAL.name());
    }

    public long logSet(long sessionId, String exerciseName, int setNumber, double weightKg, int reps,
                       String setType) {
        SetLogEntity setLog = new SetLogEntity();
        setLog.sessionId = sessionId;
        setLog.exerciseName = exerciseName;
        setLog.setNumber = setNumber;
        setLog.weightKg = weightKg;
        setLog.reps = reps;
        setLog.setType = SetType.fromValue(setType).name();
        setLog.isCompleted = true;
        setLog.uuid = UUID.randomUUID().toString();
        setLog.updatedAt = System.currentTimeMillis();
        setLog.isSynced = false;
        setLog.isDeleted = false;
        return database.setLogDao().insert(setLog);
    }

    public void updateSet(long setId, double weightKg, int reps, int setNumber) {
        database.setLogDao().update(setId, weightKg, reps, setNumber, System.currentTimeMillis());
    }

    public void updateSetType(long setId, String setType) {
        database.setLogDao().updateSetType(
                setId, SetType.fromValue(setType).name(), System.currentTimeMillis()
        );
    }

    public void deleteSet(long setId) {
        database.setLogDao().markDeleted(setId, System.currentTimeMillis());
    }

    public void deleteExerciseRecords(String exerciseName) {
        database.setLogDao().markExerciseDeleted(exerciseName.trim(), System.currentTimeMillis());
    }

    public List<SetLog> getPreviousSessionSetsForExercise(String exerciseName, long currentSessionId) {
        SetLogDao dao = database.setLogDao();
        Long targetSessionId = dao.getPreviousFinishedSessionId(exerciseName.trim(), currentSessionId);
        if (targetSessionId == null) {
            targetSessionId = dao.getPreviousSessionId(exerciseName.trim(), currentSessionId);
        }
        if (targetSessionId == null) {
            return new ArrayList<>();
        }
        return mapSetLogs(dao.getForExercise(targetSessionId, exerciseName));
    }

    public List<ExerciseProgress> getExerciseProgressByPeriod(String period) {
        List<ExerciseProgress> progressList = new ArrayList<>();
        long now = System.currentTimeMillis();
        long cutoffTime;
        switch (period != null ? period.toUpperCase(Locale.US) : "DAY") {
            case "DAY":
                cutoffTime = now - 24L * 3600L * 1000L;
                break;
            case "WEEK":
                cutoffTime = now - 7L * 24L * 3600L * 1000L;
                break;
            case "MONTH":
                cutoffTime = now - 30L * 24L * 3600L * 1000L;
                break;
            case "YEAR":
                cutoffTime = now - 365L * 24L * 3600L * 1000L;
                break;
            default:
                cutoffTime = 0;
                break;
        }

        SetLogDao dao = database.setLogDao();
        SimpleDateFormat sdf = new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault());
        for (String exerciseName : dao.getExerciseNames(cutoffTime)) {
            if (exerciseName == null || exerciseName.trim().isEmpty()) {
                continue;
            }

            List<SetLogDao.SessionTimestamp> sessions = dao.getTopSessionIds(exerciseName.trim());
            if (sessions.isEmpty()) {
                continue;
            }

            ExerciseProgress progress = new ExerciseProgress();
            progress.exerciseName = exerciseName;
            SetLogDao.SessionTimestamp latest = sessions.get(0);
            progress.latestDate = sdf.format(latest.startTimestamp);
            progress.latestSets = mapSetLogs(dao.getForExercise(latest.id, exerciseName));
            addLatestStats(progress);

            if (sessions.size() > 1) {
                SetLogDao.SessionTimestamp previous = sessions.get(1);
                progress.previousDate = sdf.format(previous.startTimestamp);
                progress.previousSets = mapSetLogs(dao.getForExercise(previous.id, exerciseName));
                addPreviousStats(progress);
            } else {
                progress.previousDate = "";
            }
            progressList.add(progress);
        }
        return progressList;
    }

    private List<SetLog> mapSetLogs(List<SetLogEntity> entities) {
        List<SetLog> setLogs = new ArrayList<>();
        for (SetLogEntity entity : entities) {
            setLogs.add(new SetLog(
                    entity.id,
                    entity.sessionId,
                    entity.exerciseName,
                    entity.setNumber,
                    entity.weightKg,
                    entity.reps,
                    entity.isCompleted
            ));
        }
        return setLogs;
    }

    private void addLatestStats(ExerciseProgress progress) {
        for (SetLog set : progress.latestSets) {
            progress.latestVolumeKg += set.weightKg * set.reps;
            progress.latestMaxWeightKg = Math.max(progress.latestMaxWeightKg, set.weightKg);
            progress.latestTotalReps += set.reps;
        }
        progress.latestSetCount = progress.latestSets.size();
    }

    private void addPreviousStats(ExerciseProgress progress) {
        for (SetLog set : progress.previousSets) {
            progress.previousVolumeKg += set.weightKg * set.reps;
            progress.previousMaxWeightKg = Math.max(progress.previousMaxWeightKg, set.weightKg);
            progress.previousTotalReps += set.reps;
        }
        progress.previousSetCount = progress.previousSets.size();
    }
}
