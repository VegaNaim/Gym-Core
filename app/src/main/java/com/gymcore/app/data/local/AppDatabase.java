package com.gymcore.app.data.local;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.sqlite.db.SupportSQLiteDatabase;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Database(
        entities = {
                RoutineEntity.class,
                WorkoutSessionEntity.class,
                SetLogEntity.class,
                MealLogEntity.class,
                MealGroupEntity.class,
                BodyMeasurementEntity.class
        },
        version = 12,
        exportSchema = false
)
public abstract class AppDatabase extends RoomDatabase {
    public static final String DATABASE_NAME = "gym_core.db";
    private static final String PREFERENCES_NAME = "account_database";
    private static final String LEGACY_OWNER_KEY = "legacy_owner_uid";
    public static final ExecutorService databaseWriteExecutor = Executors.newFixedThreadPool(4);

    private static final Map<String, AppDatabase> instances = new HashMap<>();

    public abstract RoutineDao routineDao();

    public abstract WorkoutSessionDao workoutSessionDao();

    public abstract SetLogDao setLogDao();

    public abstract MealLogDao mealLogDao();

    public abstract MealGroupDao mealGroupDao();

    public abstract BodyMeasurementDao bodyMeasurementDao();

    public static AppDatabase getInstance(Context context) {
        return getOrCreate(context, DATABASE_NAME);
    }

    public static AppDatabase getInstance(Context context, String userId) {
        if (userId == null || userId.trim().isEmpty()) {
            throw new IllegalArgumentException("A Firebase user ID is required.");
        }

        Context appContext = context.getApplicationContext();
        synchronized (AppDatabase.class) {
            String legacyOwner = appContext.getSharedPreferences(
                    PREFERENCES_NAME, Context.MODE_PRIVATE
            ).getString(LEGACY_OWNER_KEY, null);
            if (legacyOwner == null) {
                legacyOwner = userId;
                boolean saved = appContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
                        .edit()
                        .putString(LEGACY_OWNER_KEY, legacyOwner)
                        .commit();
                if (!saved) {
                    throw new IllegalStateException("Could not assign the local database to this account.");
                }
            }

            String databaseName = userId.equals(legacyOwner)
                    ? DATABASE_NAME
                    : "gym_core_" + userId.replaceAll("[^A-Za-z0-9_-]", "_") + ".db";
            return getOrCreate(appContext, databaseName);
        }
    }

    private static synchronized AppDatabase getOrCreate(Context context, String databaseName) {
        AppDatabase database = instances.get(databaseName);
        if (database == null) {
            database = Room.databaseBuilder(
                            context.getApplicationContext(),
                            AppDatabase.class,
                            databaseName
                    )
                    .addMigrations(Migrations.ALL_MIGRATIONS)
                    .addCallback(new RoomDatabase.Callback() {
                        @Override
                        public void onCreate(@NonNull SupportSQLiteDatabase db) {
                            super.onCreate(db);
                            Migrations.seedDefaultMealGroups(db);
                        }
                    })
                    .build();
            instances.put(databaseName, database);
        }
        return database;
    }
}
