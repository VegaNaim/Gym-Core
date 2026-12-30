package com.gymcore.app.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

object Migrations {
    @JvmField
    val MIGRATION_3_4: Migration = object : Migration(3, 4) {
        override fun migrate(database: SupportSQLiteDatabase) {
            database.execSQL("ALTER TABLE routines ADD COLUMN uuid TEXT NOT NULL DEFAULT ''")
            database.execSQL("ALTER TABLE routines ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
            database.execSQL("ALTER TABLE routines ADD COLUMN isSynced INTEGER NOT NULL DEFAULT 0")
            database.execSQL("ALTER TABLE routines ADD COLUMN isDeleted INTEGER NOT NULL DEFAULT 0")

            database.execSQL("ALTER TABLE sessions ADD COLUMN uuid TEXT NOT NULL DEFAULT ''")
            database.execSQL("ALTER TABLE sessions ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
            database.execSQL("ALTER TABLE sessions ADD COLUMN isSynced INTEGER NOT NULL DEFAULT 0")
            database.execSQL("ALTER TABLE sessions ADD COLUMN isDeleted INTEGER NOT NULL DEFAULT 0")

            database.execSQL("ALTER TABLE set_logs ADD COLUMN uuid TEXT NOT NULL DEFAULT ''")
            database.execSQL("ALTER TABLE set_logs ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
            database.execSQL("ALTER TABLE set_logs ADD COLUMN isSynced INTEGER NOT NULL DEFAULT 0")
            database.execSQL("ALTER TABLE set_logs ADD COLUMN isDeleted INTEGER NOT NULL DEFAULT 0")

            database.execSQL("UPDATE routines SET uuid = lower(hex(randomblob(4))) || '-' || lower(hex(randomblob(2))) || '-4' || substr(lower(hex(randomblob(2))), 2) || '-' || substr('89ab', (random() & 3) + 1, 1) || substr(lower(hex(randomblob(2))), 2) || '-' || lower(hex(randomblob(6))) WHERE uuid = ''")
            database.execSQL("UPDATE sessions SET uuid = lower(hex(randomblob(4))) || '-' || lower(hex(randomblob(2))) || '-4' || substr(lower(hex(randomblob(2))), 2) || '-' || substr('89ab', (random() & 3) + 1, 1) || substr(lower(hex(randomblob(2))), 2) || '-' || lower(hex(randomblob(6))) WHERE uuid = ''")
            database.execSQL("UPDATE set_logs SET uuid = lower(hex(randomblob(4))) || '-' || lower(hex(randomblob(2))) || '-4' || substr(lower(hex(randomblob(2))), 2) || '-' || substr('89ab', (random() & 3) + 1, 1) || substr(lower(hex(randomblob(2))), 2) || '-' || lower(hex(randomblob(6))) WHERE uuid = ''")

            database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_routines_uuid ON routines (uuid)")
            database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_sessions_uuid ON sessions (uuid)")
            database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_set_logs_uuid ON set_logs (uuid)")
        }
    }

    @JvmField
    val MIGRATION_4_5: Migration = object : Migration(4, 5) {
        override fun migrate(database: SupportSQLiteDatabase) {
            database.execSQL("ALTER TABLE sessions ADD COLUMN routine_uuid TEXT")
            database.execSQL(
                "UPDATE sessions SET routine_uuid = " +
                    "(SELECT uuid FROM routines WHERE routines.id = sessions.routine_id) " +
                    "WHERE routine_id IS NOT NULL"
            )
            database.execSQL("ALTER TABLE set_logs ADD COLUMN session_uuid TEXT NOT NULL DEFAULT ''")
            database.execSQL(
                "UPDATE set_logs SET session_uuid = " +
                    "(SELECT uuid FROM sessions WHERE sessions.id = set_logs.session_id)"
            )
        }
    }

    @JvmField
    val MIGRATION_5_6: Migration = object : Migration(5, 6) {
        override fun migrate(database: SupportSQLiteDatabase) {
            database.execSQL("ALTER TABLE set_logs ADD COLUMN set_type TEXT NOT NULL DEFAULT 'NORMAL'")
        }
    }

    @JvmField
    val MIGRATION_6_7: Migration = object : Migration(6, 7) {
        override fun migrate(database: SupportSQLiteDatabase) {
            database.execSQL("ALTER TABLE set_logs ADD COLUMN notes TEXT NOT NULL DEFAULT ''")
        }
    }

    @JvmField
    val MIGRATION_7_8: Migration = object : Migration(7, 8) {
        override fun migrate(database: SupportSQLiteDatabase) {
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS meal_logs (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "uuid TEXT NOT NULL, dateEpochMillis INTEGER NOT NULL, " +
                    "mealType TEXT NOT NULL, foodName TEXT NOT NULL, " +
                    "calories REAL NOT NULL, proteinGrams REAL NOT NULL, " +
                    "carbsGrams REAL NOT NULL, fatGrams REAL NOT NULL, " +
                    "updatedAt INTEGER NOT NULL, isSynced INTEGER NOT NULL, " +
                    "isDeleted INTEGER NOT NULL)"
            )
            database.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS index_meal_logs_uuid " +
                    "ON meal_logs (uuid)"
            )
        }
    }

    @JvmField
    val MIGRATION_8_9: Migration = object : Migration(8, 9) {
        override fun migrate(database: SupportSQLiteDatabase) {
            // Additive-only upgrades (zero DROP TABLE) preserving 100% of existing user records
            database.execSQL("ALTER TABLE routines ADD COLUMN category TEXT NOT NULL DEFAULT ''")
            database.execSQL("ALTER TABLE routines ADD COLUMN scheduledOrCreatedAt INTEGER NOT NULL DEFAULT 0")
            database.execSQL(
                "UPDATE routines SET scheduledOrCreatedAt = updatedAt " +
                    "WHERE scheduledOrCreatedAt = 0 AND updatedAt > 0"
            )

            database.execSQL("ALTER TABLE sessions ADD COLUMN category TEXT NOT NULL DEFAULT ''")

            database.execSQL("ALTER TABLE meal_logs ADD COLUMN mealTag TEXT NOT NULL DEFAULT ''")

            database.execSQL(
                "CREATE TABLE IF NOT EXISTS meal_groups (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "uuid TEXT NOT NULL, " +
                    "name TEXT NOT NULL, " +
                    "sortOrder INTEGER NOT NULL, " +
                    "updatedAt INTEGER NOT NULL, " +
                    "isDeleted INTEGER NOT NULL)"
            )
            database.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS index_meal_groups_uuid " +
                    "ON meal_groups (uuid)"
            )

            seedDefaultMealGroups(database)
        }
    }

    @JvmField
    val MIGRATION_9_10: Migration = object : Migration(9, 10) {
        override fun migrate(database: SupportSQLiteDatabase) {
            // Additive-only: track pending cloud uploads of custom meal groups (zero DROP TABLE)
            database.execSQL("ALTER TABLE meal_groups ADD COLUMN isSynced INTEGER NOT NULL DEFAULT 0")
        }
    }

    @JvmField
    val MIGRATION_10_11: Migration = object : Migration(10, 11) {
        override fun migrate(database: SupportSQLiteDatabase) {
            // Additive-only: body measurements stored canonically in kg & cm (zero DROP TABLE)
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS body_measurements (" +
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
                    "isDeleted INTEGER NOT NULL DEFAULT 0)"
            )
            database.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS index_body_measurements_uuid " +
                    "ON body_measurements (uuid)"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_body_measurements_date " +
                    "ON body_measurements (dateEpochMillis)"
            )
        }
    }

    @JvmField
    val MIGRATION_11_12: Migration = object : Migration(11, 12) {
        override fun migrate(database: SupportSQLiteDatabase) {
            // Additive-only: bilateral limbs, neck & computed Navy/Classic body fat (zero DROP TABLE)
            database.execSQL("ALTER TABLE body_measurements ADD COLUMN neckCm REAL")
            database.execSQL("ALTER TABLE body_measurements ADD COLUMN leftArmCm REAL")
            database.execSQL("ALTER TABLE body_measurements ADD COLUMN rightArmCm REAL")
            database.execSQL("ALTER TABLE body_measurements ADD COLUMN leftForearmCm REAL")
            database.execSQL("ALTER TABLE body_measurements ADD COLUMN rightForearmCm REAL")
            database.execSQL("ALTER TABLE body_measurements ADD COLUMN leftThighCm REAL")
            database.execSQL("ALTER TABLE body_measurements ADD COLUMN rightThighCm REAL")
            database.execSQL("ALTER TABLE body_measurements ADD COLUMN leftCalfCm REAL")
            database.execSQL("ALTER TABLE body_measurements ADD COLUMN rightCalfCm REAL")
            database.execSQL("ALTER TABLE body_measurements ADD COLUMN navyBodyFatPercent REAL")
            database.execSQL("ALTER TABLE body_measurements ADD COLUMN classicBodyFatPercent REAL")
        }
    }

    @JvmField
    val MIGRATION_12_13: Migration = object : Migration(12, 13) {
        override fun migrate(database: SupportSQLiteDatabase) {
            database.execSQL("ALTER TABLE routines ADD COLUMN exercise_configs_json TEXT NOT NULL DEFAULT ''")
        }
    }

    @JvmField
    val MIGRATION_13_14: Migration = object : Migration(13, 14) {
        override fun migrate(database: SupportSQLiteDatabase) {
            // Additive-only: local deterministic nutrition catalog table in Room (zero DROP TABLE)
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS nutrition_foods (" +
                    "foodId TEXT NOT NULL PRIMARY KEY, " +
                    "nameEs TEXT NOT NULL, " +
                    "nameEn TEXT NOT NULL, " +
                    "normalizedName TEXT NOT NULL, " +
                    "category TEXT NOT NULL, " +
                    "colorProfile TEXT NOT NULL, " +
                    "servingGrams INTEGER NOT NULL, " +
                    "servingEs TEXT NOT NULL, " +
                    "servingEn TEXT NOT NULL, " +
                    "caloriesPerServing REAL NOT NULL, " +
                    "proteinPerServing REAL NOT NULL, " +
                    "carbsPerServing REAL NOT NULL, " +
                    "fatPerServing REAL NOT NULL, " +
                    "searchTokens TEXT NOT NULL, " +
                    "isMexicanDish INTEGER NOT NULL DEFAULT 0, " +
                    "source TEXT NOT NULL DEFAULT 'SEED_CATALOG', " +
                    "catalogVersion INTEGER NOT NULL DEFAULT 1, " +
                    "lastUsedAt INTEGER NOT NULL DEFAULT 0)"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_nutrition_foods_normalizedName " +
                    "ON nutrition_foods (normalizedName)"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_nutrition_foods_category " +
                    "ON nutrition_foods (category)"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_nutrition_foods_lastUsedAt " +
                    "ON nutrition_foods (lastUsedAt)"
            )
        }
    }

    @JvmField
    val MIGRATION_14_15: Migration = object : Migration(14, 15) {
        override fun migrate(database: SupportSQLiteDatabase) {
            // Additive-only: canonical exercise_catalog table + exercise_id on set_logs (zero DROP TABLE)
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS exercise_catalog (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "name TEXT NOT NULL, " +
                    "normalized_name TEXT NOT NULL, " +
                    "primary_muscle TEXT NOT NULL, " +
                    "secondary_muscles TEXT NOT NULL DEFAULT '', " +
                    "equipment TEXT NOT NULL DEFAULT '', " +
                    "is_custom INTEGER NOT NULL DEFAULT 0, " +
                    "updated_at INTEGER NOT NULL DEFAULT 0)"
            )
            database.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS index_exercise_catalog_normalized_name " +
                    "ON exercise_catalog (normalized_name)"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_exercise_catalog_primary_muscle " +
                    "ON exercise_catalog (primary_muscle)"
            )

            database.execSQL("ALTER TABLE set_logs ADD COLUMN exercise_id INTEGER NOT NULL DEFAULT 0")
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_set_logs_exercise_id " +
                    "ON set_logs (exercise_id)"
            )

            // Normalize legacy misspellings in set_logs and routines without data loss
            database.execSQL(
                "UPDATE set_logs SET exercise_name = 'Sentadilla en máquina Smith' " +
                    "WHERE LOWER(TRIM(exercise_name)) = 'sentadilla libre en máquina smith' " +
                    "OR LOWER(TRIM(exercise_name)) = 'sentadilla libre en maquina smith'"
            )
            database.execSQL(
                "UPDATE set_logs SET exercise_name = 'Elevación de talones de pie en máquina' " +
                    "WHERE LOWER(TRIM(exercise_name)) = 'elevacion de talones de pie en máquina' " +
                    "OR LOWER(TRIM(exercise_name)) = 'elevacion de talones de pie en maquina'"
            )
            database.execSQL(
                "UPDATE routines SET exercise_names = REPLACE(exercise_names, 'Sentadilla libre en máquina smith', 'Sentadilla en máquina Smith'), " +
                    "exercise_configs_json = REPLACE(exercise_configs_json, 'Sentadilla libre en máquina smith', 'Sentadilla en máquina Smith') " +
                    "WHERE exercise_names LIKE '%Sentadilla libre en máquina smith%' OR exercise_configs_json LIKE '%Sentadilla libre en máquina smith%'"
            )
            database.execSQL(
                "UPDATE routines SET exercise_names = REPLACE(exercise_names, 'Elevacion de talones de pie en máquina', 'Elevación de talones de pie en máquina'), " +
                    "exercise_configs_json = REPLACE(exercise_configs_json, 'Elevacion de talones de pie en máquina', 'Elevación de talones de pie en máquina') " +
                    "WHERE exercise_names LIKE '%Elevacion de talones de pie en máquina%' OR exercise_configs_json LIKE '%Elevacion de talones de pie en máquina%'"
            )
        }
    }

    @JvmField
    val ALL_MIGRATIONS: Array<Migration> = arrayOf(
        MIGRATION_3_4,
        MIGRATION_4_5,
        MIGRATION_5_6,
        MIGRATION_6_7,
        MIGRATION_7_8,
        MIGRATION_8_9,
        MIGRATION_9_10,
        MIGRATION_10_11,
        MIGRATION_11_12,
        MIGRATION_12_13,
        MIGRATION_13_14,
        MIGRATION_14_15
    )

    @JvmStatic
    fun seedDefaultMealGroups(database: SupportSQLiteDatabase) {
        val now = System.currentTimeMillis()
        database.execSQL(
            "INSERT OR IGNORE INTO meal_groups " +
                "(uuid, name, sortOrder, updatedAt, isDeleted) " +
                "VALUES ('DESAYUNO', 'Desayuno', 0, $now, 0)"
        )
        database.execSQL(
            "INSERT OR IGNORE INTO meal_groups " +
                "(uuid, name, sortOrder, updatedAt, isDeleted) " +
                "VALUES ('COMIDA', 'Comida', 1, $now, 0)"
        )
        database.execSQL(
            "INSERT OR IGNORE INTO meal_groups " +
                "(uuid, name, sortOrder, updatedAt, isDeleted) " +
                "VALUES ('CENA', 'Cena', 2, $now, 0)"
        )
        database.execSQL(
            "INSERT OR IGNORE INTO meal_groups " +
                "(uuid, name, sortOrder, updatedAt, isDeleted) " +
                "VALUES ('SNACK', 'Snack', 3, $now, 0)"
        )
    }
}
