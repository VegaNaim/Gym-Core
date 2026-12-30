package com.gymcore.app.data.local

import androidx.sqlite.db.SupportSQLiteDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy
import java.sql.Connection
import java.sql.DriverManager
import java.util.Locale

/**
 * Automated migration shield validating the full Room SQLite migration chain
 * of gym_core.db from version 3 through version 13 on real SQLite:
 * - Verifies zero DROP TABLE statements across all migrations
 * - Verifies 100% preservation of pre-existing user rows (routines, sessions, set_logs, meal_logs)
 * - Verifies exact final column schemas, defaults, unique indices and preloaded meal_groups
 */
class RoomMigrationTest {

    @Test
    fun migratesCompleteChainFromVersion3ToVersion12WithoutDataLossOrDropTable() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { conn ->
            val executedSqlLog = mutableListOf<String>()
            val db = createSqliteProxy(conn, executedSqlLog)

            // 1. Create exact Version 3 schema
            exec(
                conn,
                "CREATE TABLE routines (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "name TEXT NOT NULL, " +
                    "notes TEXT, " +
                    "exercise_names TEXT)"
            )
            exec(
                conn,
                "CREATE TABLE sessions (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "routine_id INTEGER, " +
                    "session_name TEXT, " +
                    "start_timestamp INTEGER, " +
                    "duration_seconds INTEGER NOT NULL, " +
                    "is_finished INTEGER NOT NULL)"
            )
            exec(
                conn,
                "CREATE TABLE set_logs (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "session_id INTEGER NOT NULL, " +
                    "exercise_name TEXT NOT NULL, " +
                    "set_number INTEGER NOT NULL, " +
                    "weight_kg REAL NOT NULL, " +
                    "reps INTEGER NOT NULL, " +
                    "is_completed INTEGER NOT NULL)"
            )

            // 2. Seed pre-existing v3 user records
            exec(
                conn,
                "INSERT INTO routines (id, name, notes, exercise_names) " +
                    "VALUES (10, 'Torso Fuerza', 'Progresión lineal', 'Press banca, Remo con barra')"
            )
            exec(
                conn,
                "INSERT INTO sessions (id, routine_id, session_name, start_timestamp, duration_seconds, is_finished) " +
                    "VALUES (20, 10, 'Torso Fuerza', 1730000000000, 3420, 1)"
            )
            exec(
                conn,
                "INSERT INTO set_logs (id, session_id, exercise_name, set_number, weight_kg, reps, is_completed) " +
                    "VALUES (30, 20, 'Press banca', 1, 82.5, 6, 1)"
            )

            // 3. Execute v3 -> v4 -> v5 -> v6 -> v7 -> v8
            Migrations.MIGRATION_3_4.migrate(db)
            Migrations.MIGRATION_4_5.migrate(db)
            Migrations.MIGRATION_5_6.migrate(db)
            Migrations.MIGRATION_6_7.migrate(db)
            Migrations.MIGRATION_7_8.migrate(db)

            // Seed pre-existing v8 user meal log before migrating to v9
            exec(
                conn,
                "INSERT INTO meal_logs (id, uuid, dateEpochMillis, mealType, foodName, " +
                    "calories, proteinGrams, carbsGrams, fatGrams, updatedAt, isSynced, isDeleted) " +
                    "VALUES (40, 'meal-v8-uuid', 1735000000000, 'COMIDA', 'Enchiladas rojas de pollo', " +
                    "510.0, 32.0, 46.0, 21.5, 1735000005000, 1, 0)"
            )

            // 4. Execute v8 -> v9
            Migrations.MIGRATION_8_9.migrate(db)

            // 4b. Execute v9 -> v10 (meal_groups.isSynced for cloud sync)
            Migrations.MIGRATION_9_10.migrate(db)

            // 4c. Execute v10 -> v11 (body_measurements additive table)
            Migrations.MIGRATION_10_11.migrate(db)

            // Seed pre-existing v11 body measurement (with armCm & thighCm) before migrating to v12
            exec(
                conn,
                "INSERT INTO body_measurements (uuid, dateEpochMillis, weightKg, waistCm, armCm, thighCm, updatedAt) " +
                    "VALUES ('bm-v11-legacy', 1735500000000, 78.2, 83.5, 38.5, 59.0, 1735500001000)"
            )

            // 4d. Execute v11 -> v12 (bilateral limbs, neck & Navy/Classic body fat additive columns)
            Migrations.MIGRATION_11_12.migrate(db)

            // 4e. Execute v12 -> v13 (per-exercise target sets, reps & rest config JSON)
            Migrations.MIGRATION_12_13.migrate(db)

            // 4f. Execute v13 -> v14 (local deterministic nutrition_foods catalog table)
            Migrations.MIGRATION_13_14.migrate(db)

            // Seed legacy misspelled exercise names before v14 -> v15 normalization
            exec(
                conn,
                "INSERT INTO set_logs (id, session_id, session_uuid, exercise_name, set_number, " +
                    "weight_kg, reps, set_type, notes, is_completed, uuid, updatedAt, isSynced, isDeleted) " +
                    "VALUES (31, 20, 'sess-legacy', 'Sentadilla libre en máquina smith', 1, 100.0, 8, 'NORMAL', '', 1, 'set-smith', 1735500001000, 0, 0)"
            )
            exec(
                conn,
                "INSERT INTO set_logs (id, session_id, session_uuid, exercise_name, set_number, " +
                    "weight_kg, reps, set_type, notes, is_completed, uuid, updatedAt, isSynced, isDeleted) " +
                    "VALUES (32, 20, 'sess-legacy', 'Elevacion de talones de pie en máquina', 1, 80.0, 12, 'NORMAL', '', 1, 'set-calf', 1735500001000, 0, 0)"
            )

            // 4g. Execute v14 -> v15 (exercise_catalog table, set_logs.exercise_id & legacy spelling fix)
            Migrations.MIGRATION_14_15.migrate(db)

            // 5. Verify ZERO DROP TABLE statements anywhere in the migration chain
            assertFalse("Expected migration SQL statements to be recorded", executedSqlLog.isEmpty())
            for (sql in executedSqlLog) {
                val upper = sql.uppercase(Locale.US)
                assertFalse(
                    "Forbidden DROP TABLE found in migration SQL: $sql",
                    upper.contains("DROP TABLE")
                )
            }

            // 6. Verify ALL_MIGRATIONS chain continuity (3 -> 4 -> ... -> 14 -> 15)
            assertEquals(12, Migrations.ALL_MIGRATIONS.size)
            var expectedVersion = 3
            for (m in Migrations.ALL_MIGRATIONS) {
                assertEquals(expectedVersion, m.startVersion)
                assertEquals(expectedVersion + 1, m.endVersion)
                expectedVersion++
            }
            assertEquals(15, expectedVersion)

            // 6b. Verify legacy exercise spelling normalization in set_logs
            conn.createStatement().use { st ->
                st.executeQuery("SELECT exercise_name, exercise_id FROM set_logs WHERE id = 31").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("Sentadilla en máquina Smith", rs.getString("exercise_name"))
                    assertEquals(0L, rs.getLong("exercise_id"))
                }
                st.executeQuery("SELECT exercise_name, exercise_id FROM set_logs WHERE id = 32").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("Elevación de talones de pie en máquina", rs.getString("exercise_name"))
                    assertEquals(0L, rs.getLong("exercise_id"))
                }
            }

            // 7. Verify 100% data preservation of v3 routines -> v13
            val routineUuid: String?
            conn.createStatement().use { st ->
                st.executeQuery("SELECT * FROM routines WHERE id = 10").use { rs ->
                    assertTrue("Pre-existing v3 routine lost!", rs.next())
                    assertEquals("Torso Fuerza", rs.getString("name"))
                    assertEquals("Progresión lineal", rs.getString("notes"))
                    assertEquals("Press banca, Remo con barra", rs.getString("exercise_names"))
                    routineUuid = rs.getString("uuid")
                    assertNotNull(routineUuid)
                    assertFalse("Generated UUID must not be empty", routineUuid!!.trim().isEmpty())
                    assertEquals("", rs.getString("category"))
                    assertEquals("", rs.getString("exercise_configs_json"))
                    assertEquals(0, rs.getInt("isDeleted"))
                }
            }

            // 8. Verify 100% data preservation of v3 sessions -> v9 + backfilled routine_uuid
            val sessionUuid: String?
            conn.createStatement().use { st ->
                st.executeQuery("SELECT * FROM sessions WHERE id = 20").use { rs ->
                    assertTrue("Pre-existing v3 session lost!", rs.next())
                    assertEquals(10L, rs.getLong("routine_id"))
                    assertEquals(routineUuid, rs.getString("routine_uuid"))
                    assertEquals("Torso Fuerza", rs.getString("session_name"))
                    assertEquals(1730000000000L, rs.getLong("start_timestamp"))
                    assertEquals(3420L, rs.getLong("duration_seconds"))
                    assertEquals(1, rs.getInt("is_finished"))
                    assertEquals("", rs.getString("category"))
                    sessionUuid = rs.getString("uuid")
                    assertNotNull(sessionUuid)
                    assertFalse(sessionUuid!!.trim().isEmpty())
                }
            }

            // 9. Verify 100% data preservation of v3 set_logs -> v9 + session_uuid + defaults
            conn.createStatement().use { st ->
                st.executeQuery("SELECT * FROM set_logs WHERE id = 30").use { rs ->
                    assertTrue("Pre-existing v3 set_log lost!", rs.next())
                    assertEquals(20L, rs.getLong("session_id"))
                    assertEquals(sessionUuid, rs.getString("session_uuid"))
                    assertEquals("Press banca", rs.getString("exercise_name"))
                    assertEquals(1, rs.getInt("set_number"))
                    assertEquals(82.5, rs.getDouble("weight_kg"), 0.001)
                    assertEquals(6, rs.getInt("reps"))
                    assertEquals("NORMAL", rs.getString("set_type"))
                    assertEquals("", rs.getString("notes"))
                    assertEquals(1, rs.getInt("is_completed"))
                }
            }

            // 10. Verify 100% data preservation of v8 meal_logs -> v9 + mealTag default
            conn.createStatement().use { st ->
                st.executeQuery("SELECT * FROM meal_logs WHERE id = 40").use { rs ->
                    assertTrue("Pre-existing v8 meal_log lost!", rs.next())
                    assertEquals("meal-v8-uuid", rs.getString("uuid"))
                    assertEquals("COMIDA", rs.getString("mealType"))
                    assertEquals("Enchiladas rojas de pollo", rs.getString("foodName"))
                    assertEquals(510.0, rs.getDouble("calories"), 0.001)
                    assertEquals(32.0, rs.getDouble("proteinGrams"), 0.001)
                    assertEquals(46.0, rs.getDouble("carbsGrams"), 0.001)
                    assertEquals(21.5, rs.getDouble("fatGrams"), 0.001)
                    assertEquals("", rs.getString("mealTag"))
                }
            }

            // 11. Verify meal_groups table seeded with all 4 defaults
            val defaultGroupUuids = HashSet<String>()
            conn.createStatement().use { st ->
                st.executeQuery("SELECT uuid, name, sortOrder, isDeleted FROM meal_groups ORDER BY sortOrder ASC").use { rs ->
                    while (rs.next()) {
                        defaultGroupUuids.add(rs.getString("uuid"))
                        assertEquals(0, rs.getInt("isDeleted"))
                    }
                }
            }
            assertEquals(
                setOf("DESAYUNO", "COMIDA", "CENA", "SNACK"),
                defaultGroupUuids
            )

            // 12. Verify exact column schemas across all 6 Room tables
            assertColumnsPresent(
                conn,
                "routines",
                listOf(
                    "id", "name", "notes", "exercise_names", "uuid", "updatedAt",
                    "isSynced", "isDeleted", "category", "scheduledOrCreatedAt",
                    "exercise_configs_json"
                )
            )
            assertColumnsPresent(
                conn,
                "sessions",
                listOf(
                    "id", "routine_id", "routine_uuid", "session_name", "start_timestamp",
                    "duration_seconds", "is_finished", "uuid", "updatedAt",
                    "isSynced", "isDeleted", "category"
                )
            )
            assertColumnsPresent(
                conn,
                "set_logs",
                listOf(
                    "id", "session_id", "session_uuid", "exercise_name", "set_number",
                    "weight_kg", "reps", "set_type", "notes", "is_completed",
                    "uuid", "updatedAt", "isSynced", "isDeleted", "exercise_id"
                )
            )
            assertColumnsPresent(
                conn,
                "exercise_catalog",
                listOf(
                    "id", "name", "normalized_name", "primary_muscle", "secondary_muscles",
                    "equipment", "is_custom", "updated_at"
                )
            )
            assertColumnsPresent(
                conn,
                "meal_logs",
                listOf(
                    "id", "uuid", "dateEpochMillis", "mealType", "foodName",
                    "calories", "proteinGrams", "carbsGrams", "fatGrams",
                    "updatedAt", "isSynced", "isDeleted", "mealTag"
                )
            )
            assertColumnsPresent(
                conn,
                "meal_groups",
                listOf(
                    "id", "uuid", "name", "sortOrder", "updatedAt", "isDeleted", "isSynced"
                )
            )
            assertColumnsPresent(
                conn,
                "body_measurements",
                listOf(
                    "id", "uuid", "dateEpochMillis", "weightKg", "waistCm", "chestCm",
                    "hipCm", "armCm", "thighCm", "neckCm", "leftArmCm", "rightArmCm",
                    "leftForearmCm", "rightForearmCm", "leftThighCm", "rightThighCm",
                    "leftCalfCm", "rightCalfCm", "bodyFatPercent", "navyBodyFatPercent",
                    "classicBodyFatPercent", "notes", "updatedAt",
                    "serverUpdatedAt", "isSynced", "isDeleted"
                )
            )

            // 12b. Verify exact types, NOT NULL flags, and Room default values on v9-v13 columns
            assertColumnSpec(conn, "routines", "category", "TEXT", true, "''")
            assertColumnSpec(conn, "routines", "scheduledOrCreatedAt", "INTEGER", true, "0")
            assertColumnSpec(conn, "routines", "exercise_configs_json", "TEXT", true, "''")
            assertColumnSpec(conn, "sessions", "category", "TEXT", true, "''")
            assertColumnSpec(conn, "meal_logs", "mealTag", "TEXT", true, "''")
            assertColumnSpec(conn, "meal_groups", "id", "INTEGER", true, null)
            assertColumnSpec(conn, "meal_groups", "uuid", "TEXT", true, null)
            assertColumnSpec(conn, "meal_groups", "name", "TEXT", true, null)
            assertColumnSpec(conn, "meal_groups", "sortOrder", "INTEGER", true, null)
            assertColumnSpec(conn, "meal_groups", "updatedAt", "INTEGER", true, null)
            assertColumnSpec(conn, "meal_groups", "isDeleted", "INTEGER", true, null)
            assertColumnSpec(conn, "meal_groups", "isSynced", "INTEGER", true, "0")

            assertColumnSpec(conn, "body_measurements", "id", "INTEGER", true, null)
            assertColumnSpec(conn, "body_measurements", "uuid", "TEXT", true, null)
            assertColumnSpec(conn, "body_measurements", "dateEpochMillis", "INTEGER", true, null)
            assertColumnSpec(conn, "body_measurements", "weightKg", "REAL", false, null)
            assertColumnSpec(conn, "body_measurements", "waistCm", "REAL", false, null)
            assertColumnSpec(conn, "body_measurements", "chestCm", "REAL", false, null)
            assertColumnSpec(conn, "body_measurements", "hipCm", "REAL", false, null)
            assertColumnSpec(conn, "body_measurements", "armCm", "REAL", false, null)
            assertColumnSpec(conn, "body_measurements", "thighCm", "REAL", false, null)
            assertColumnSpec(conn, "body_measurements", "neckCm", "REAL", false, null)
            assertColumnSpec(conn, "body_measurements", "leftArmCm", "REAL", false, null)
            assertColumnSpec(conn, "body_measurements", "rightArmCm", "REAL", false, null)
            assertColumnSpec(conn, "body_measurements", "leftForearmCm", "REAL", false, null)
            assertColumnSpec(conn, "body_measurements", "rightForearmCm", "REAL", false, null)
            assertColumnSpec(conn, "body_measurements", "leftThighCm", "REAL", false, null)
            assertColumnSpec(conn, "body_measurements", "rightThighCm", "REAL", false, null)
            assertColumnSpec(conn, "body_measurements", "leftCalfCm", "REAL", false, null)
            assertColumnSpec(conn, "body_measurements", "rightCalfCm", "REAL", false, null)
            assertColumnSpec(conn, "body_measurements", "bodyFatPercent", "REAL", false, null)
            assertColumnSpec(conn, "body_measurements", "navyBodyFatPercent", "REAL", false, null)
            assertColumnSpec(conn, "body_measurements", "classicBodyFatPercent", "REAL", false, null)
            assertColumnSpec(conn, "body_measurements", "notes", "TEXT", true, "''")
            assertColumnSpec(conn, "body_measurements", "updatedAt", "INTEGER", true, null)
            assertColumnSpec(conn, "body_measurements", "serverUpdatedAt", "INTEGER", true, "0")
            assertColumnSpec(conn, "body_measurements", "isSynced", "INTEGER", true, "0")
            assertColumnSpec(conn, "body_measurements", "isDeleted", "INTEGER", true, "0")

            // 13. Verify unique UUID indices and date index across all 6 tables
            assertUniqueIndexPresent(conn, "routines", "index_routines_uuid")
            assertUniqueIndexPresent(conn, "sessions", "index_sessions_uuid")
            assertUniqueIndexPresent(conn, "set_logs", "index_set_logs_uuid")
            assertUniqueIndexPresent(conn, "meal_logs", "index_meal_logs_uuid")
            assertUniqueIndexPresent(conn, "meal_groups", "index_meal_groups_uuid")
            assertUniqueIndexPresent(conn, "body_measurements", "index_body_measurements_uuid")
            assertIndexPresent(conn, "body_measurements", "index_body_measurements_date")

            // 14. Verify v11 body_measurement row preserved intact AND v12 bilateral + Navy/Classic writes succeed
            conn.createStatement().use { st ->
                st.executeQuery("SELECT * FROM body_measurements WHERE uuid = 'bm-v11-legacy'").use { rs ->
                    assertTrue("Pre-existing v11 body measurement lost!", rs.next())
                    assertEquals(78.2, rs.getDouble("weightKg"), 0.001)
                    assertEquals(38.5, rs.getDouble("armCm"), 0.001)
                    assertEquals(59.0, rs.getDouble("thighCm"), 0.001)
                }
            }
            exec(
                conn,
                "INSERT INTO body_measurements (uuid, dateEpochMillis, weightKg, neckCm, " +
                    "leftArmCm, rightArmCm, navyBodyFatPercent, classicBodyFatPercent, updatedAt) " +
                    "VALUES ('bm-mig-v12', 1736000000000, 77.4, 39.2, 38.1, 38.5, 15.8, 17.4, 1736000001000)"
            )
            conn.createStatement().use { st ->
                st.executeQuery("SELECT * FROM body_measurements WHERE uuid = 'bm-mig-v12'").use { rs ->
                    assertTrue(rs.next())
                    assertEquals(77.4, rs.getDouble("weightKg"), 0.001)
                    assertEquals(39.2, rs.getDouble("neckCm"), 0.001)
                    assertEquals(38.1, rs.getDouble("leftArmCm"), 0.001)
                    assertEquals(38.5, rs.getDouble("rightArmCm"), 0.001)
                    assertEquals(15.8, rs.getDouble("navyBodyFatPercent"), 0.001)
                    assertEquals(17.4, rs.getDouble("classicBodyFatPercent"), 0.001)
                    assertEquals("", rs.getString("notes"))
                    assertEquals(0L, rs.getLong("serverUpdatedAt"))
                    assertEquals(0, rs.getInt("isSynced"))
                    assertEquals(0, rs.getInt("isDeleted"))
                }
            }
        }
    }

    @Test
    fun migration8To9IsIdempotentForDefaultMealGroupsAndBackfillsRoutineTimestamps() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { conn ->
            val executedSqlLog = mutableListOf<String>()
            val db = createSqliteProxy(conn, executedSqlLog)

            // Minimal v8 schema
            exec(
                conn,
                "CREATE TABLE routines (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "name TEXT NOT NULL, notes TEXT, exercise_names TEXT, uuid TEXT NOT NULL, " +
                    "updatedAt INTEGER NOT NULL, isSynced INTEGER NOT NULL, isDeleted INTEGER NOT NULL)"
            )
            exec(
                conn,
                "CREATE TABLE sessions (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "routine_id INTEGER, routine_uuid TEXT, session_name TEXT, start_timestamp INTEGER, " +
                    "duration_seconds INTEGER NOT NULL, is_finished INTEGER NOT NULL, uuid TEXT NOT NULL, " +
                    "updatedAt INTEGER NOT NULL, isSynced INTEGER NOT NULL, isDeleted INTEGER NOT NULL)"
            )
            exec(
                conn,
                "CREATE TABLE meal_logs (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "uuid TEXT NOT NULL, dateEpochMillis INTEGER NOT NULL, mealType TEXT NOT NULL, " +
                    "foodName TEXT NOT NULL, calories REAL NOT NULL, proteinGrams REAL NOT NULL, " +
                    "carbsGrams REAL NOT NULL, fatGrams REAL NOT NULL, updatedAt INTEGER NOT NULL, " +
                    "isSynced INTEGER NOT NULL, isDeleted INTEGER NOT NULL)"
            )

            exec(
                conn,
                "INSERT INTO routines (id, name, notes, exercise_names, uuid, updatedAt, isSynced, isDeleted) " +
                    "VALUES (1, 'Pierna', '', 'Sentadilla', 'r-1', 1732000000000, 1, 0)"
            )

            Migrations.MIGRATION_8_9.migrate(db)
            // Calling seedDefaultMealGroups a second time must not duplicate defaults
            Migrations.seedDefaultMealGroups(db)

            conn.createStatement().use { st ->
                st.executeQuery("SELECT scheduledOrCreatedAt FROM routines WHERE id = 1").use { rs ->
                    assertTrue(rs.next())
                    assertEquals(1732000000000L, rs.getLong("scheduledOrCreatedAt"))
                }
            }

            conn.createStatement().use { st ->
                st.executeQuery("SELECT COUNT(*) FROM meal_groups").use { rs ->
                    assertTrue(rs.next())
                    assertEquals(4, rs.getInt(1))
                }
            }

            // Also verify fresh v10 schema (with isSynced NOT NULL DEFAULT 0) accepts seedDefaultMealGroups
            Migrations.MIGRATION_9_10.migrate(db)
            Migrations.seedDefaultMealGroups(db)
            conn.createStatement().use { st ->
                st.executeQuery("SELECT COUNT(*) FROM meal_groups WHERE isSynced = 0").use { rs ->
                    assertTrue(rs.next())
                    assertEquals(4, rs.getInt(1))
                }
            }
        }
    }

    @Test
    @Throws(Exception::class)
    fun migration13To14_createsNutritionFoodsTablePreservingExistingMealsAndWorkouts() {
        val url = "jdbc:sqlite::memory:"
        val executedSql = ArrayList<String>()

        DriverManager.getConnection(url).use { conn ->
            val db = createSqliteProxy(conn, executedSql)

            // Build a v13 schema with existing workout + meal data
            exec(
                conn,
                "CREATE TABLE routines (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "name TEXT NOT NULL, notes TEXT, exercise_names TEXT NOT NULL, " +
                    "uuid TEXT NOT NULL, updatedAt INTEGER NOT NULL, " +
                    "isSynced INTEGER NOT NULL, isDeleted INTEGER NOT NULL, " +
                    "category TEXT NOT NULL DEFAULT '', scheduledOrCreatedAt INTEGER NOT NULL DEFAULT 0, " +
                    "exercise_configs_json TEXT NOT NULL DEFAULT '')"
            )
            exec(
                conn,
                "CREATE TABLE meal_logs (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "uuid TEXT NOT NULL, dateEpochMillis INTEGER NOT NULL, mealType TEXT NOT NULL, " +
                    "foodName TEXT NOT NULL, calories REAL NOT NULL, proteinGrams REAL NOT NULL, " +
                    "carbsGrams REAL NOT NULL, fatGrams REAL NOT NULL, updatedAt INTEGER NOT NULL, " +
                    "isSynced INTEGER NOT NULL, isDeleted INTEGER NOT NULL, " +
                    "mealTag TEXT NOT NULL DEFAULT '')"
            )
            exec(
                conn,
                "INSERT INTO routines (id, name, notes, exercise_names, uuid, updatedAt, isSynced, isDeleted, category) " +
                    "VALUES (1, 'Torso Fuerza', 'Notas', 'Press banca', 'r-v13-1', 1736000000000, 1, 0, 'STRENGTH')"
            )
            exec(
                conn,
                "INSERT INTO meal_logs (id, uuid, dateEpochMillis, mealType, foodName, calories, " +
                    "proteinGrams, carbsGrams, fatGrams, updatedAt, isSynced, isDeleted, mealTag) " +
                    "VALUES (1, 'm-v13-1', 1736000000000, 'COMIDA', 'Tacos al pastor', 420.0, 26.0, 38.0, 18.0, " +
                    "1736000000000, 1, 0, 'HIGH_PROTEIN')"
            )

            // Execute additive migration 13 -> 14
            Migrations.MIGRATION_13_14.migrate(db)

            // Guarantee zero DROP TABLE statements
            for (sql in executedSql) {
                assertFalse("Forbidden DROP TABLE in MIGRATION_13_14: $sql", sql.uppercase(Locale.US).contains("DROP TABLE"))
            }

            // Pre-existing workout and meal rows must remain intact
            conn.createStatement().use { st ->
                st.executeQuery("SELECT name, category FROM routines WHERE uuid = 'r-v13-1'").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("Torso Fuerza", rs.getString("name"))
                    assertEquals("STRENGTH", rs.getString("category"))
                }
                st.executeQuery("SELECT foodName, calories, mealTag FROM meal_logs WHERE uuid = 'm-v13-1'").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("Tacos al pastor", rs.getString("foodName"))
                    assertEquals(420.0, rs.getDouble("calories"), 0.001)
                    assertEquals("HIGH_PROTEIN", rs.getString("mealTag"))
                }
            }

            // Verify exact Room TableInfo schema for nutrition_foods (18 columns + 3 indices)
            assertColumnsPresent(
                conn,
                "nutrition_foods",
                listOf(
                    "foodId", "nameEs", "nameEn", "normalizedName", "category", "colorProfile",
                    "servingGrams", "servingEs", "servingEn", "caloriesPerServing",
                    "proteinPerServing", "carbsPerServing", "fatPerServing", "searchTokens",
                    "isMexicanDish", "source", "catalogVersion", "lastUsedAt"
                )
            )
            assertColumnSpec(conn, "nutrition_foods", "foodId", "TEXT", true, null)
            assertColumnSpec(conn, "nutrition_foods", "servingGrams", "INTEGER", true, null)
            assertColumnSpec(conn, "nutrition_foods", "caloriesPerServing", "REAL", true, null)
            assertColumnSpec(conn, "nutrition_foods", "proteinPerServing", "REAL", true, null)
            assertColumnSpec(conn, "nutrition_foods", "carbsPerServing", "REAL", true, null)
            assertColumnSpec(conn, "nutrition_foods", "fatPerServing", "REAL", true, null)
            assertColumnSpec(conn, "nutrition_foods", "isMexicanDish", "INTEGER", true, "0")
            assertColumnSpec(conn, "nutrition_foods", "source", "TEXT", true, "'SEED_CATALOG'")
            assertColumnSpec(conn, "nutrition_foods", "catalogVersion", "INTEGER", true, "1")
            assertColumnSpec(conn, "nutrition_foods", "lastUsedAt", "INTEGER", true, "0")

            assertIndexPresent(conn, "nutrition_foods", "index_nutrition_foods_normalizedName")
            assertIndexPresent(conn, "nutrition_foods", "index_nutrition_foods_category")
            assertIndexPresent(conn, "nutrition_foods", "index_nutrition_foods_lastUsedAt")

            // Validate insert, default values, and updating lastUsedAt
            exec(
                conn,
                "INSERT INTO nutrition_foods (foodId, nameEs, nameEn, normalizedName, category, colorProfile, " +
                    "servingGrams, servingEs, servingEn, caloriesPerServing, proteinPerServing, " +
                    "carbsPerServing, fatPerServing, searchTokens, isMexicanDish, catalogVersion) " +
                    "VALUES ('tacos_al_pastor', 'Tacos al pastor', 'Al pastor tacos', 'tacos al pastor al pastor tacos', " +
                    "'MEAL', 'RED_SAUCE', 180, '3 piezas (180 g)', '3 pieces (180 g)', 420.0, 25.5, 38.0, 17.5, " +
                    "'taco|pastor|pork', 1, 2)"
            )
            exec(conn, "UPDATE nutrition_foods SET lastUsedAt = 1736000555000 WHERE foodId = 'tacos_al_pastor'")

            conn.createStatement().use { st ->
                st.executeQuery("SELECT * FROM nutrition_foods WHERE foodId = 'tacos_al_pastor'").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("Tacos al pastor", rs.getString("nameEs"))
                    assertEquals(180, rs.getInt("servingGrams"))
                    assertEquals(420.0, rs.getDouble("caloriesPerServing"), 0.001)
                    assertEquals(1, rs.getInt("isMexicanDish"))
                    assertEquals("SEED_CATALOG", rs.getString("source"))
                    assertEquals(2, rs.getInt("catalogVersion"))
                    assertEquals(1736000555000L, rs.getLong("lastUsedAt"))
                }
            }
        }
    }

    companion object {
        private fun assertColumnsPresent(
            conn: Connection,
            tableName: String,
            expectedColumns: List<String>
        ) {
            val actual = HashMap<String, String>()
            conn.createStatement().use { st ->
                st.executeQuery("PRAGMA table_info($tableName)").use { rs ->
                    while (rs.next()) {
                        actual[rs.getString("name")] = rs.getString("type")
                    }
                }
            }
            assertEquals(
                "Column count mismatch in table $tableName: ${actual.keys}",
                expectedColumns.size,
                actual.size
            )
            for (col in expectedColumns) {
                assertTrue("Missing column '$col' in table $tableName", actual.containsKey(col))
            }
        }

        private fun assertColumnSpec(
            conn: Connection,
            tableName: String,
            colName: String,
            expectedType: String,
            expectedNotNull: Boolean,
            expectedDefault: String?
        ) {
            conn.createStatement().use { st ->
                st.executeQuery("PRAGMA table_info($tableName)").use { rs ->
                    while (rs.next()) {
                        if (colName == rs.getString("name")) {
                            assertEquals(
                                "Type mismatch on $tableName.$colName",
                                expectedType,
                                rs.getString("type")
                            )
                            assertEquals(
                                "NOT NULL mismatch on $tableName.$colName",
                                if (expectedNotNull) 1 else 0,
                                rs.getInt("notnull")
                            )
                            assertEquals(
                                "Default mismatch on $tableName.$colName",
                                expectedDefault,
                                rs.getString("dflt_value")
                            )
                            return
                        }
                    }
                }
            }
            throw AssertionError("Column not found: $tableName.$colName")
        }

        private fun assertUniqueIndexPresent(
            conn: Connection,
            tableName: String,
            expectedIndexName: String
        ) {
            var foundUnique = false
            conn.createStatement().use { st ->
                st.executeQuery("PRAGMA index_list($tableName)").use { rs ->
                    while (rs.next()) {
                        if (expectedIndexName == rs.getString("name") && rs.getInt("unique") == 1) {
                            foundUnique = true
                            break
                        }
                    }
                }
            }
            assertTrue(
                "Missing unique index '$expectedIndexName' on table $tableName",
                foundUnique
            )
        }

        private fun assertIndexPresent(
            conn: Connection,
            tableName: String,
            expectedIndexName: String
        ) {
            var found = false
            conn.createStatement().use { st ->
                st.executeQuery("PRAGMA index_list($tableName)").use { rs ->
                    while (rs.next()) {
                        if (expectedIndexName == rs.getString("name")) {
                            found = true
                            break
                        }
                    }
                }
            }
            assertTrue("Missing index '$expectedIndexName' on table $tableName", found)
        }

        private fun exec(conn: Connection, sql: String) {
            conn.createStatement().use { st ->
                st.execute(sql)
            }
        }

        private fun createSqliteProxy(
            conn: Connection,
            executedSqlLog: MutableList<String>
        ): SupportSQLiteDatabase {
            return Proxy.newProxyInstance(
                SupportSQLiteDatabase::class.java.classLoader,
                arrayOf(SupportSQLiteDatabase::class.java)
            ) { _, method, args ->
                when (val name = method.name) {
                    "execSQL" -> {
                        if (args != null && args.isNotEmpty()) {
                            val sql = args[0] as String
                            executedSqlLog.add(sql)
                            if (args.size == 1) {
                                exec(conn, sql)
                            } else {
                                @Suppress("UNCHECKED_CAST")
                                val bindArgs = args[1] as? Array<Any?>
                                conn.prepareStatement(sql).use { ps ->
                                    if (bindArgs != null) {
                                        for (i in bindArgs.indices) {
                                            ps.setObject(i + 1, bindArgs[i])
                                        }
                                    }
                                    ps.execute()
                                }
                            }
                            return@newProxyInstance null
                        }
                        throw UnsupportedOperationException("Unexpected execSQL args")
                    }

                    "isOpen" -> !conn.isClosed
                    else -> throw UnsupportedOperationException("Unexpected DB method in migration: $name")
                }
            } as SupportSQLiteDatabase
        }
    }
}
