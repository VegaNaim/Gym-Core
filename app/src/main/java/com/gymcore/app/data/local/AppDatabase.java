package com.gymcore.app.data.local;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Database(
        entities = {RoutineEntity.class, WorkoutSessionEntity.class, SetLogEntity.class},
        version = 4,
        exportSchema = false
)
public abstract class AppDatabase extends RoomDatabase {
    public static final String DATABASE_NAME = "gym_core.db";
    public static final ExecutorService databaseWriteExecutor = Executors.newFixedThreadPool(4);

    private static volatile AppDatabase instance;

    public abstract RoutineDao routineDao();

    public abstract WorkoutSessionDao workoutSessionDao();

    public abstract SetLogDao setLogDao();

    public static AppDatabase getInstance(Context context) {
        if (instance == null) {
            synchronized (AppDatabase.class) {
                if (instance == null) {
                    instance = Room.databaseBuilder(
                                    context.getApplicationContext(),
                                    AppDatabase.class,
                                    DATABASE_NAME
                            )
                            .addMigrations(Migrations.MIGRATION_3_4)
                            .build();
                }
            }
        }
        return instance;
    }
}
