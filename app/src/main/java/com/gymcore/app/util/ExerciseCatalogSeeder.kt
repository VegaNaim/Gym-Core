package com.gymcore.app.util

import android.content.Context
import com.gymcore.app.data.local.AppDatabase
import com.gymcore.app.data.local.ExerciseCatalogEntity
import com.gymcore.app.models.MuscleGroup

/**
 * Idempotent Room seeder for `exercise_catalog` combining:
 * 1) Master 4-routine exercise muscle profiles (Pull, Push, Leg Day 1 Anterior, Leg Day 2 Posterior)
 * 2) Built-in `exercises_catalog.json` entries
 * 3) Existing user custom assignments from [CustomExerciseMuscleStore]
 *
 * Also normalizes legacy misspellings and links legacy `set_logs` rows where `exercise_id = 0`.
 */
object ExerciseCatalogSeeder {

    data class MasterExerciseSpec(
        val name: String,
        val primary: MuscleGroup,
        val secondary: List<MuscleGroup>,
        val equipment: String
    )

    @JvmField
    val MASTER_EXERCISES: List<MasterExerciseSpec> = listOf(
        // Pull
        MasterExerciseSpec(
            "Curl de bíceps con mancuernas",
            MuscleGroup.BICEPS,
            listOf(MuscleGroup.FOREARMS),
            "Mancuernas"
        ),
        MasterExerciseSpec(
            "Curl martillo con mancuernas",
            MuscleGroup.BICEPS,
            listOf(MuscleGroup.FOREARMS),
            "Mancuernas"
        ),
        MasterExerciseSpec(
            "Curl invertido con barra Z en polea",
            MuscleGroup.FOREARMS,
            listOf(MuscleGroup.BICEPS),
            "Polea"
        ),
        MasterExerciseSpec(
            "Jalón al pecho con barra Z en polea",
            MuscleGroup.LATS,
            listOf(
                MuscleGroup.UPPER_BACK,
                MuscleGroup.BICEPS,
                MuscleGroup.FOREARMS,
                MuscleGroup.REAR_DELTS,
                MuscleGroup.TRAPS
            ),
            "Polea"
        ),
        MasterExerciseSpec(
            "Remo en máquina",
            MuscleGroup.LATS,
            listOf(
                MuscleGroup.UPPER_BACK,
                MuscleGroup.REAR_DELTS,
                MuscleGroup.TRAPS,
                MuscleGroup.BICEPS,
                MuscleGroup.FOREARMS
            ),
            "Máquina"
        ),
        MasterExerciseSpec(
            "Pull over con barra Z en polea",
            MuscleGroup.LATS,
            listOf(
                MuscleGroup.TRICEPS,
                MuscleGroup.REAR_DELTS,
                MuscleGroup.ABS_CORE,
                MuscleGroup.CHEST
            ),
            "Polea"
        ),
        MasterExerciseSpec(
            "Curl de muñeca supino con mancuernas",
            MuscleGroup.FOREARMS,
            emptyList(),
            "Mancuernas"
        ),
        MasterExerciseSpec(
            "Curl de muñeca prono con mancuernas",
            MuscleGroup.FOREARMS,
            emptyList(),
            "Mancuernas"
        ),
        // Push
        MasterExerciseSpec(
            "Press de banca inclinado con barra",
            MuscleGroup.CHEST,
            listOf(MuscleGroup.FRONT_DELTS, MuscleGroup.TRICEPS),
            "Barra"
        ),
        MasterExerciseSpec(
            "Press de banca en máquina",
            MuscleGroup.CHEST,
            listOf(MuscleGroup.FRONT_DELTS, MuscleGroup.TRICEPS),
            "Máquina"
        ),
        MasterExerciseSpec(
            "Press militar en máquina",
            MuscleGroup.FRONT_DELTS,
            listOf(MuscleGroup.SIDE_DELTS, MuscleGroup.TRICEPS),
            "Máquina"
        ),
        MasterExerciseSpec(
            "Elevaciones laterales con mancuernas",
            MuscleGroup.SIDE_DELTS,
            listOf(MuscleGroup.TRAPS, MuscleGroup.FRONT_DELTS),
            "Mancuernas"
        ),
        MasterExerciseSpec(
            "Extensión de tríceps tras nuca en polea",
            MuscleGroup.TRICEPS,
            emptyList(),
            "Polea"
        ),
        MasterExerciseSpec(
            "Extensión de tríceps en polea",
            MuscleGroup.TRICEPS,
            emptyList(),
            "Polea"
        ),
        // Leg Day 1 (Anterior)
        MasterExerciseSpec(
            "Sentadilla en máquina Smith",
            MuscleGroup.QUADS,
            listOf(
                MuscleGroup.GLUTES,
                MuscleGroup.HAMSTRINGS,
                MuscleGroup.ADDUCTORS,
                MuscleGroup.LOWER_BACK,
                MuscleGroup.ABS_CORE
            ),
            "Máquina"
        ),
        MasterExerciseSpec(
            "Prensa",
            MuscleGroup.QUADS,
            listOf(MuscleGroup.GLUTES, MuscleGroup.HAMSTRINGS, MuscleGroup.ADDUCTORS),
            "Máquina"
        ),
        MasterExerciseSpec(
            "Extensión de cuádriceps en máquina",
            MuscleGroup.QUADS,
            emptyList(),
            "Máquina"
        ),
        MasterExerciseSpec(
            "Aducción de cadera en máquina",
            MuscleGroup.ADDUCTORS,
            listOf(MuscleGroup.GLUTES),
            "Máquina"
        ),
        MasterExerciseSpec(
            "Extensión de pantorrillas con piernas extendidas en máquina",
            MuscleGroup.CALVES,
            emptyList(),
            "Máquina"
        ),
        MasterExerciseSpec(
            "Elevación de talones de pie en máquina",
            MuscleGroup.CALVES,
            emptyList(),
            "Máquina"
        ),
        // Leg Day 2 (Posterior)
        MasterExerciseSpec(
            "Peso muerto rumano",
            MuscleGroup.HAMSTRINGS,
            listOf(
                MuscleGroup.GLUTES,
                MuscleGroup.LOWER_BACK,
                MuscleGroup.FOREARMS,
                MuscleGroup.TRAPS,
                MuscleGroup.ABS_CORE
            ),
            "Barra"
        ),
        MasterExerciseSpec(
            "Hip thrust con barra",
            MuscleGroup.GLUTES,
            listOf(
                MuscleGroup.HAMSTRINGS,
                MuscleGroup.QUADS,
                MuscleGroup.ADDUCTORS,
                MuscleGroup.ABS_CORE
            ),
            "Barra"
        ),
        MasterExerciseSpec(
            "Curl de femorales acostado en máquina",
            MuscleGroup.HAMSTRINGS,
            listOf(MuscleGroup.CALVES, MuscleGroup.GLUTES),
            "Máquina"
        ),
        MasterExerciseSpec(
            "Abducción de cadera en máquina",
            MuscleGroup.ABDUCTORS,
            listOf(MuscleGroup.GLUTES),
            "Máquina"
        )
    )

    @JvmStatic
    fun canonicalizeLegacyExerciseName(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return ""
        val norm = ExerciseCatalogMatcher.normalize(trimmed)
        return when (norm) {
            "sentadilla libre en maquina smith" -> "Sentadilla en máquina Smith"
            "elevacion de talones de pie en maquina" -> "Elevación de talones de pie en máquina"
            else -> trimmed
        }
    }

    @JvmStatic
    fun seedAsyncIfNeeded(context: Context, db: AppDatabase) {
        val appContext = context.applicationContext
        AppDatabase.databaseWriteExecutor.execute {
            try {
                seedSync(appContext, db)
            } catch (_: Exception) {
            }
        }
    }

    @JvmStatic
    fun seedSync(context: Context, db: AppDatabase) {
        val dao = db.exerciseCatalogDao()
        val now = System.currentTimeMillis()
        val customStore = LinkedHashMap(CustomExerciseMuscleStore.loadAll(context))
        var customStoreChanged = false

        // 1. Seed / update master 4-routine profiles (idempotent)
        for (spec in MASTER_EXERCISES) {
            val norm = ExerciseCatalogMatcher.normalize(spec.name)
            if (norm.isEmpty()) continue
            val secCsv = spec.secondary.joinToString(",") { it.key }
            val existing = dao.getByNormalizedNameSync(norm)
            if (existing == null) {
                dao.insert(
                    ExerciseCatalogEntity().apply {
                        name = spec.name
                        normalizedName = norm
                        primaryMuscle = spec.primary.key
                        secondaryMuscles = secCsv
                        equipment = spec.equipment
                        isCustom = false
                        updatedAt = now
                    }
                )
            } else if (!existing.isCustom) {
                dao.updateByNormalizedName(
                    norm, spec.name, spec.primary.key, secCsv, spec.equipment, now
                )
            }
            // Mirror into CustomExerciseMuscleStore only if user has not customized it yet
            if (!customStore.containsKey(norm)) {
                customStore[norm] = CustomExerciseMuscleStore.MuscleAssignment(
                    norm, spec.name, spec.primary, spec.secondary, spec.equipment, ""
                )
                customStoreChanged = true
            }
        }

        // 2. Seed built-in exercises_catalog.json entries (only if not already present)
        val builtIn = ExerciseCatalogMatcher.getCatalog(context)
        for (guide in builtIn) {
            val displayName = guide.nameEs?.trim().takeIf { !it.isNullOrEmpty() }
                ?: guide.nameEn?.trim().orEmpty()
            val primary = guide.primaryMuscleGroup ?: continue
            val norm = ExerciseCatalogMatcher.normalize(displayName)
            if (norm.isEmpty()) continue
            if (dao.getByNormalizedNameSync(norm) == null) {
                val secCsv = guide.secondaryMuscleGroups
                    .filter { it != primary }
                    .distinct()
                    .joinToString(",") { it.key }
                dao.insert(
                    ExerciseCatalogEntity().apply {
                        name = displayName
                        normalizedName = norm
                        primaryMuscle = primary.key
                        secondaryMuscles = secCsv
                        equipment = guide.equipmentEs?.trim().orEmpty()
                        isCustom = false
                        updatedAt = now
                    }
                )
            }
        }

        // 3. Seed existing user custom exercises from CustomExerciseMuscleStore
        for ((normKey, assignment) in customStore) {
            if (normKey.isEmpty()) continue
            val existing = dao.getByNormalizedNameSync(normKey)
            if (existing == null) {
                val secCsv = assignment.secondary.joinToString(",") { it.key }
                dao.insert(
                    ExerciseCatalogEntity().apply {
                        name = assignment.displayName.ifBlank { normKey }
                        normalizedName = normKey
                        primaryMuscle = assignment.primary.key
                        secondaryMuscles = secCsv
                        equipment = assignment.equipmentKey
                        isCustom = true
                        updatedAt = now
                    }
                )
            }
        }

        if (customStoreChanged) {
            CustomExerciseMuscleStore.persistAll(context, customStore)
        }

        // 4. Backfill exercise_id on legacy set_logs rows where exercise_id = 0
        val allCatalog = dao.getAllSync()
        val idByNorm = HashMap<String, Long>(allCatalog.size * 2)
        for (entry in allCatalog) {
            idByNorm[entry.normalizedName] = entry.id
        }
        val setLogDao = db.setLogDao()
        val unlinkedNames = setLogDao.getUnlinkedExerciseNamesSync()
        for (rawName in unlinkedNames) {
            val canonical = canonicalizeLegacyExerciseName(rawName)
            val norm = ExerciseCatalogMatcher.normalize(canonical)
            val matchedId = idByNorm[norm] ?: continue
            setLogDao.backfillExerciseIdByName(rawName, matchedId)
        }
    }
}
