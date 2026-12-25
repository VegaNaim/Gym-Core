package com.gymcore.app.data.local;

import androidx.annotation.NonNull;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

public final class Migrations {
    private Migrations() {
    }

    public static final Migration MIGRATION_3_4 = new Migration(3, 4) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE routines ADD COLUMN uuid TEXT NOT NULL DEFAULT ''");
            database.execSQL("ALTER TABLE routines ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE routines ADD COLUMN isSynced INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE routines ADD COLUMN isDeleted INTEGER NOT NULL DEFAULT 0");

            database.execSQL("ALTER TABLE sessions ADD COLUMN uuid TEXT NOT NULL DEFAULT ''");
            database.execSQL("ALTER TABLE sessions ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE sessions ADD COLUMN isSynced INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE sessions ADD COLUMN isDeleted INTEGER NOT NULL DEFAULT 0");

            database.execSQL("ALTER TABLE set_logs ADD COLUMN uuid TEXT NOT NULL DEFAULT ''");
            database.execSQL("ALTER TABLE set_logs ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE set_logs ADD COLUMN isSynced INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE set_logs ADD COLUMN isDeleted INTEGER NOT NULL DEFAULT 0");

            database.execSQL("UPDATE routines SET uuid = lower(hex(randomblob(4))) || '-' || lower(hex(randomblob(2))) || '-4' || substr(lower(hex(randomblob(2))), 2) || '-' || substr('89ab', (random() & 3) + 1, 1) || substr(lower(hex(randomblob(2))), 2) || '-' || lower(hex(randomblob(6))) WHERE uuid = ''");
            database.execSQL("UPDATE sessions SET uuid = lower(hex(randomblob(4))) || '-' || lower(hex(randomblob(2))) || '-4' || substr(lower(hex(randomblob(2))), 2) || '-' || substr('89ab', (random() & 3) + 1, 1) || substr(lower(hex(randomblob(2))), 2) || '-' || lower(hex(randomblob(6))) WHERE uuid = ''");
            database.execSQL("UPDATE set_logs SET uuid = lower(hex(randomblob(4))) || '-' || lower(hex(randomblob(2))) || '-4' || substr(lower(hex(randomblob(2))), 2) || '-' || substr('89ab', (random() & 3) + 1, 1) || substr(lower(hex(randomblob(2))), 2) || '-' || lower(hex(randomblob(6))) WHERE uuid = ''");

            database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_routines_uuid ON routines (uuid)");
            database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_sessions_uuid ON sessions (uuid)");
            database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_set_logs_uuid ON set_logs (uuid)");
        }
    };

    public static final Migration MIGRATION_4_5 = new Migration(4, 5) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE sessions ADD COLUMN routine_uuid TEXT");
            database.execSQL(
                    "UPDATE sessions SET routine_uuid = " +
                            "(SELECT uuid FROM routines WHERE routines.id = sessions.routine_id) " +
                            "WHERE routine_id IS NOT NULL"
            );
            database.execSQL("ALTER TABLE set_logs ADD COLUMN session_uuid TEXT NOT NULL DEFAULT ''");
            database.execSQL(
                    "UPDATE set_logs SET session_uuid = " +
                            "(SELECT uuid FROM sessions WHERE sessions.id = set_logs.session_id)"
            );
        }
    };

    public static final Migration MIGRATION_5_6 = new Migration(5, 6) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE set_logs ADD COLUMN set_type TEXT NOT NULL DEFAULT 'NORMAL'");
        }
    };

    public static final Migration MIGRATION_6_7 = new Migration(6, 7) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE set_logs ADD COLUMN notes TEXT NOT NULL DEFAULT ''");
        }
    };

    public static final Migration MIGRATION_7_8 = new Migration(7, 8) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("CREATE TABLE IF NOT EXISTS meal_logs (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "uuid TEXT NOT NULL, dateEpochMillis INTEGER NOT NULL, " +
                    "mealType TEXT NOT NULL, foodName TEXT NOT NULL, " +
                    "calories REAL NOT NULL, proteinGrams REAL NOT NULL, " +
                    "carbsGrams REAL NOT NULL, fatGrams REAL NOT NULL, " +
                    "updatedAt INTEGER NOT NULL, isSynced INTEGER NOT NULL, " +
                    "isDeleted INTEGER NOT NULL)");
            database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_meal_logs_uuid " +
                    "ON meal_logs (uuid)");
        }
    };

    public static final Migration MIGRATION_8_9 = new Migration(8, 9) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            // Additive-only upgrades (zero DROP TABLE) preserving 100% of existing user records
            database.execSQL("ALTER TABLE routines ADD COLUMN category TEXT NOT NULL DEFAULT ''");
            database.execSQL("ALTER TABLE routines ADD COLUMN scheduledOrCreatedAt INTEGER NOT NULL DEFAULT 0");
            database.execSQL("UPDATE routines SET scheduledOrCreatedAt = updatedAt " +
                    "WHERE scheduledOrCreatedAt = 0 AND updatedAt > 0");

            database.execSQL("ALTER TABLE sessions ADD COLUMN category TEXT NOT NULL DEFAULT ''");

            database.execSQL("ALTER TABLE meal_logs ADD COLUMN mealTag TEXT NOT NULL DEFAULT ''");

            database.execSQL("CREATE TABLE IF NOT EXISTS meal_groups (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "uuid TEXT NOT NULL, " +
                    "name TEXT NOT NULL, " +
                    "sortOrder INTEGER NOT NULL, " +
                    "updatedAt INTEGER NOT NULL, " +
                    "isDeleted INTEGER NOT NULL)");
            database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_meal_groups_uuid " +
                    "ON meal_groups (uuid)");

            seedDefaultMealGroups(database);
        }
    };

    public static final Migration MIGRATION_9_10 = new Migration(9, 10) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            // Additive-only: track pending cloud uploads of custom meal groups (zero DROP TABLE)
            database.execSQL("ALTER TABLE meal_groups ADD COLUMN isSynced INTEGER NOT NULL DEFAULT 0");
        }
    };

    public static final Migration MIGRATION_10_11 = new Migration(10, 11) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            // Additive-only: body measurements stored canonically in kg & cm (zero DROP TABLE)
            database.execSQL("CREATE TABLE IF NOT EXISTS body_measurements (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "uuid TEXT NOT NULL, " +
                    "dateEpochMillis INTEGER NOT NULL, " +
                    "weightKg REAL, " +
                    "waistCm REAL, " +
                    "chestCm REAL, " +
                    "hipCm REAL, " +
                    "armCm REAL, " +
                    "thighCm REAL, " +
                    "bodyFatPercent REAL, " +
                    "notes TEXT NOT NULL DEFAULT '', " +
                    "updatedAt INTEGER NOT NULL, " +
                    "serverUpdatedAt INTEGER NOT NULL DEFAULT 0, " +
                    "isSynced INTEGER NOT NULL DEFAULT 0, " +
                    "isDeleted INTEGER NOT NULL DEFAULT 0)");
            database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_body_measurements_uuid " +
                    "ON body_measurements (uuid)");
            database.execSQL("CREATE INDEX IF NOT EXISTS index_body_measurements_date " +
                    "ON body_measurements (dateEpochMillis)");
        }
    };

    public static final Migration MIGRATION_11_12 = new Migration(11, 12) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            // Additive-only: bilateral limbs, neck & computed Navy/Classic body fat (zero DROP TABLE)
            database.execSQL("ALTER TABLE body_measurements ADD COLUMN neckCm REAL");
            database.execSQL("ALTER TABLE body_measurements ADD COLUMN leftArmCm REAL");
            database.execSQL("ALTER TABLE body_measurements ADD COLUMN rightArmCm REAL");
            database.execSQL("ALTER TABLE body_measurements ADD COLUMN leftForearmCm REAL");
            database.execSQL("ALTER TABLE body_measurements ADD COLUMN rightForearmCm REAL");
            database.execSQL("ALTER TABLE body_measurements ADD COLUMN leftThighCm REAL");
            database.execSQL("ALTER TABLE body_measurements ADD COLUMN rightThighCm REAL");
            database.execSQL("ALTER TABLE body_measurements ADD COLUMN leftCalfCm REAL");
            database.execSQL("ALTER TABLE body_measurements ADD COLUMN rightCalfCm REAL");
            database.execSQL("ALTER TABLE body_measurements ADD COLUMN navyBodyFatPercent REAL");
            database.execSQL("ALTER TABLE body_measurements ADD COLUMN classicBodyFatPercent REAL");
        }
    };

    public static final Migration MIGRATION_12_13 = new Migration(12, 13) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE routines ADD COLUMN exercise_configs_json TEXT NOT NULL DEFAULT ''");
        }
    };

    public static final Migration[] ALL_MIGRATIONS = new Migration[]{
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
            MIGRATION_8_9,
            MIGRATION_9_10,
            MIGRATION_10_11,
            MIGRATION_11_12,
            MIGRATION_12_13
    };

    public static void seedDefaultMealGroups(@NonNull SupportSQLiteDatabase database) {
        long now = System.currentTimeMillis();
        database.execSQL("INSERT OR IGNORE INTO meal_groups " +
                "(uuid, name, sortOrder, updatedAt, isDeleted) " +
                "VALUES ('DESAYUNO', 'Desayuno', 0, " + now + ", 0)");
        database.execSQL("INSERT OR IGNORE INTO meal_groups " +
                "(uuid, name, sortOrder, updatedAt, isDeleted) " +
                "VALUES ('COMIDA', 'Comida', 1, " + now + ", 0)");
        database.execSQL("INSERT OR IGNORE INTO meal_groups " +
                "(uuid, name, sortOrder, updatedAt, isDeleted) " +
                "VALUES ('CENA', 'Cena', 2, " + now + ", 0)");
        database.execSQL("INSERT OR IGNORE INTO meal_groups " +
                "(uuid, name, sortOrder, updatedAt, isDeleted) " +
                "VALUES ('SNACK', 'Snack', 3, " + now + ", 0)");
    }
}
