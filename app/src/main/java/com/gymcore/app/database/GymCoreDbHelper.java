package com.gymcore.app.database;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import com.gymcore.app.models.ExerciseProgress;
import com.gymcore.app.models.Routine;
import com.gymcore.app.models.SetLog;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class GymCoreDbHelper extends SQLiteOpenHelper {

    private static final String DATABASE_NAME = "gymcore.db";
    private static final int DATABASE_VERSION = 1;

    // Tabla Rutinas
    private static final String TABLE_ROUTINES = "routines";
    private static final String COLUMN_ROUTINE_ID = "id";
    private static final String COLUMN_ROUTINE_NAME = "name";
    private static final String COLUMN_ROUTINE_NOTES = "notes";
    private static final String COLUMN_ROUTINE_EXERCISES = "exercise_names";

    // Tabla Sesiones
    private static final String TABLE_SESSIONS = "sessions";
    private static final String COLUMN_SESSION_ID = "id";
    private static final String COLUMN_SESSION_ROUTINE_ID = "routine_id";
    private static final String COLUMN_SESSION_NAME = "session_name";
    private static final String COLUMN_SESSION_START_TIMESTAMP = "start_timestamp";
    private static final String COLUMN_SESSION_DURATION = "duration_seconds";
    private static final String COLUMN_SESSION_IS_FINISHED = "is_finished";

    // Tabla Series (Set Logs)
    private static final String TABLE_SET_LOGS = "set_logs";
    private static final String COLUMN_SET_ID = "id";
    private static final String COLUMN_SET_SESSION_ID = "session_id";
    private static final String COLUMN_SET_EXERCISE_NAME = "exercise_name";
    private static final String COLUMN_SET_NUMBER = "set_number";
    private static final String COLUMN_SET_WEIGHT_KG = "weight_kg";
    private static final String COLUMN_SET_REPS = "reps";
    private static final String COLUMN_SET_IS_COMPLETED = "is_completed";

    public GymCoreDbHelper(Context context) {
        super(context, DATABASE_NAME, null, DATABASE_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        String createRoutinesTable = "CREATE TABLE " + TABLE_ROUTINES + " (" +
                COLUMN_ROUTINE_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, " +
                COLUMN_ROUTINE_NAME + " TEXT NOT NULL, " +
                COLUMN_ROUTINE_NOTES + " TEXT, " +
                COLUMN_ROUTINE_EXERCISES + " TEXT" +
                ")";

        String createSessionsTable = "CREATE TABLE " + TABLE_SESSIONS + " (" +
                COLUMN_SESSION_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, " +
                COLUMN_SESSION_ROUTINE_ID + " INTEGER, " +
                COLUMN_SESSION_NAME + " TEXT, " +
                COLUMN_SESSION_START_TIMESTAMP + " INTEGER, " +
                COLUMN_SESSION_DURATION + " INTEGER DEFAULT 0, " +
                COLUMN_SESSION_IS_FINISHED + " INTEGER DEFAULT 0" +
                ")";

        String createSetLogsTable = "CREATE TABLE " + TABLE_SET_LOGS + " (" +
                COLUMN_SET_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, " +
                COLUMN_SET_SESSION_ID + " INTEGER NOT NULL, " +
                COLUMN_SET_EXERCISE_NAME + " TEXT NOT NULL, " +
                COLUMN_SET_NUMBER + " INTEGER NOT NULL, " +
                COLUMN_SET_WEIGHT_KG + " REAL NOT NULL, " +
                COLUMN_SET_REPS + " INTEGER NOT NULL, " +
                COLUMN_SET_IS_COMPLETED + " INTEGER DEFAULT 1, " +
                "FOREIGN KEY(" + COLUMN_SET_SESSION_ID + ") REFERENCES " + TABLE_SESSIONS + "(" + COLUMN_SESSION_ID + ") ON DELETE CASCADE" +
                ")";

        db.execSQL(createRoutinesTable);
        db.execSQL(createSessionsTable);
        db.execSQL(createSetLogsTable);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 10000) {
            // Migraciones incrementales seguras hasta la versión 100.
            // Ejemplo al agregar una columna nueva:
            // if (oldVersion < 4) {
            //     db.execSQL("ALTER TABLE workout_sessions ADD COLUMN notes TEXT DEFAULT ''");
            // }
        }
    }

    // ================= CRUD RUTINAS =================

    public long createRoutine(String name, String notes, List<String> exerciseList) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put(COLUMN_ROUTINE_NAME, name);
        values.put(COLUMN_ROUTINE_NOTES, notes != null ? notes : "");
        values.put(COLUMN_ROUTINE_EXERCISES, String.join(", ", exerciseList));
        return db.insert(TABLE_ROUTINES, null, values);
    }

    public void updateRoutine(long routineId, String name, List<String> exerciseList) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put(COLUMN_ROUTINE_NAME, name);
        values.put(COLUMN_ROUTINE_EXERCISES, String.join(", ", exerciseList));
        db.update(TABLE_ROUTINES, values, COLUMN_ROUTINE_ID + " = ?", new String[]{String.valueOf(routineId)});
    }

    public void deleteRoutine(long routineId) {
        SQLiteDatabase db = this.getWritableDatabase();
        db.delete(TABLE_ROUTINES, COLUMN_ROUTINE_ID + " = ?", new String[]{String.valueOf(routineId)});
    }

    public List<Routine> getAllRoutines() {
        List<Routine> routines = new ArrayList<>();
        SQLiteDatabase db = this.getReadableDatabase();
        try (Cursor cursor = db.rawQuery("SELECT " + COLUMN_ROUTINE_ID + ", " + COLUMN_ROUTINE_NAME + ", " +
                COLUMN_ROUTINE_NOTES + ", " + COLUMN_ROUTINE_EXERCISES + " FROM " + TABLE_ROUTINES +
                " ORDER BY " + COLUMN_ROUTINE_ID + " DESC", null)) {

            if (cursor.moveToFirst()) {
                do {
                    long id = cursor.getLong(cursor.getColumnIndexOrThrow(COLUMN_ROUTINE_ID));
                    String name = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_ROUTINE_NAME));
                    String notes = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_ROUTINE_NOTES));
                    String rawExercises = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_ROUTINE_EXERCISES));

                    Routine routine = new Routine(id, name, notes);
                    if (rawExercises != null && !rawExercises.trim().isEmpty()) {
                        for (String ex : rawExercises.split(",")) {
                            String clean = ex.trim();
                            if (!clean.isEmpty()) {
                                routine.exerciseNames.add(clean);
                            }
                        }
                    }
                    routines.add(routine);
                } while (cursor.moveToNext());
            }
        }
        return routines;
    }

    // ================= CRUD SESIONES =================

    public long startWorkoutSession(Long routineId, String sessionName) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues values = new ContentValues();
        if (routineId != null && routineId > 0) {
            values.put(COLUMN_SESSION_ROUTINE_ID, routineId);
        }
        values.put(COLUMN_SESSION_NAME, sessionName);
        values.put(COLUMN_SESSION_START_TIMESTAMP, System.currentTimeMillis());
        values.put(COLUMN_SESSION_DURATION, 0);
        values.put(COLUMN_SESSION_IS_FINISHED, 0);
        return db.insert(TABLE_SESSIONS, null, values);
    }

    public void finishWorkoutSession(long sessionId, long durationSeconds) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put(COLUMN_SESSION_DURATION, durationSeconds);
        values.put(COLUMN_SESSION_IS_FINISHED, 1);
        db.update(TABLE_SESSIONS, values, COLUMN_SESSION_ID + " = ?", new String[]{String.valueOf(sessionId)});
    }

    // ================= CRUD SERIES (SET LOGS) =================

    public long logSet(long sessionId, String exerciseName, int setNumber, double weightKg, int reps) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put(COLUMN_SET_SESSION_ID, sessionId);
        values.put(COLUMN_SET_EXERCISE_NAME, exerciseName);
        values.put(COLUMN_SET_NUMBER, setNumber);
        values.put(COLUMN_SET_WEIGHT_KG, weightKg);
        values.put(COLUMN_SET_REPS, reps);
        values.put(COLUMN_SET_IS_COMPLETED, 1);
        return db.insert(TABLE_SET_LOGS, null, values);
    }

    public void updateSet(long setId, double weightKg, int reps, int setNumber) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put(COLUMN_SET_WEIGHT_KG, weightKg);
        values.put(COLUMN_SET_REPS, reps);
        values.put(COLUMN_SET_NUMBER, setNumber);
        db.update(TABLE_SET_LOGS, values, COLUMN_SET_ID + " = ?", new String[]{String.valueOf(setId)});
    }

    public void deleteSet(long setId) {
        SQLiteDatabase db = this.getWritableDatabase();
        db.delete(TABLE_SET_LOGS, COLUMN_SET_ID + " = ?", new String[]{String.valueOf(setId)});
    }

    public void deleteExerciseRecords(String exerciseName) {
        SQLiteDatabase db = this.getWritableDatabase();
        db.delete(TABLE_SET_LOGS, "LOWER(" + COLUMN_SET_EXERCISE_NAME + ") = LOWER(?)", new String[]{exerciseName.trim()});
    }

    // ================= CONSULTAS DE PROGRESO Y ANÁLISIS =================

    public List<SetLog> getPreviousSessionSetsForExercise(String exerciseName, long currentSessionId) {
        SQLiteDatabase db = this.getReadableDatabase();

        String querySession = "SELECT DISTINCT s.id FROM " + TABLE_SESSIONS + " s " +
                "JOIN " + TABLE_SET_LOGS + " sl ON s.id = sl.session_id " +
                "WHERE LOWER(sl.exercise_name) = LOWER(?) AND s.id != ? AND s.is_finished = 1 " +
                "ORDER BY s.start_timestamp DESC, s.id DESC LIMIT 1";

        long targetSessionId = -1;
        try (Cursor cursorSession = db.rawQuery(querySession, new String[]{exerciseName.trim(), String.valueOf(currentSessionId)})) {
            if (cursorSession.moveToFirst()) {
                targetSessionId = cursorSession.getLong(0);
            }
        }

        if (targetSessionId == -1) {
            String queryFallback = "SELECT DISTINCT s.id FROM " + TABLE_SESSIONS + " s " +
                    "JOIN " + TABLE_SET_LOGS + " sl ON s.id = sl.session_id " +
                    "WHERE LOWER(sl.exercise_name) = LOWER(?) AND s.id != ? " +
                    "ORDER BY s.start_timestamp DESC, s.id DESC LIMIT 1";
            try (Cursor cursorFallback = db.rawQuery(queryFallback, new String[]{exerciseName.trim(), String.valueOf(currentSessionId)})) {
                if (cursorFallback.moveToFirst()) {
                    targetSessionId = cursorFallback.getLong(0);
                }
            }
        }

        if (targetSessionId != -1) {
            return getSetsForSessionAndExercise(db, targetSessionId, exerciseName);
        }
        return new ArrayList<>();
    }

    public List<ExerciseProgress> getExerciseProgressByPeriod(String period) {
        List<ExerciseProgress> progressList = new ArrayList<>();
        SQLiteDatabase db = this.getReadableDatabase();

        long now = System.currentTimeMillis();
        long cutoffTime;
        switch (period != null ? period.toUpperCase() : "DAY") {
            case "DAY":
                cutoffTime = now - (24L * 3600L * 1000L);
                break;
            case "WEEK":
                cutoffTime = now - (7L * 24L * 3600L * 1000L);
                break;
            case "MONTH":
                cutoffTime = now - (30L * 24L * 3600L * 1000L);
                break;
            case "YEAR":
                cutoffTime = now - (365L * 24L * 3600L * 1000L);
                break;
            default:
                cutoffTime = 0;
                break;
        }

        String queryExercises = "SELECT DISTINCT sl.exercise_name FROM " + TABLE_SET_LOGS + " sl " +
                "JOIN " + TABLE_SESSIONS + " s ON sl.session_id = s.id " +
                "WHERE s.start_timestamp >= ? " +
                "ORDER BY sl.exercise_name ASC";

        List<String> exercises = new ArrayList<>();
        try (Cursor cursorEx = db.rawQuery(queryExercises, new String[]{String.valueOf(cutoffTime)})) {
            if (cursorEx.moveToFirst()) {
                do {
                    String name = cursorEx.getString(0);
                    if (name != null && !name.trim().isEmpty()) {
                        exercises.add(name);
                    }
                } while (cursorEx.moveToNext());
            }
        }

        SimpleDateFormat sdf = new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault());

        for (String exName : exercises) {
            String queryTopSessions = "SELECT DISTINCT s.id, s.start_timestamp FROM " + TABLE_SESSIONS + " s " +
                    "JOIN " + TABLE_SET_LOGS + " sl ON s.id = sl.session_id " +
                    "WHERE LOWER(sl.exercise_name) = LOWER(?) " +
                    "ORDER BY s.start_timestamp DESC, s.id DESC LIMIT 2";

            List<Long> sessionIds = new ArrayList<>();
            List<Long> timestamps = new ArrayList<>();
            try (Cursor cursorTopSess = db.rawQuery(queryTopSessions, new String[]{exName.trim()})) {
                if (cursorTopSess.moveToFirst()) {
                    do {
                        sessionIds.add(cursorTopSess.getLong(0));
                        timestamps.add(cursorTopSess.getLong(1));
                    } while (cursorTopSess.moveToNext());
                }
            }

            if (sessionIds.isEmpty()) continue;

            ExerciseProgress progress = new ExerciseProgress();
            progress.exerciseName = exName;

            // Sesión más reciente
            long latestSessionId = sessionIds.get(0);
            progress.latestDate = sdf.format(timestamps.get(0));
            progress.latestSets = getSetsForSessionAndExercise(db, latestSessionId, exName);

            for (SetLog set : progress.latestSets) {
                progress.latestVolumeKg += set.weightKg * set.reps;
                if (set.weightKg > progress.latestMaxWeightKg) {
                    progress.latestMaxWeightKg = set.weightKg;
                }
                progress.latestTotalReps += set.reps;
            }
            progress.latestSetCount = progress.latestSets.size();

            // Sesión anterior si existe
            if (sessionIds.size() > 1) {
                long prevSessionId = sessionIds.get(1);
                progress.previousDate = sdf.format(timestamps.get(1));
                progress.previousSets = getSetsForSessionAndExercise(db, prevSessionId, exName);

                for (SetLog set : progress.previousSets) {
                    progress.previousVolumeKg += set.weightKg * set.reps;
                    if (set.weightKg > progress.previousMaxWeightKg) {
                        progress.previousMaxWeightKg = set.weightKg;
                    }
                    progress.previousTotalReps += set.reps;
                }
                progress.previousSetCount = progress.previousSets.size();
            } else {
                progress.previousDate = "";
            }

            progressList.add(progress);
        }

        return progressList;
    }

    private List<SetLog> getSetsForSessionAndExercise(SQLiteDatabase db, long sessionId, String exerciseName) {
        List<SetLog> list = new ArrayList<>();
        String query = "SELECT " + COLUMN_SET_ID + ", " + COLUMN_SET_SESSION_ID + ", " +
                COLUMN_SET_EXERCISE_NAME + ", " + COLUMN_SET_NUMBER + ", " +
                COLUMN_SET_WEIGHT_KG + ", " + COLUMN_SET_REPS + ", " + COLUMN_SET_IS_COMPLETED +
                " FROM " + TABLE_SET_LOGS +
                " WHERE " + COLUMN_SET_SESSION_ID + " = ? AND LOWER(" + COLUMN_SET_EXERCISE_NAME + ") = LOWER(?)" +
                " ORDER BY " + COLUMN_SET_NUMBER + " ASC, " + COLUMN_SET_ID + " ASC";

        try (Cursor cursor = db.rawQuery(query, new String[]{String.valueOf(sessionId), exerciseName.trim()})) {
            if (cursor.moveToFirst()) {
                do {
                    long id = cursor.getLong(cursor.getColumnIndexOrThrow(COLUMN_SET_ID));
                    long sessId = cursor.getLong(cursor.getColumnIndexOrThrow(COLUMN_SET_SESSION_ID));
                    String exName = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_SET_EXERCISE_NAME));
                    int setNum = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_SET_NUMBER));
                    double weightKg = cursor.getDouble(cursor.getColumnIndexOrThrow(COLUMN_SET_WEIGHT_KG));
                    int reps = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_SET_REPS));
                    boolean isComp = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_SET_IS_COMPLETED)) == 1;

                    list.add(new SetLog(id, sessId, exName, setNum, weightKg, reps, isComp));
                } while (cursor.moveToNext());
            }
        }
        return list;
    }
}
