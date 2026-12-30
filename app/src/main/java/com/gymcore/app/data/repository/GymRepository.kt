package com.gymcore.app.data.repository

import android.app.Application
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MediatorLiveData
import com.google.firebase.auth.FirebaseAuth
import com.gymcore.app.data.local.AppDatabase
import com.gymcore.app.data.local.BodyMeasurementDao
import com.gymcore.app.data.local.BodyMeasurementEntity
import com.gymcore.app.data.local.ExerciseCatalogDao
import com.gymcore.app.data.local.ExerciseCatalogEntity
import com.gymcore.app.data.local.MealGroupDao
import com.gymcore.app.data.local.MealGroupEntity
import com.gymcore.app.data.local.MealLogDao
import com.gymcore.app.data.local.MealLogEntity
import com.gymcore.app.data.local.MealTag
import com.gymcore.app.data.local.MealType
import com.gymcore.app.data.local.RoutineCategory
import com.gymcore.app.data.local.RoutineDao
import com.gymcore.app.data.local.RoutineEntity
import com.gymcore.app.data.local.SetLogDao
import com.gymcore.app.data.local.SetLogEntity
import com.gymcore.app.data.local.SetType
import com.gymcore.app.data.local.WorkoutSessionDao
import com.gymcore.app.data.local.WorkoutSessionEntity
import com.gymcore.app.models.AnalyticsData
import com.gymcore.app.models.ExerciseProgress
import com.gymcore.app.models.MuscleGroup
import com.gymcore.app.models.NutritionGoals
import com.gymcore.app.models.RoutineExerciseConfig
import com.gymcore.app.models.SetLog
import com.gymcore.app.util.ExerciseMuscleResolver
import com.gymcore.app.util.PastSessionEditorEngine
import com.gymcore.app.util.PrCalculator
import com.gymcore.app.util.WorkoutVolumeCalculator
import com.gymcore.app.utils.UnitConverter
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Collections
import java.util.LinkedHashSet
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.atomic.AtomicReference
import java.util.function.Consumer
import kotlin.math.max

open class GymRepository(application: Application) {

    class BackupSnapshot @JvmOverloads constructor(
        routines: List<RoutineEntity>?,
        sessions: List<WorkoutSessionEntity>?,
        sets: List<SetLogEntity>?,
        meals: List<MealLogEntity>? = emptyList(),
        mealGroups: List<MealGroupEntity>? = emptyList(),
        bodyMeasurements: List<BodyMeasurementEntity>? = emptyList()
    ) {
        @JvmField
        val routines: List<RoutineEntity> = routines ?: emptyList()

        @JvmField
        val sessions: List<WorkoutSessionEntity> = sessions ?: emptyList()

        @JvmField
        val sets: List<SetLogEntity> = sets ?: emptyList()

        @JvmField
        val meals: List<MealLogEntity> = meals ?: emptyList()

        @JvmField
        val mealGroups: List<MealGroupEntity> = mealGroups ?: emptyList()

        @JvmField
        val bodyMeasurements: List<BodyMeasurementEntity> = bodyMeasurements ?: emptyList()
    }

    class BodyMeasurementInput {
        @JvmField var dateEpochMillis: Long = 0L
        @JvmField var weightKg: Double? = null
        @JvmField var neckCm: Double? = null
        @JvmField var waistCm: Double? = null
        @JvmField var chestCm: Double? = null
        @JvmField var hipCm: Double? = null
        @JvmField var leftArmCm: Double? = null
        @JvmField var rightArmCm: Double? = null
        @JvmField var leftForearmCm: Double? = null
        @JvmField var rightForearmCm: Double? = null
        @JvmField var leftThighCm: Double? = null
        @JvmField var rightThighCm: Double? = null
        @JvmField var leftCalfCm: Double? = null
        @JvmField var rightCalfCm: Double? = null
        @JvmField var bodyFatPercent: Double? = null
        @JvmField var navyBodyFatPercent: Double? = null
        @JvmField var classicBodyFatPercent: Double? = null
        @JvmField var notes: String? = null
    }

    class ActiveSessionSnapshot(
        @JvmField val session: WorkoutSessionEntity,
        sets: List<SetLogEntity>?
    ) {
        @JvmField
        val sets: List<SetLogEntity> = if (sets == null) ArrayList() else ArrayList(sets)
    }

    class LoggedSetResult(
        @JvmField val id: Long,
        @JvmField val personalRecords: PrCalculator.PersonalRecords
    )

    private val routineDao: RoutineDao
    private val workoutSessionDao: WorkoutSessionDao
    private val setLogDao: SetLogDao
    private val mealLogDao: MealLogDao
    private val mealGroupDao: MealGroupDao
    private val bodyMeasurementDao: BodyMeasurementDao
    private val exerciseCatalogDao: ExerciseCatalogDao
    private val database: AppDatabase
    private val syncManager: FirebaseSyncManager
    private val writeExecutor: ExecutorService = AppDatabase.databaseWriteExecutor
    private val mainHandler = Handler(Looper.getMainLooper())
    private val nutritionPreferences: SharedPreferences

    init {
        val currentUser = FirebaseAuth.getInstance().currentUser
            ?: throw IllegalStateException("A signed-in Firebase user is required.")
        database = AppDatabase.getInstance(application, currentUser.uid)
        nutritionPreferences = application.getSharedPreferences(
            NUTRITION_PREFERENCES_PREFIX + currentUser.uid,
            Application.MODE_PRIVATE
        )
        routineDao = database.routineDao()
        workoutSessionDao = database.workoutSessionDao()
        setLogDao = database.setLogDao()
        mealLogDao = database.mealLogDao()
        mealGroupDao = database.mealGroupDao()
        bodyMeasurementDao = database.bodyMeasurementDao()
        exerciseCatalogDao = database.exerciseCatalogDao()
        syncManager = FirebaseSyncManager.getInstance(application, currentUser.uid)
        ensureDefaultMealGroups()
    }

    private fun ensureDefaultMealGroups() {
        writeExecutor.execute {
            if (mealGroupDao.countAll() > 0) {
                return@execute
            }
            val now = System.currentTimeMillis()
            insertDefaultMealGroup(MealType.DESAYUNO.name, "Desayuno", 0, now)
            insertDefaultMealGroup(MealType.COMIDA.name, "Comida", 1, now)
            insertDefaultMealGroup(MealType.SNACK.name, "Snack", 2, now)
            insertDefaultMealGroup(MealType.CENA.name, "Cena", 3, now)
        }
    }

    private fun insertDefaultMealGroup(uuid: String, name: String, sortOrder: Int, now: Long) {
        val group = MealGroupEntity()
        group.uuid = uuid
        group.name = name
        group.sortOrder = sortOrder
        group.updatedAt = now
        group.isDeleted = false
        mealGroupDao.insertIgnore(group)
    }

    val backupSnapshot: BackupSnapshot
        get() = BackupSnapshot(
            routineDao.getAllForSync(),
            workoutSessionDao.getAllForSync(),
            setLogDao.getAllForSync(),
            mealLogDao.getAllForSync(),
            mealGroupDao.getAllForSync(),
            bodyMeasurementDao.getAllForSync()
        )

    fun importBackup(backup: BackupSnapshot) {
        database.runInTransaction {
            val routines = routineDao.getAllForSync()
            val sessions = workoutSessionDao.getAllForSync()
            val sets = setLogDao.getAllForSync()
            val meals = mealLogDao.getAllForSync()

            val routinesByUuid = HashMap<String, RoutineEntity>()
            val routinesBySignature = HashMap<String, RoutineEntity>()
            val sessionsByUuid = HashMap<String, WorkoutSessionEntity>()
            val sessionsBySignature = HashMap<String, WorkoutSessionEntity>()
            val setsByUuid = HashMap<String, SetLogEntity>()
            val setsBySignature = HashMap<String, SetLogEntity>()
            val mealsByUuid = HashMap<String, MealLogEntity>()
            val mealsBySignature = HashMap<String, MealLogEntity>()

            for (routine in routines) {
                routinesByUuid[routine.uuid] = routine
                routinesBySignature[routineSignature(routine)] = routine
            }
            for (session in sessions) {
                sessionsByUuid[session.uuid] = session
                sessionsBySignature[sessionSignature(session)] = session
            }
            for (set in sets) {
                setsByUuid[set.uuid] = set
                setsBySignature[setSignature(set)] = set
            }
            for (meal in meals) {
                mealsByUuid[meal.uuid] = meal
                mealsBySignature[mealSignature(meal)] = meal
            }

            for (incoming in backup.routines) {
                val importedUuid = incoming.uuid
                var existing = if (nonEmpty(incoming.uuid)) routinesByUuid[incoming.uuid] else null
                if (existing == null) {
                    existing = routinesBySignature[routineSignature(incoming)]
                }
                incoming.isSynced = false
                if (existing == null) {
                    incoming.id = routineDao.insert(incoming)
                    routinesByUuid[incoming.uuid] = incoming
                    routinesBySignature[routineSignature(incoming)] = incoming
                } else if (existing.updatedAt > incoming.updatedAt) {
                    routinesByUuid[importedUuid] = existing
                    routinesByUuid[existing.uuid] = existing
                    routinesBySignature[routineSignature(existing)] = existing
                } else {
                    incoming.id = existing.id
                    incoming.uuid = existing.uuid
                    routineDao.updateFromSync(incoming)
                    routinesByUuid[importedUuid] = incoming
                    routinesByUuid[incoming.uuid] = incoming
                    routinesBySignature[routineSignature(incoming)] = incoming
                }
            }

            for (incoming in backup.sessions) {
                val importedUuid = incoming.uuid
                val routine = incoming.routineUuid?.let { routinesByUuid[it] }
                if (routine != null) {
                    incoming.routineId = routine.id
                    incoming.routineUuid = routine.uuid
                } else {
                    incoming.routineId = null
                }
                var existing = if (nonEmpty(incoming.uuid)) sessionsByUuid[incoming.uuid] else null
                if (existing == null) {
                    existing = sessionsBySignature[sessionSignature(incoming)]
                }
                incoming.isSynced = false
                if (existing == null) {
                    incoming.id = workoutSessionDao.insert(incoming)
                    sessionsByUuid[incoming.uuid] = incoming
                    sessionsBySignature[sessionSignature(incoming)] = incoming
                } else if (existing.updatedAt > incoming.updatedAt) {
                    sessionsByUuid[importedUuid] = existing
                    sessionsByUuid[existing.uuid] = existing
                    sessionsBySignature[sessionSignature(existing)] = existing
                } else {
                    incoming.id = existing.id
                    incoming.uuid = existing.uuid
                    workoutSessionDao.updateFromSync(incoming)
                    sessionsByUuid[importedUuid] = incoming
                    sessionsByUuid[incoming.uuid] = incoming
                    sessionsBySignature[sessionSignature(incoming)] = incoming
                }
            }

            for (incoming in backup.sets) {
                val session = sessionsByUuid[incoming.sessionUuid]
                    ?: throw IllegalArgumentException("La serie referencia una sesión inexistente.")
                incoming.sessionId = session.id
                incoming.sessionUuid = session.uuid
                var existing = if (nonEmpty(incoming.uuid)) setsByUuid[incoming.uuid] else null
                if (existing == null) {
                    existing = setsBySignature[setSignature(incoming)]
                }
                incoming.isSynced = false
                if (existing == null) {
                    incoming.id = setLogDao.insert(incoming)
                    setsByUuid[incoming.uuid] = incoming
                    setsBySignature[setSignature(incoming)] = incoming
                } else if (existing.updatedAt <= incoming.updatedAt) {
                    incoming.id = existing.id
                    incoming.uuid = existing.uuid
                    setLogDao.updateFromSync(incoming)
                    setsByUuid[incoming.uuid] = incoming
                    setsBySignature[setSignature(incoming)] = incoming
                }
            }

            if (backup.mealGroups.isNotEmpty()) {
                val groupsByUuid = HashMap<String, MealGroupEntity>()
                for (existingGroup in mealGroupDao.getAllForSync()) {
                    groupsByUuid[existingGroup.uuid] = existingGroup
                }
                for (incoming in backup.mealGroups) {
                    if (!nonEmpty(incoming.uuid) || !nonEmpty(incoming.name)) {
                        continue
                    }
                    val existing = groupsByUuid[incoming.uuid]
                    incoming.isSynced = false
                    if (existing == null) {
                        incoming.id = mealGroupDao.insertIgnore(incoming)
                        groupsByUuid[incoming.uuid] = incoming
                    } else if (incoming.updatedAt >= existing.updatedAt) {
                        incoming.id = existing.id
                        mealGroupDao.updateFromSync(incoming)
                        groupsByUuid[incoming.uuid] = incoming
                    }
                }
            }

            for (incoming in backup.meals) {
                var existing = if (nonEmpty(incoming.uuid)) mealsByUuid[incoming.uuid] else null
                if (existing == null) {
                    existing = mealsBySignature[mealSignature(incoming)]
                }
                incoming.isSynced = false
                if (existing == null) {
                    incoming.id = mealLogDao.insert(incoming)
                    mealsByUuid[incoming.uuid] = incoming
                    mealsBySignature[mealSignature(incoming)] = incoming
                } else if (existing.updatedAt > incoming.updatedAt) {
                    mealsByUuid[incoming.uuid] = existing
                    mealsByUuid[existing.uuid] = existing
                    mealsBySignature[mealSignature(existing)] = existing
                } else {
                    incoming.id = existing.id
                    incoming.uuid = existing.uuid
                    mealLogDao.updateFromSync(incoming)
                    mealsByUuid[incoming.uuid] = incoming
                    mealsBySignature[mealSignature(incoming)] = incoming
                }
            }

            if (backup.bodyMeasurements.isNotEmpty()) {
                val bmByUuid = HashMap<String, BodyMeasurementEntity>()
                val bmBySignature = HashMap<String, BodyMeasurementEntity>()
                for (existingBm in bodyMeasurementDao.getAllForSync()) {
                    bmByUuid[existingBm.uuid] = existingBm
                    bmBySignature[bodyMeasurementSignature(existingBm)] = existingBm
                }
                for (incoming in backup.bodyMeasurements) {
                    if (incoming.dateEpochMillis <= 0L) {
                        continue
                    }
                    var existing = if (nonEmpty(incoming.uuid)) bmByUuid[incoming.uuid] else null
                    if (existing == null) {
                        existing = bmBySignature[bodyMeasurementSignature(incoming)]
                    }
                    incoming.isSynced = false
                    if (existing == null) {
                        incoming.id = bodyMeasurementDao.insert(incoming)
                        bmByUuid[incoming.uuid] = incoming
                        bmBySignature[bodyMeasurementSignature(incoming)] = incoming
                    } else if (existing.updatedAt > incoming.updatedAt) {
                        bmByUuid[incoming.uuid] = existing
                        bmByUuid[existing.uuid] = existing
                        bmBySignature[bodyMeasurementSignature(existing)] = existing
                    } else {
                        incoming.id = existing.id
                        incoming.uuid = existing.uuid
                        bodyMeasurementDao.updateFromSync(incoming)
                        bmByUuid[incoming.uuid] = incoming
                        bmBySignature[bodyMeasurementSignature(incoming)] = incoming
                    }
                }
            }
        }
        syncManager.syncAll(null)
    }

    fun observeBodyMeasurements(): LiveData<List<BodyMeasurementEntity>> =
        bodyMeasurementDao.observeActiveAll()

    fun observeAllSetLogs(): LiveData<List<SetLogEntity>> =
        setLogDao.observeAll()

    fun observeMealsSince(sinceEpochMillis: Long): LiveData<List<MealLogEntity>> =
        mealLogDao.observeActiveSince(sinceEpochMillis)

    fun addBodyMeasurement(input: BodyMeasurementInput) {
        val entity = BodyMeasurementEntity()
        entity.dateEpochMillis = if (input.dateEpochMillis > 0L) {
            input.dateEpochMillis
        } else {
            System.currentTimeMillis()
        }
        entity.weightKg = sanitizePositive(input.weightKg)
        entity.neckCm = sanitizePositive(input.neckCm)
        entity.waistCm = sanitizePositive(input.waistCm)
        entity.chestCm = sanitizePositive(input.chestCm)
        entity.hipCm = sanitizePositive(input.hipCm)
        entity.leftArmCm = sanitizePositive(input.leftArmCm)
        entity.rightArmCm = sanitizePositive(input.rightArmCm)
        entity.armCm = averageOrSingle(entity.leftArmCm, entity.rightArmCm)
        entity.leftForearmCm = sanitizePositive(input.leftForearmCm)
        entity.rightForearmCm = sanitizePositive(input.rightForearmCm)
        entity.leftThighCm = sanitizePositive(input.leftThighCm)
        entity.rightThighCm = sanitizePositive(input.rightThighCm)
        entity.thighCm = averageOrSingle(entity.leftThighCm, entity.rightThighCm)
        entity.leftCalfCm = sanitizePositive(input.leftCalfCm)
        entity.rightCalfCm = sanitizePositive(input.rightCalfCm)
        entity.bodyFatPercent = sanitizeBodyFat(input.bodyFatPercent)
        entity.navyBodyFatPercent = sanitizeBodyFat(input.navyBodyFatPercent)
        entity.classicBodyFatPercent = sanitizeBodyFat(input.classicBodyFatPercent)
        if (!entity.hasAnyMeasurement()) {
            throw IllegalArgumentException("At least one valid measurement is required.")
        }
        entity.notes = input.notes?.trim() ?: ""
        entity.updatedAt = System.currentTimeMillis()
        entity.isSynced = false
        entity.isDeleted = false
        writeExecutor.execute {
            bodyMeasurementDao.insert(entity)
            syncManager.syncAll(null)
        }
    }

    fun updateBodyMeasurement(id: Long, input: BodyMeasurementInput) {
        val weight = sanitizePositive(input.weightKg)
        val neck = sanitizePositive(input.neckCm)
        val waist = sanitizePositive(input.waistCm)
        val chest = sanitizePositive(input.chestCm)
        val hip = sanitizePositive(input.hipCm)
        val leftArm = sanitizePositive(input.leftArmCm)
        val rightArm = sanitizePositive(input.rightArmCm)
        val avgArm = averageOrSingle(leftArm, rightArm)
        val leftForearm = sanitizePositive(input.leftForearmCm)
        val rightForearm = sanitizePositive(input.rightForearmCm)
        val leftThigh = sanitizePositive(input.leftThighCm)
        val rightThigh = sanitizePositive(input.rightThighCm)
        val avgThigh = averageOrSingle(leftThigh, rightThigh)
        val leftCalf = sanitizePositive(input.leftCalfCm)
        val rightCalf = sanitizePositive(input.rightCalfCm)
        val bf = sanitizeBodyFat(input.bodyFatPercent)
        val navyBf = sanitizeBodyFat(input.navyBodyFatPercent)
        val classicBf = sanitizeBodyFat(input.classicBodyFatPercent)

        if (weight == null && neck == null && waist == null && chest == null && hip == null &&
            leftArm == null && rightArm == null && leftForearm == null && rightForearm == null &&
            leftThigh == null && rightThigh == null && leftCalf == null && rightCalf == null &&
            bf == null && navyBf == null && classicBf == null
        ) {
            throw IllegalArgumentException("At least one valid measurement is required.")
        }
        val safeDate = if (input.dateEpochMillis > 0L) {
            input.dateEpochMillis
        } else {
            System.currentTimeMillis()
        }
        val cleanNotes = input.notes?.trim() ?: ""
        writeExecutor.execute {
            bodyMeasurementDao.updateFields(
                id, safeDate, weight, neck, waist, chest, hip,
                avgArm, leftArm, rightArm, leftForearm, rightForearm,
                avgThigh, leftThigh, rightThigh, leftCalf, rightCalf,
                bf, navyBf, classicBf, cleanNotes, System.currentTimeMillis()
            )
            syncManager.syncAll(null)
        }
    }

    fun deleteBodyMeasurement(id: Long) {
        writeExecutor.execute {
            bodyMeasurementDao.markDeleted(id, System.currentTimeMillis())
            syncManager.syncAll(null)
        }
    }

    fun observeRoutines(): LiveData<List<RoutineEntity>> = routineDao.observeAll()

    fun observeFinishedSessions(): LiveData<List<WorkoutSessionEntity>> =
        workoutSessionDao.observeFinishedSessions()

    fun observeMealGroups(): LiveData<List<MealGroupEntity>> = mealGroupDao.observeActive()

    fun createMealGroup(name: String?, onCreated: Consumer<Long>?) {
        val clean = name?.trim() ?: ""
        if (clean.isEmpty()) {
            throw IllegalArgumentException("Escribe un nombre para el grupo.")
        }
        writeExecutor.execute {
            val group = MealGroupEntity()
            group.name = clean
            group.sortOrder = mealGroupDao.getMaxSortOrder() + 1
            group.updatedAt = System.currentTimeMillis()
            group.isDeleted = false
            val id = mealGroupDao.insert(group)
            syncManager.syncAll(null)
            if (onCreated != null) {
                mainHandler.post { onCreated.accept(id) }
            }
        }
    }

    fun renameMealGroup(groupId: Long, newName: String?) {
        val clean = newName?.trim() ?: ""
        if (clean.isEmpty()) {
            return
        }
        writeExecutor.execute {
            mealGroupDao.updateName(groupId, clean, System.currentTimeMillis())
            syncManager.syncAll(null)
        }
    }

    fun countMealsInGroup(groupUuid: String, callback: Consumer<Int>) {
        writeExecutor.execute {
            val count = mealLogDao.countActiveByMealType(groupUuid)
            mainHandler.post { callback.accept(count) }
        }
    }

    fun deleteMealGroup(groupId: Long) {
        writeExecutor.execute {
            mealGroupDao.markDeleted(groupId, System.currentTimeMillis())
            syncManager.syncAll(null)
        }
    }

    fun deleteMealGroupAndMoveMeals(groupId: Long, oldGroupUuid: String, targetGroupUuid: String) {
        writeExecutor.execute {
            val now = System.currentTimeMillis()
            database.runInTransaction {
                mealLogDao.reassignMealType(oldGroupUuid, targetGroupUuid, now)
                mealGroupDao.markDeleted(groupId, now)
            }
            syncManager.syncAll(null)
        }
    }

    fun deleteMealGroupAndMeals(groupId: Long, groupUuid: String) {
        writeExecutor.execute {
            val now = System.currentTimeMillis()
            database.runInTransaction {
                mealLogDao.markDeletedByMealType(groupUuid, now)
                mealGroupDao.markDeleted(groupId, now)
            }
            syncManager.syncAll(null)
        }
    }

    fun observeMealsForDay(dayEpochMillis: Long): LiveData<List<MealLogEntity>> {
        val start = startOfDay(dayEpochMillis)
        return mealLogDao.observeForDay(start, startOfNextDay(start))
    }

    fun observeMealTotalsForDay(dayEpochMillis: Long): LiveData<MealLogDao.DailyTotals> {
        val start = startOfDay(dayEpochMillis)
        return mealLogDao.observeTotalsForDay(start, startOfNextDay(start))
    }

    fun getNutritionGoals(): NutritionGoals = NutritionGoals(
        getPreferenceDouble("calories", DEFAULT_CALORIES_GOAL),
        getPreferenceDouble("proteinGrams", DEFAULT_PROTEIN_GOAL),
        getPreferenceDouble("carbsGrams", DEFAULT_CARBS_GOAL),
        getPreferenceDouble("fatGrams", DEFAULT_FAT_GOAL)
    )

    fun saveNutritionGoals(goals: NutritionGoals?) {
        if (goals == null ||
            !isPositiveFinite(goals.calories) ||
            !isPositiveFinite(goals.proteinGrams) ||
            !isPositiveFinite(goals.carbsGrams) ||
            !isPositiveFinite(goals.fatGrams)
        ) {
            throw IllegalArgumentException("Todas las metas deben ser mayores que cero.")
        }
        val saved = nutritionPreferences.edit()
            .putString("calories", goals.calories.toString())
            .putString("proteinGrams", goals.proteinGrams.toString())
            .putString("carbsGrams", goals.carbsGrams.toString())
            .putString("fatGrams", goals.fatGrams.toString())
            .commit()
        if (!saved) {
            throw IllegalStateException("No se pudieron guardar las metas nutricionales.")
        }
    }

    @JvmOverloads
    fun addMeal(
        mealType: String?,
        foodName: String?,
        calories: Double,
        proteinGrams: Double,
        carbsGrams: Double,
        fatGrams: Double,
        dateEpochMillis: Long,
        mealTag: String? = ""
    ) {
        val meal = MealLogEntity()
        meal.mealType = requireMealType(mealType)
        meal.foodName = requireFoodName(foodName)
        meal.calories = calories
        meal.proteinGrams = proteinGrams
        meal.carbsGrams = carbsGrams
        meal.fatGrams = fatGrams
        validateNutrients(calories, proteinGrams, carbsGrams, fatGrams)
        meal.dateEpochMillis = dateEpochMillis
        meal.mealTag = MealTag.fromRaw(mealTag).storageKey
        meal.updatedAt = System.currentTimeMillis()
        writeExecutor.execute {
            mealLogDao.insert(meal)
            syncManager.syncAll(null)
        }
    }

    fun addMealsBatch(mealsToInsert: List<MealLogEntity>?, onCompleted: Runnable?) {
        if (mealsToInsert.isNullOrEmpty()) {
            if (onCompleted != null) {
                mainHandler.post(onCompleted)
            }
            return
        }
        val prepared = ArrayList<MealLogEntity>(mealsToInsert.size)
        val now = System.currentTimeMillis()
        for (item in mealsToInsert) {
            val copy = MealLogEntity()
            copy.mealType = requireMealType(item.mealType)
            copy.foodName = requireFoodName(item.foodName)
            validateNutrients(item.calories, item.proteinGrams, item.carbsGrams, item.fatGrams)
            copy.calories = item.calories
            copy.proteinGrams = item.proteinGrams
            copy.carbsGrams = item.carbsGrams
            copy.fatGrams = item.fatGrams
            copy.dateEpochMillis = item.dateEpochMillis
            copy.mealTag = MealTag.fromRaw(item.mealTag).storageKey
            copy.updatedAt = now
            prepared.add(copy)
        }
        writeExecutor.execute {
            database.runInTransaction {
                for (meal in prepared) {
                    mealLogDao.insert(meal)
                }
            }
            syncManager.syncAll(null)
            if (onCompleted != null) {
                mainHandler.post(onCompleted)
            }
        }
    }

    fun updateMeal(
        id: Long,
        foodName: String?,
        calories: Double,
        proteinGrams: Double,
        carbsGrams: Double,
        fatGrams: Double
    ) {
        val cleanFoodName = requireFoodName(foodName)
        validateNutrients(calories, proteinGrams, carbsGrams, fatGrams)
        writeExecutor.execute {
            mealLogDao.update(
                id, cleanFoodName, calories, proteinGrams, carbsGrams, fatGrams,
                System.currentTimeMillis()
            )
            syncManager.syncAll(null)
        }
    }

    fun updateMeal(
        id: Long,
        mealType: String?,
        foodName: String?,
        calories: Double,
        proteinGrams: Double,
        carbsGrams: Double,
        fatGrams: Double,
        dateEpochMillis: Long,
        mealTag: String?
    ) {
        val cleanType = requireMealType(mealType)
        val cleanFoodName = requireFoodName(foodName)
        validateNutrients(calories, proteinGrams, carbsGrams, fatGrams)
        val cleanTag = MealTag.fromRaw(mealTag).storageKey
        writeExecutor.execute {
            mealLogDao.updateFull(
                id, cleanType, cleanFoodName, calories, proteinGrams,
                carbsGrams, fatGrams, dateEpochMillis, cleanTag, System.currentTimeMillis()
            )
            syncManager.syncAll(null)
        }
    }

    fun deleteMeal(id: Long) {
        writeExecutor.execute {
            mealLogDao.markDeleted(id, System.currentTimeMillis())
            syncManager.syncAll(null)
        }
    }

    private fun getPreferenceDouble(key: String, defaultValue: Double): Double {
        val value = nutritionPreferences.getString(key, null)
        return value?.toDouble() ?: defaultValue
    }

    fun observeExerciseCatalog(): LiveData<List<ExerciseCatalogEntity>> =
        exerciseCatalogDao.observeAll()

    fun upsertCatalogExercise(
        name: String,
        primary: MuscleGroup,
        secondary: List<MuscleGroup>,
        equipmentKey: String,
        onSaved: Consumer<ExerciseCatalogEntity>? = null
    ) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return
        val normalized = ExerciseMuscleResolver.normalizeName(cleanName)
        writeExecutor.execute {
            val now = System.currentTimeMillis()
            val existing = exerciseCatalogDao.getByNormalizedNameSync(normalized)
            val secondaryCsv = secondary
                .filter { it != primary }
                .distinct()
                .joinToString(",") { it.key }
            val entity = if (existing != null) {
                existing.apply {
                    this.name = cleanName
                    this.primaryMuscle = primary.key
                    this.secondaryMuscles = secondaryCsv
                    if (equipmentKey.isNotBlank()) this.equipment = equipmentKey.trim()
                    this.updatedAt = now
                }
            } else {
                ExerciseCatalogEntity().apply {
                    this.name = cleanName
                    this.normalizedName = normalized
                    this.primaryMuscle = primary.key
                    this.secondaryMuscles = secondaryCsv
                    this.equipment = equipmentKey.trim()
                    this.isCustom = true
                    this.updatedAt = now
                }
            }
            val savedId = if (existing != null) {
                exerciseCatalogDao.update(entity)
                existing.id
            } else {
                val inserted = exerciseCatalogDao.insert(entity)
                if (inserted > 0L) inserted else exerciseCatalogDao.getByNormalizedNameSync(normalized)?.id ?: 0L
            }
            entity.id = savedId
            if (savedId > 0L) {
                setLogDao.backfillExerciseIdByName(cleanName, savedId)
            }
            if (onSaved != null) {
                mainHandler.post { onSaved.accept(entity) }
            }
        }
    }

    fun observeSessionSets(sessionId: Long): LiveData<List<SetLogEntity>> =
        setLogDao.observeForSession(sessionId)

    @JvmOverloads
    fun observePreviousSessionSets(
        exerciseName: String,
        currentSessionId: Long,
        exerciseId: Long = 0L
    ): LiveData<List<SetLog>> {
        val result = MediatorLiveData<List<SetLog>>()
        writeExecutor.execute {
            val cleanName = exerciseName.trim()
            val normName = ExerciseMuscleResolver.normalizeName(cleanName)
            val resolvedExerciseId = if (exerciseId > 0L) {
                exerciseId
            } else {
                exerciseCatalogDao.getByNormalizedNameSync(normName)?.id ?: 0L
            }

            if (resolvedExerciseId > 0L) {
                var prevByIdSession = setLogDao.getPreviousFinishedSessionIdByExerciseId(
                    resolvedExerciseId, currentSessionId
                )
                if (prevByIdSession == null) {
                    prevByIdSession = setLogDao.getPreviousSessionIdByExerciseId(
                        resolvedExerciseId, currentSessionId
                    )
                }
                if (prevByIdSession != null) {
                    val setsById = setLogDao.getForExerciseById(prevByIdSession, resolvedExerciseId)
                    if (setsById.isNotEmpty()) {
                        result.postValue(mapSetLogs(setsById))
                        return@execute
                    }
                }
            }

            var previousSessionId = setLogDao.getPreviousFinishedSessionId(cleanName, currentSessionId)
            if (previousSessionId == null) {
                previousSessionId = setLogDao.getPreviousSessionId(cleanName, currentSessionId)
            }

            if (previousSessionId == null) {
                result.postValue(ArrayList())
                return@execute
            }

            val previousSetLogs = setLogDao.observeForExercise(previousSessionId, cleanName)
            mainHandler.post {
                result.addSource(previousSetLogs) { entities ->
                    result.value = mapSetLogs(entities)
                }
            }
        }
        return result
    }

    fun observeAnalyticsData(period: String?): LiveData<AnalyticsData> {
        val result = MediatorLiveData<AnalyticsData>()
        val sessions = workoutSessionDao.observeAll()
        val setLogs = setLogDao.observeAll()
        val latestSessions = AtomicReference<List<WorkoutSessionEntity>>()
        val latestSetLogs = AtomicReference<List<SetLogEntity>>()

        val recompute = Runnable {
            val sVal = latestSessions.get() ?: return@Runnable
            val slVal = latestSetLogs.get() ?: return@Runnable
            val sessionSnapshot = ArrayList(sVal)
            val setLogSnapshot = ArrayList(slVal)
            writeExecutor.execute {
                result.postValue(calculateAnalyticsData(period, sessionSnapshot, setLogSnapshot))
            }
        }

        result.addSource(sessions) { value ->
            latestSessions.set(value)
            recompute.run()
        }
        result.addSource(setLogs) { value ->
            latestSetLogs.set(value)
            recompute.run()
        }
        return result
    }

    fun createRoutine(name: String, notes: String?, exercises: List<String>, onCreated: Consumer<Long>) {
        createRoutine(name, notes, exercises, "", System.currentTimeMillis(), onCreated)
    }

    fun createRoutine(
        name: String,
        notes: String?,
        exercises: List<String>,
        category: String?,
        scheduledOrCreatedAt: Long,
        onCreated: Consumer<Long>
    ) {
        val now = System.currentTimeMillis()
        val routine = RoutineEntity()
        routine.name = name
        routine.notes = notes ?: ""
        routine.exerciseNames = exercises.joinToString(", ")
        routine.exerciseConfigsJson = RoutineExerciseConfig.toJson(RoutineExerciseConfig.fromNames(exercises))
        routine.category = RoutineCategory.fromRaw(category).storageValue
        routine.scheduledOrCreatedAt = if (scheduledOrCreatedAt > 0) scheduledOrCreatedAt else now
        routine.updatedAt = now
        writeExecutor.execute {
            val id = routineDao.insert(routine)
            syncManager.syncAll(null)
            mainHandler.post { onCreated.accept(id) }
        }
    }

    fun createRoutineWithConfigs(
        name: String?,
        notes: String?,
        configs: List<RoutineExerciseConfig>,
        category: String?,
        scheduledOrCreatedAt: Long,
        onCreated: Consumer<Long>?
    ) {
        val now = System.currentTimeMillis()
        val routine = RoutineEntity()
        routine.name = name?.trim() ?: ""
        routine.notes = notes ?: ""
        routine.exerciseNames = RoutineExerciseConfig.toCsvNames(configs)
        routine.exerciseConfigsJson = RoutineExerciseConfig.toJson(configs)
        routine.category = RoutineCategory.fromRaw(category).storageValue
        routine.scheduledOrCreatedAt = if (scheduledOrCreatedAt > 0) scheduledOrCreatedAt else now
        routine.updatedAt = now
        writeExecutor.execute {
            val id = routineDao.insert(routine)
            syncManager.syncAll(null)
            if (onCreated != null) {
                mainHandler.post { onCreated.accept(id) }
            }
        }
    }

    fun loadFreshRoutineById(routineId: Long, onLoaded: Consumer<RoutineEntity?>?) {
        if (onLoaded == null) {
            return
        }
        writeExecutor.execute {
            val entity = if (routineId > 0L) routineDao.getById(routineId) else null
            mainHandler.post { onLoaded.accept(entity) }
        }
    }

    fun observeBodyMeasurementById(id: Long): LiveData<BodyMeasurementEntity?> =
        bodyMeasurementDao.observeById(id)

    fun updateRoutineName(routineId: Long, name: String) {
        writeExecutor.execute {
            val updatedAt = System.currentTimeMillis()
            database.runInTransaction {
                routineDao.updateName(routineId, name, updatedAt)
                workoutSessionDao.updateNamesForRoutine(routineId, name, updatedAt)
            }
            syncManager.syncAll(null)
        }
    }

    fun updateRoutine(routineId: Long, name: String?, exercises: List<String>?) {
        val cleanName = name?.trim() ?: ""
        if (cleanName.isEmpty()) {
            return
        }
        val joinedExercises = joinCleanExercises(exercises)
        writeExecutor.execute {
            val updatedAt = System.currentTimeMillis()
            database.runInTransaction {
                routineDao.update(routineId, cleanName, joinedExercises, updatedAt)
                workoutSessionDao.updateNamesForRoutine(routineId, cleanName, updatedAt)
            }
            syncManager.syncAll(null)
        }
    }

    fun updateRoutine(
        routineId: Long,
        name: String?,
        exercises: List<String>?,
        category: String?,
        scheduledOrCreatedAt: Long
    ) {
        val cleanName = name?.trim() ?: ""
        if (cleanName.isEmpty()) {
            return
        }
        val joinedExercises = joinCleanExercises(exercises)
        val cleanCategory = RoutineCategory.fromRaw(category).storageValue
        writeExecutor.execute {
            val updatedAt = System.currentTimeMillis()
            val targetTimestamp = if (scheduledOrCreatedAt > 0) scheduledOrCreatedAt else updatedAt
            database.runInTransaction {
                routineDao.updateFull(
                    routineId, cleanName, joinedExercises, cleanCategory, targetTimestamp, updatedAt
                )
                workoutSessionDao.updateNamesForRoutine(routineId, cleanName, updatedAt)
            }
            syncManager.syncAll(null)
        }
    }

    fun updateRoutineWithConfigs(
        routineId: Long,
        name: String?,
        configs: List<RoutineExerciseConfig>,
        category: String?,
        scheduledOrCreatedAt: Long
    ) {
        val cleanName = name?.trim() ?: ""
        if (cleanName.isEmpty()) {
            return
        }
        val joinedExercises = RoutineExerciseConfig.toCsvNames(configs)
        val configsJson = RoutineExerciseConfig.toJson(configs)
        val cleanCategory = RoutineCategory.fromRaw(category).storageValue
        writeExecutor.execute {
            val updatedAt = System.currentTimeMillis()
            val targetTimestamp = if (scheduledOrCreatedAt > 0) scheduledOrCreatedAt else updatedAt
            database.runInTransaction {
                routineDao.updateFullWithConfigs(
                    routineId, cleanName, joinedExercises, configsJson,
                    cleanCategory, targetTimestamp, updatedAt
                )
                workoutSessionDao.updateNamesForRoutine(routineId, cleanName, updatedAt)
            }
            syncManager.syncAll(null)
        }
    }

    fun updateRoutineExerciseConfigs(routineId: Long, configs: List<RoutineExerciseConfig>) {
        val joinedExercises = RoutineExerciseConfig.toCsvNames(configs)
        val configsJson = RoutineExerciseConfig.toJson(configs)
        writeExecutor.execute {
            val updatedAt = System.currentTimeMillis()
            routineDao.updateExerciseConfigs(routineId, joinedExercises, configsJson, updatedAt)
            syncManager.syncAll(null)
        }
    }

    fun updateRoutineExercises(routineId: Long, exercises: List<String>?) {
        val joinedExercises = joinCleanExercises(exercises)
        writeExecutor.execute {
            val updatedAt = System.currentTimeMillis()
            routineDao.updateExerciseNames(routineId, joinedExercises, updatedAt)
            syncManager.syncAll(null)
        }
    }

    fun renameRoutineExercise(routineId: Long, oldName: String, newName: String) {
        writeExecutor.execute {
            val routine = routineDao.getById(routineId) ?: return@execute
            val names = ArrayList<String>()
            var replaced = false
            val rawNames = routine.exerciseNames
            if (!rawNames.isNullOrBlank()) {
                for (value in rawNames.split(",")) {
                    val exercise = value.trim()
                    if (exercise.equals(oldName.trim(), ignoreCase = true)) {
                        if (!replaced) {
                            names.add(newName.trim())
                            replaced = true
                        }
                    } else if (exercise.isNotEmpty()) {
                        names.add(exercise)
                    }
                }
            }
            if (!replaced) {
                names.add(newName.trim())
            }
            val updatedAt = System.currentTimeMillis()
            database.runInTransaction {
                routineDao.updateExerciseNames(routineId, names.joinToString(", "), updatedAt)
                setLogDao.renameExerciseForRoutine(routineId, oldName, newName, updatedAt)
            }
            syncManager.syncAll(null)
        }
    }

    @JvmOverloads
    fun renameSessionExercise(
        sessionId: Long,
        oldName: String,
        newName: String,
        newExerciseId: Long = 0L
    ) {
        writeExecutor.execute {
            val now = System.currentTimeMillis()
            val resolvedId = if (newExerciseId > 0L) {
                newExerciseId
            } else {
                exerciseCatalogDao.getByNormalizedNameSync(
                    ExerciseMuscleResolver.normalizeName(newName)
                )?.id ?: 0L
            }
            if (resolvedId > 0L) {
                setLogDao.renameExerciseForSessionWithId(sessionId, oldName, newName, resolvedId, now)
            } else {
                setLogDao.renameExerciseForSession(sessionId, oldName, newName, now)
            }
            syncManager.syncAll(null)
        }
    }

    fun updateWorkoutSessionName(sessionId: Long, name: String?) {
        writeExecutor.execute {
            workoutSessionDao.updateSessionName(sessionId, name, System.currentTimeMillis())
            syncManager.syncAll(null)
        }
    }

    fun updateWorkoutSessionMetadata(
        sessionId: Long,
        sessionName: String?,
        category: String?,
        startTimestamp: Long
    ) {
        val cleanName = sessionName?.trim() ?: ""
        val cleanCategory = RoutineCategory.fromRaw(category).storageValue
        val safeStart = if (startTimestamp > 0) startTimestamp else System.currentTimeMillis()
        writeExecutor.execute {
            workoutSessionDao.updateSessionMetadata(
                sessionId, cleanName, cleanCategory, safeStart, System.currentTimeMillis()
            )
            syncManager.syncAll(null)
        }
    }

    fun loadSessionForEdit(
        sessionId: Long,
        onLoaded: Consumer<PastSessionEditorEngine.LoadedSession?>?
    ) {
        writeExecutor.execute {
            val session = workoutSessionDao.getById(sessionId)
            if (session == null || session.isDeleted) {
                if (onLoaded != null) {
                    mainHandler.post { onLoaded.accept(null) }
                }
                return@execute
            }
            val sets = setLogDao.getForSessionSync(sessionId)
            val blocks = PastSessionEditorEngine.groupSetsIntoExerciseBlocks(sets)
            val loaded = PastSessionEditorEngine.LoadedSession(session, blocks)
            if (onLoaded != null) {
                mainHandler.post { onLoaded.accept(loaded) }
            }
        }
    }

    fun saveEditedPastSession(
        payload: PastSessionEditorEngine.EditedSessionPayload?,
        onSaved: Consumer<PastSessionEditorEngine.SaveSummary?>?
    ) {
        if (payload == null || payload.sessionId <= 0L) {
            return
        }
        writeExecutor.execute {
            val now = System.currentTimeMillis()
            val existingSession = workoutSessionDao.getById(payload.sessionId)
            if (existingSession == null || existingSession.isDeleted) {
                if (onSaved != null) {
                    mainHandler.post { onSaved.accept(null) }
                }
                return@execute
            }
            val cleanName = payload.sessionName.ifEmpty { existingSession.sessionName }
            val cleanCategory = RoutineCategory.fromRaw(payload.category).storageValue
            val existingStart = existingSession.startTimestamp
            val safeStart = when {
                payload.startTimestamp > 0L -> payload.startTimestamp
                existingStart != null && existingStart > 0L -> existingStart
                else -> now
            }
            val safeDuration = PastSessionEditorEngine.clampDuration(payload.durationSeconds)

            val existingSets = setLogDao.getForSessionSync(payload.sessionId)
            val plan = PastSessionEditorEngine.planDiff(existingSets, payload)

            database.runInTransaction {
                workoutSessionDao.updateFullSessionMetadata(
                    payload.sessionId, cleanName, cleanCategory, safeStart, safeDuration, now
                )

                for (delId in plan.softDeleteSetIds) {
                    setLogDao.markDeleted(delId, now)
                }
                for (upd in plan.updates) {
                    setLogDao.updateFullSet(
                        upd.setId, upd.exerciseName, upd.setNumber,
                        upd.weightKg, upd.reps, upd.setType, upd.isCompleted, upd.notes, now
                    )
                }
                for (ins in plan.inserts) {
                    val entity = SetLogEntity()
                    entity.sessionId = payload.sessionId
                    entity.sessionUuid = existingSession.uuid
                    entity.exerciseName = ins.exerciseName
                    entity.setNumber = ins.setNumber
                    entity.weightKg = ins.weightKg
                    entity.reps = ins.reps
                    entity.setType = ins.setType
                    entity.isCompleted = ins.isCompleted
                    entity.notes = ins.notes
                    entity.updatedAt = now
                    entity.isSynced = false
                    entity.isDeleted = false
                    setLogDao.insert(entity)
                }
            }

            // Recalculate PRs for every affected exercise across all finished sessions
            val prSummaries = ArrayList<PastSessionEditorEngine.ExercisePrSummary>()
            var prsInSession = 0
            for (exName in plan.affectedExercises) {
                val historySets = setLogDao.getCompletedSetsForPrComparison(exName, payload.sessionId)
                val summary = PastSessionEditorEngine.recomputeExercisePrSummary(
                    exName, payload.sessionId, historySets
                )
                prSummaries.add(summary)
                if (summary.sessionHoldsPr) {
                    prsInSession++
                }
            }

            syncManager.syncAll(null)

            val result = PastSessionEditorEngine.SaveSummary(
                plan.updates.size,
                plan.inserts.size,
                plan.softDeleteSetIds.size,
                prsInSession,
                prSummaries
            )
            if (onSaved != null) {
                mainHandler.post { onSaved.accept(result) }
            }
        }
    }

    fun deleteRoutine(routineId: Long) {
        writeExecutor.execute {
            routineDao.markDeleted(routineId, System.currentTimeMillis())
            syncManager.syncAll(null)
        }
    }

    fun startWorkoutSession(routineId: Long?, sessionName: String?, onStarted: Consumer<Long>) {
        startWorkoutSession(routineId, sessionName, "", System.currentTimeMillis(), onStarted)
    }

    fun startWorkoutSession(
        routineId: Long?,
        sessionName: String?,
        category: String?,
        startTimestamp: Long,
        onStarted: Consumer<Long>
    ) {
        val session = WorkoutSessionEntity()
        session.routineId = if (routineId != null && routineId > 0) routineId else null
        session.sessionName = sessionName
        session.category = RoutineCategory.fromRaw(category).storageValue
        session.startTimestamp = if (startTimestamp > 0) startTimestamp else System.currentTimeMillis()
        session.updatedAt = System.currentTimeMillis()
        writeExecutor.execute {
            val rid = session.routineId
            if (rid != null) {
                val routine = routineDao.getById(rid)
                session.routineUuid = routine?.uuid
                if (session.category.isEmpty() && routine != null) {
                    session.category = RoutineCategory.fromRaw(routine.category).storageValue
                }
            }
            val id = workoutSessionDao.insert(session)
            mainHandler.post { onStarted.accept(id) }
        }
    }

    fun finishWorkoutSession(sessionId: Long, durationSeconds: Long) {
        writeExecutor.execute {
            workoutSessionDao.finish(sessionId, durationSeconds, System.currentTimeMillis())
            syncManager.syncAll(null)
        }
    }

    fun discardWorkoutSession(sessionId: Long) {
        if (sessionId <= 0) {
            return
        }
        writeExecutor.execute {
            workoutSessionDao.markDeleted(sessionId, System.currentTimeMillis())
            syncManager.syncAll(null)
        }
    }

    fun loadWorkoutSessionWithSets(sessionId: Long, callback: Consumer<ActiveSessionSnapshot?>) {
        writeExecutor.execute {
            val session = workoutSessionDao.getById(sessionId)
            if (session == null || session.isDeleted) {
                mainHandler.post { callback.accept(null) }
                return@execute
            }
            val sets = setLogDao.getForSessionSync(session.id)
            val snapshot = ActiveSessionSnapshot(session, sets)
            mainHandler.post { callback.accept(snapshot) }
        }
    }

    fun findActiveUnfinishedSession(
        expectedRoutineId: Long?,
        allowAnyRoutine: Boolean,
        callback: Consumer<ActiveSessionSnapshot?>
    ) {
        writeExecutor.execute {
            val session = workoutSessionDao.getLatestUnfinishedSession()
            if (session == null || session.isDeleted || session.isFinished) {
                mainHandler.post { callback.accept(null) }
                return@execute
            }
            var matches = allowAnyRoutine
            if (!matches) {
                matches = if (expectedRoutineId != null && expectedRoutineId > 0) {
                    expectedRoutineId == session.routineId
                } else {
                    session.routineId == null || session.routineId!! <= 0
                }
            }
            if (!matches) {
                mainHandler.post { callback.accept(null) }
                return@execute
            }
            val sets = setLogDao.getForSessionSync(session.id)
            val snapshot = ActiveSessionSnapshot(session, sets)
            mainHandler.post { callback.accept(snapshot) }
        }
    }

    fun logSet(
        sessionId: Long,
        exerciseName: String,
        setNumber: Int,
        weightKg: Double,
        reps: Int,
        onLogged: Consumer<Long>
    ) {
        logSet(
            sessionId,
            exerciseName,
            setNumber,
            weightKg,
            reps,
            SetType.NORMAL.name,
            Consumer { result -> onLogged.accept(result.id) },
            0L
        )
    }

    @JvmOverloads
    fun logSet(
        sessionId: Long,
        exerciseName: String,
        setNumber: Int,
        weightKg: Double,
        reps: Int,
        setType: String?,
        onLogged: Consumer<LoggedSetResult>,
        exerciseId: Long = 0L
    ) {
        val setLog = SetLogEntity()
        setLog.sessionId = sessionId
        setLog.exerciseName = exerciseName
        setLog.setNumber = setNumber
        setLog.weightKg = weightKg
        setLog.reps = reps
        setLog.setType = SetType.fromValue(setType).name
        setLog.isCompleted = true
        writeExecutor.execute {
            val session = workoutSessionDao.getById(sessionId)
            if (session == null) {
                Log.e("GymRepository", "Cannot log a set for a missing workout session.")
                mainHandler.post {
                    onLogged.accept(LoggedSetResult(-1L, PrCalculator.PersonalRecords.NONE))
                }
                return@execute
            }
            setLog.sessionUuid = session.uuid
            val resolvedExerciseId = if (exerciseId > 0L) {
                exerciseId
            } else {
                exerciseCatalogDao.getByNormalizedNameSync(
                    ExerciseMuscleResolver.normalizeName(exerciseName)
                )?.id ?: 0L
            }
            setLog.exerciseId = resolvedExerciseId
            val historicalSets = if (resolvedExerciseId > 0L) {
                val byId = setLogDao.getAllByExerciseIdSync(resolvedExerciseId)
                    .filter { it.sessionId != sessionId && it.isCompleted && !it.isDeleted }
                if (byId.isNotEmpty()) byId else setLogDao.getCompletedSetsForPrComparison(exerciseName, sessionId)
            } else {
                setLogDao.getCompletedSetsForPrComparison(exerciseName, sessionId)
            }
            val personalRecords = PrCalculator.detectPersonalRecords(setLog, historicalSets)
            val id = setLogDao.insert(setLog)
            mainHandler.post { onLogged.accept(LoggedSetResult(id, personalRecords)) }
        }
    }

    fun updateSet(setId: Long, weightKg: Double, reps: Int, setNumber: Int) {
        writeExecutor.execute {
            setLogDao.update(setId, weightKg, reps, setNumber, System.currentTimeMillis())
        }
    }

    fun updateSetWithNotes(setId: Long, weightKg: Double, reps: Int, setNumber: Int, notes: String?) {
        val cleanNotes = notes?.trim() ?: ""
        writeExecutor.execute {
            setLogDao.updateWithNotes(setId, weightKg, reps, setNumber, cleanNotes, System.currentTimeMillis())
        }
    }

    fun updateSetType(setId: Long, setType: String?) {
        writeExecutor.execute {
            setLogDao.updateSetType(setId, SetType.fromValue(setType).name, System.currentTimeMillis())
        }
    }

    fun deleteSet(setId: Long) {
        writeExecutor.execute {
            setLogDao.markDeleted(setId, System.currentTimeMillis())
        }
    }

    fun deleteExerciseRecords(exerciseName: String) {
        writeExecutor.execute {
            setLogDao.markExerciseDeleted(exerciseName.trim(), System.currentTimeMillis())
        }
    }

    companion object {
        private const val NUTRITION_PREFERENCES_PREFIX = "nutrition_goals_"
        private const val DEFAULT_CALORIES_GOAL = 2000.0
        private const val DEFAULT_PROTEIN_GOAL = 150.0
        private const val DEFAULT_CARBS_GOAL = 250.0
        private const val DEFAULT_FAT_GOAL = 70.0

        private fun nonEmpty(value: String?): Boolean = !value.isNullOrBlank()

        @JvmStatic
        fun routineSignature(routine: RoutineEntity): String =
            "${normalized(routine.name)}|${normalized(routine.exerciseNames)}"

        @JvmStatic
        fun sessionSignature(session: WorkoutSessionEntity): String =
            "${normalized(session.routineUuid)}|${normalized(session.sessionName)}|${session.startTimestamp ?: ""}"

        @JvmStatic
        fun setSignature(set: SetLogEntity): String =
            "${normalized(set.sessionUuid)}|${normalized(set.exerciseName)}|${set.setNumber}"

        @JvmStatic
        fun mealSignature(meal: MealLogEntity): String =
            "${meal.dateEpochMillis}|${normalized(meal.mealType)}|${normalized(meal.foodName)}|${Math.round(meal.calories * 10.0)}"

        @JvmStatic
        fun bodyMeasurementSignature(entity: BodyMeasurementEntity): String =
            "${entity.dateEpochMillis}" +
                "|${roundedTenth(entity.weightKg)}" +
                "|${roundedTenth(entity.neckCm)}" +
                "|${roundedTenth(entity.waistCm)}" +
                "|${roundedTenth(entity.chestCm)}" +
                "|${roundedTenth(entity.hipCm)}" +
                "|${roundedTenth(entity.armCm)}" +
                "|${roundedTenth(entity.leftArmCm)}" +
                "|${roundedTenth(entity.rightArmCm)}" +
                "|${roundedTenth(entity.leftForearmCm)}" +
                "|${roundedTenth(entity.rightForearmCm)}" +
                "|${roundedTenth(entity.thighCm)}" +
                "|${roundedTenth(entity.leftThighCm)}" +
                "|${roundedTenth(entity.rightThighCm)}" +
                "|${roundedTenth(entity.leftCalfCm)}" +
                "|${roundedTenth(entity.rightCalfCm)}" +
                "|${roundedTenth(entity.bodyFatPercent)}"

        private fun roundedTenth(value: Double?): String =
            if (value == null) "" else Math.round(value * 10.0).toString()

        private fun normalized(value: String?): String =
            value?.trim()?.lowercase(Locale.US) ?: ""

        private fun averageOrSingle(left: Double?, right: Double?): Double? = when {
            left != null && right != null -> (left + right) / 2.0
            else -> left ?: right
        }

        private fun sanitizePositive(value: Double?): Double? =
            if (value == null || !value.isFinite() || value <= 0.0 || value >= 1000.0) null else value

        private fun sanitizeBodyFat(value: Double?): Double? =
            if (value == null || !value.isFinite() || value < 1.0 || value > 75.0) null else value

        private fun startOfDay(epochMillis: Long): Long {
            val calendar = Calendar.getInstance()
            calendar.timeInMillis = epochMillis
            calendar.set(Calendar.HOUR_OF_DAY, 0)
            calendar.set(Calendar.MINUTE, 0)
            calendar.set(Calendar.SECOND, 0)
            calendar.set(Calendar.MILLISECOND, 0)
            return calendar.timeInMillis
        }

        private fun startOfNextDay(startOfDay: Long): Long {
            val calendar = Calendar.getInstance()
            calendar.timeInMillis = startOfDay
            calendar.add(Calendar.DAY_OF_MONTH, 1)
            return calendar.timeInMillis
        }

        private fun isPositiveFinite(value: Double): Boolean = value.isFinite() && value > 0

        private fun validateNutrients(calories: Double, protein: Double, carbs: Double, fat: Double) {
            if (!calories.isFinite() || !protein.isFinite() || !carbs.isFinite() ||
                !fat.isFinite() || calories < 0 || protein < 0 || carbs < 0 || fat < 0
            ) {
                throw IllegalArgumentException("Los valores nutricionales deben ser válidos y no negativos.")
            }
        }

        private fun requireMealType(mealType: String?): String {
            if (mealType.isNullOrBlank()) {
                throw IllegalArgumentException("Tipo de comida no válido.")
            }
            val clean = mealType.trim()
            return try {
                MealType.valueOf(clean.uppercase(Locale.US)).name
            } catch (_: IllegalArgumentException) {
                clean
            }
        }

        private fun requireFoodName(foodName: String?): String {
            if (foodName.isNullOrBlank()) {
                throw IllegalArgumentException("El nombre del alimento es obligatorio.")
            }
            return foodName.trim()
        }

        private fun joinCleanExercises(exercises: List<String>?): String {
            if (exercises == null) return ""
            return exercises.mapNotNull { it.trim().takeIf { clean -> clean.isNotEmpty() } }
                .joinToString(", ")
        }

        private fun calculateAnalyticsData(
            period: String?,
            sessions: List<WorkoutSessionEntity>,
            setLogs: List<SetLogEntity>
        ): AnalyticsData {
            val now = System.currentTimeMillis()
            val cutoffTime = periodCutoffTime(period, now)
            val sessionsById = HashMap<Long, WorkoutSessionEntity>()
            for (session in sessions) {
                sessionsById[session.id] = session
            }

            val analyticsData = AnalyticsData()
            val volumeBySession = HashMap<Long, AnalyticsData.SessionVolume>()
            val dateFormat = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
            for (setLog in setLogs) {
                val session = sessionsById[setLog.sessionId]
                val startTs = session?.startTimestamp
                if (startTs == null || startTs < cutoffTime ||
                    !WorkoutVolumeCalculator.isEffectiveVolumeSet(setLog, includeWarmups = false)
                ) {
                    continue
                }
                val volume = volumeBySession.getOrPut(session.id) {
                    AnalyticsData.SessionVolume().apply {
                        sessionId = session.id
                        timestamp = startTs
                        date = dateFormat.format(startTs)
                    }
                }
                volume.volumeKg += setLog.weightKg * setLog.reps
            }
            analyticsData.sessionVolumes.addAll(volumeBySession.values)
            analyticsData.sessionVolumes.sortWith { left, right ->
                val timestampOrder = left.timestamp.compareTo(right.timestamp)
                if (timestampOrder != 0) timestampOrder else left.sessionId.compareTo(right.sessionId)
            }

            // Group exercise history by exerciseId when linked (> 0), fallback to normalized name for legacy rows.
            val exerciseKeys = LinkedHashMap<String, String>()
            for (setLog in setLogs) {
                val session = sessionsById[setLog.sessionId]
                val startTs = session?.startTimestamp
                if (!setLog.isDeleted && startTs != null && startTs >= cutoffTime) {
                    val key = WorkoutVolumeCalculator.exerciseHistoryKey(setLog.exerciseId, setLog.exerciseName)
                    exerciseKeys[key] = setLog.exerciseName
                }
            }
            // Preserve exact execution order, never alphabetical.
            for ((exKey, displayExerciseName) in exerciseKeys) {
                val matchingSessions = ArrayList<WorkoutSessionEntity>()
                for (setLog in setLogs) {
                    val session = sessionsById[setLog.sessionId]
                    val logKey = WorkoutVolumeCalculator.exerciseHistoryKey(setLog.exerciseId, setLog.exerciseName)
                    if (!setLog.isDeleted && session != null && session.startTimestamp != null &&
                        logKey == exKey &&
                        session !in matchingSessions
                    ) {
                        matchingSessions.add(session)
                    }
                }
                matchingSessions.sortWith { left, right ->
                    val timestampOrder = (right.startTimestamp ?: 0L).compareTo(left.startTimestamp ?: 0L)
                    if (timestampOrder != 0) timestampOrder else right.id.compareTo(left.id)
                }
                if (matchingSessions.isEmpty()) {
                    continue
                }

                val progress = ExerciseProgress()
                progress.exerciseName = displayExerciseName
                val latest = matchingSessions[0]
                progress.latestDate = dateFormat.format(latest.startTimestamp)
                progress.latestSets = getSessionSetsByKey(setLogs, latest.id, exKey)
                addLatestStats(progress)

                if (matchingSessions.size > 1) {
                    val previous = matchingSessions[1]
                    progress.previousDate = dateFormat.format(previous.startTimestamp)
                    progress.previousSets = getSessionSetsByKey(setLogs, previous.id, exKey)
                    addPreviousStats(progress)
                } else {
                    progress.previousDate = ""
                }

                for (session in matchingSessions) {
                    if ((session.startTimestamp ?: 0L) >= cutoffTime) {
                        val point = getProgressPointByKey(setLogs, session, exKey, dateFormat)
                        if (point != null) {
                            progress.history.add(point)
                        }
                    }
                }
                Collections.reverse(progress.history)
                analyticsData.exerciseProgress.add(progress)
            }
            return analyticsData
        }

        private fun getProgressPointByKey(
            setLogs: List<SetLogEntity>,
            session: WorkoutSessionEntity,
            exerciseKey: String,
            dateFormat: SimpleDateFormat
        ): AnalyticsData.ProgressPoint? {
            val startTs = session.startTimestamp ?: return null
            val point = AnalyticsData.ProgressPoint()
            point.sessionId = session.id
            point.timestamp = startTs
            point.date = dateFormat.format(startTs)
            for (setLog in setLogs) {
                val logKey = WorkoutVolumeCalculator.exerciseHistoryKey(setLog.exerciseId, setLog.exerciseName)
                if (!WorkoutVolumeCalculator.isEffectiveVolumeSet(setLog, includeWarmups = false) ||
                    setLog.sessionId != session.id ||
                    logKey != exerciseKey
                ) {
                    continue
                }
                point.maxWeightKg = max(point.maxWeightKg, setLog.weightKg)
                point.estimated1RMKg = max(
                    point.estimated1RMKg,
                    UnitConverter.calculateEpley1RMKg(setLog.weightKg, setLog.reps)
                )
            }
            return if (point.maxWeightKg > 0) point else null
        }

        private fun isWarmup(setLog: SetLogEntity): Boolean =
            WorkoutVolumeCalculator.isWarmup(setLog.setType)

        private fun periodCutoffTime(period: String?, now: Long): Long =
            when ((period ?: "DAY").uppercase(Locale.US)) {
                "WEEK" -> now - 7L * 24L * 3600L * 1000L
                "MONTH" -> now - 30L * 24L * 3600L * 1000L
                "MONTHS_3" -> now - 90L * 24L * 3600L * 1000L
                "YEAR" -> now - 365L * 24L * 3600L * 1000L
                "DAY" -> now - 24L * 3600L * 1000L
                else -> 0L
            }

        private fun getSessionSetsByKey(
            entities: List<SetLogEntity>,
            sessionId: Long,
            exerciseKey: String
        ): List<SetLog> {
            val matching = entities.filter {
                !it.isDeleted && it.sessionId == sessionId &&
                    WorkoutVolumeCalculator.exerciseHistoryKey(it.exerciseId, it.exerciseName) == exerciseKey
            }.sortedWith { left, right ->
                val setOrder = left.setNumber.compareTo(right.setNumber)
                if (setOrder != 0) setOrder else left.id.compareTo(right.id)
            }
            return mapSetLogs(matching)
        }

        private fun mapSetLogs(entities: List<SetLogEntity>): List<SetLog> =
            entities.map { entity ->
                SetLog(
                    entity.id,
                    entity.sessionId,
                    entity.exerciseName,
                    entity.setNumber,
                    entity.weightKg,
                    entity.reps,
                    entity.isCompleted
                )
            }

        private fun addLatestStats(progress: ExerciseProgress) {
            for (set in progress.latestSets) {
                progress.latestVolumeKg += set.weightKg * set.reps
                progress.latestMaxWeightKg = max(progress.latestMaxWeightKg, set.weightKg)
                progress.latestTotalReps += set.reps
            }
            progress.latestSetCount = progress.latestSets.size
        }

        private fun addPreviousStats(progress: ExerciseProgress) {
            for (set in progress.previousSets) {
                progress.previousVolumeKg += set.weightKg * set.reps
                progress.previousMaxWeightKg = max(progress.previousMaxWeightKg, set.weightKg)
                progress.previousTotalReps += set.reps
            }
            progress.previousSetCount = progress.previousSets.size
        }
    }
}
