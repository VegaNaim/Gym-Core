package com.gymcore.app.util

import android.app.Application
import android.net.Uri
import android.os.Handler
import android.os.Looper
import com.gymcore.app.data.local.BodyMeasurementEntity
import com.gymcore.app.data.local.MealGroupEntity
import com.gymcore.app.data.local.MealLogEntity
import com.gymcore.app.data.local.MealTag
import com.gymcore.app.data.local.MealType
import com.gymcore.app.data.local.RoutineCategory
import com.gymcore.app.data.local.RoutineEntity
import com.gymcore.app.data.local.SetLogEntity
import com.gymcore.app.data.local.WorkoutSessionEntity
import com.gymcore.app.data.repository.GymRepository
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors

class BackupManager(private val application: Application) {

    private val repository = GymRepository(application)
    private val mainHandler = Handler(Looper.getMainLooper())

    fun interface ResultListener {
        fun onComplete(summary: Summary?, error: Exception?)
    }

    class Summary @JvmOverloads constructor(
        @JvmField val routines: Int,
        @JvmField val sessions: Int,
        @JvmField val meals: Int = 0,
        @JvmField val bodyMeasurements: Int = 0
    )

    fun exportJson(destination: Uri, listener: ResultListener) {
        EXECUTOR.execute {
            try {
                val snapshot = repository.backupSnapshot
                val customMuscles = CustomExerciseMuscleStore.loadAll(application)
                openOutput(destination).use { stream ->
                    BufferedWriter(OutputStreamWriter(stream, StandardCharsets.UTF_8)).use { writer ->
                        writer.write(serializeJson(snapshot, customMuscles))
                    }
                }
                postResult(
                    listener,
                    Summary(
                        snapshot.routines.size,
                        snapshot.sessions.size,
                        snapshot.meals.size,
                        snapshot.bodyMeasurements.size
                    ),
                    null
                )
            } catch (exception: Exception) {
                postResult(listener, null, exception)
            }
        }
    }

    fun exportCsv(destination: Uri, listener: ResultListener) {
        EXECUTOR.execute {
            try {
                val snapshot = repository.backupSnapshot
                openOutput(destination).use { stream ->
                    BufferedWriter(OutputStreamWriter(stream, StandardCharsets.UTF_8)).use { writer ->
                        writer.write(serializeCsv(snapshot))
                    }
                }
                postResult(
                    listener,
                    Summary(
                        snapshot.routines.size,
                        snapshot.sessions.size,
                        snapshot.meals.size,
                        snapshot.bodyMeasurements.size
                    ),
                    null
                )
            } catch (exception: Exception) {
                postResult(listener, null, exception)
            }
        }
    }

    fun importJson(source: Uri, listener: ResultListener) {
        EXECUTOR.execute {
            try {
                val jsonText = openInput(source).use { stream ->
                    BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).use { reader ->
                        val json = StringBuilder()
                        val buffer = CharArray(4096)
                        var count: Int
                        while (reader.read(buffer).also { count = it } != -1) {
                            json.append(buffer, 0, count)
                        }
                        json.toString()
                    }
                }
                val backup = parseJson(jsonText)
                repository.importBackup(backup)
                CustomExerciseMuscleStore.mergeAll(
                    application,
                    parseCustomExerciseMuscles(jsonText)
                )
                postResult(
                    listener,
                    Summary(
                        backup.routines.size,
                        backup.sessions.size,
                        backup.meals.size,
                        backup.bodyMeasurements.size
                    ),
                    null
                )
            } catch (exception: Exception) {
                postResult(listener, null, exception)
            }
        }
    }

    @Throws(IOException::class)
    private fun openOutput(uri: Uri): OutputStream =
        application.contentResolver.openOutputStream(uri)
            ?: throw IOException("No se pudo abrir el archivo de destino.")

    @Throws(IOException::class)
    private fun openInput(uri: Uri): InputStream =
        application.contentResolver.openInputStream(uri)
            ?: throw IOException("No se pudo abrir el archivo seleccionado.")

    private fun postResult(listener: ResultListener, summary: Summary?, error: Exception?) {
        mainHandler.post { listener.onComplete(summary, error) }
    }

    companion object {
        const val SCHEMA_VERSION = 5
        private const val CSV_HEADER =
            "fecha,rutina,ejercicio,serie,tipo_serie,peso_kg,repeticiones,volumen_kg,notas"
        private const val MEALS_CSV_HEADER =
            "fecha,comida,alimento,calorias,proteina_g,carbohidratos_g,grasas_g"
        private val EXECUTOR = Executors.newSingleThreadExecutor()

        @JvmStatic
        @JvmOverloads
        @Throws(JSONException::class)
        fun serializeJson(
            snapshot: GymRepository.BackupSnapshot,
            customExerciseMuscles: Map<String, CustomExerciseMuscleStore.MuscleAssignment>? = null
        ): String {
            val root = JSONObject()
            root.put("schemaVersion", SCHEMA_VERSION)
            root.put("exportedAt", System.currentTimeMillis())

            val routines = JSONArray()
            for (routine in snapshot.routines) {
                val item = JSONObject()
                item.put("uuid", routine.uuid)
                item.put("updatedAt", routine.updatedAt)
                item.put("name", routine.name)
                item.put("notes", nullable(routine.notes))
                val exercises = JSONArray()
                val rawNames = routine.exerciseNames
                if (!rawNames.isNullOrBlank()) {
                    for (exercise in rawNames.split(",")) {
                        val clean = exercise.trim()
                        if (clean.isNotEmpty()) {
                            exercises.put(clean)
                        }
                    }
                }
                item.put("exercises", exercises)
                item.put("exerciseConfigsJson", text(routine.exerciseConfigsJson))
                item.put("category", text(routine.category))
                item.put("scheduledOrCreatedAt", routine.scheduledOrCreatedAt)
                item.put("isDeleted", routine.isDeleted)
                routines.put(item)
            }
            root.put("routines", routines)

            val sessions = JSONArray()
            for (session in snapshot.sessions) {
                val item = JSONObject()
                item.put("uuid", session.uuid)
                item.put("updatedAt", session.updatedAt)
                item.put("routineUuid", nullable(session.routineUuid))
                item.put("sessionName", nullable(session.sessionName))
                item.put("category", text(session.category))
                item.put("startTimestamp", nullable(session.startTimestamp))
                item.put("durationSeconds", session.durationSeconds)
                item.put("isFinished", session.isFinished)
                item.put("isDeleted", session.isDeleted)
                sessions.put(item)
            }
            root.put("sessions", sessions)

            val sets = JSONArray()
            for (set in snapshot.sets) {
                val item = JSONObject()
                item.put("uuid", set.uuid)
                item.put("updatedAt", set.updatedAt)
                item.put("sessionUuid", set.sessionUuid)
                item.put("exerciseName", set.exerciseName)
                item.put("setNumber", set.setNumber)
                item.put("setType", set.setType)
                item.put("weightKg", set.weightKg)
                item.put("reps", set.reps)
                item.put("notes", set.notes)
                item.put("isCompleted", set.isCompleted)
                item.put("isDeleted", set.isDeleted)
                sets.put(item)
            }
            root.put("sets", sets)

            val meals = JSONArray()
            if (snapshot.meals != null) {
                for (meal in snapshot.meals) {
                    val item = JSONObject()
                    item.put("uuid", meal.uuid)
                    item.put("updatedAt", meal.updatedAt)
                    item.put("dateEpochMillis", meal.dateEpochMillis)
                    item.put("mealType", meal.mealType)
                    item.put("foodName", meal.foodName)
                    item.put("calories", meal.calories)
                    item.put("proteinGrams", meal.proteinGrams)
                    item.put("carbsGrams", meal.carbsGrams)
                    item.put("fatGrams", meal.fatGrams)
                    item.put("mealTag", text(meal.mealTag))
                    item.put("isDeleted", meal.isDeleted)
                    meals.put(item)
                }
            }
            root.put("meals", meals)

            val mealGroups = JSONArray()
            if (snapshot.mealGroups != null) {
                for (group in snapshot.mealGroups) {
                    val item = JSONObject()
                    item.put("uuid", group.uuid)
                    item.put("name", group.name)
                    item.put("sortOrder", group.sortOrder)
                    item.put("updatedAt", group.updatedAt)
                    item.put("isDeleted", group.isDeleted)
                    mealGroups.put(item)
                }
            }
            root.put("mealGroups", mealGroups)

            val bodyMeasurements = JSONArray()
            if (snapshot.bodyMeasurements != null) {
                for (bm in snapshot.bodyMeasurements) {
                    val item = JSONObject()
                    item.put("uuid", bm.uuid)
                    item.put("dateEpochMillis", bm.dateEpochMillis)
                    item.put("weightKg", nullable(bm.weightKg))
                    item.put("neckCm", nullable(bm.neckCm))
                    item.put("waistCm", nullable(bm.waistCm))
                    item.put("chestCm", nullable(bm.chestCm))
                    item.put("hipCm", nullable(bm.hipCm))
                    item.put("armCm", nullable(bm.armCm))
                    item.put("leftArmCm", nullable(bm.leftArmCm))
                    item.put("rightArmCm", nullable(bm.rightArmCm))
                    item.put("leftForearmCm", nullable(bm.leftForearmCm))
                    item.put("rightForearmCm", nullable(bm.rightForearmCm))
                    item.put("thighCm", nullable(bm.thighCm))
                    item.put("leftThighCm", nullable(bm.leftThighCm))
                    item.put("rightThighCm", nullable(bm.rightThighCm))
                    item.put("leftCalfCm", nullable(bm.leftCalfCm))
                    item.put("rightCalfCm", nullable(bm.rightCalfCm))
                    item.put("bodyFatPercent", nullable(bm.bodyFatPercent))
                    item.put("navyBodyFatPercent", nullable(bm.navyBodyFatPercent))
                    item.put("classicBodyFatPercent", nullable(bm.classicBodyFatPercent))
                    item.put("notes", text(bm.notes))
                    item.put("updatedAt", bm.updatedAt)
                    item.put("isDeleted", bm.isDeleted)
                    bodyMeasurements.put(item)
                }
            }
            root.put("bodyMeasurements", bodyMeasurements)

            if (!customExerciseMuscles.isNullOrEmpty()) {
                root.put(
                    "customExerciseMuscles",
                    JSONObject(CustomExerciseMuscleStore.toJson(customExerciseMuscles))
                )
            }
            return root.toString(2)
        }

        @JvmStatic
        @Throws(JSONException::class)
        fun parseJson(json: String): GymRepository.BackupSnapshot {
            val root = JSONObject(json)
            val version = root.getInt("schemaVersion")
            if (version < 1 || version > SCHEMA_VERSION) {
                throw JSONException("Versión de respaldo no compatible: $version")
            }
            val routineItems = root.getJSONArray("routines")
            val sessionItems = root.getJSONArray("sessions")
            val setItems = root.getJSONArray("sets")

            val routines = ArrayList<RoutineEntity>()
            for (i in 0 until routineItems.length()) {
                val item = routineItems.getJSONObject(i)
                val routine = RoutineEntity()
                routine.uuid = requiredString(item, "uuid")
                routine.updatedAt = item.getLong("updatedAt")
                routine.name = requiredString(item, "name")
                routine.notes = nullableString(item, "notes")
                val exercises = item.getJSONArray("exercises")
                val names = ArrayList<String>()
                for (exerciseIndex in 0 until exercises.length()) {
                    names.add(exercises.getString(exerciseIndex))
                }
                routine.exerciseNames = names.joinToString(", ")
                routine.exerciseConfigsJson = item.optString("exerciseConfigsJson", "")
                routine.category = RoutineCategory.fromRaw(item.optString("category", "")).storageValue
                routine.scheduledOrCreatedAt = item.optLong("scheduledOrCreatedAt", routine.updatedAt)
                routine.isDeleted = item.optBoolean("isDeleted", false)
                routines.add(routine)
            }

            val sessions = ArrayList<WorkoutSessionEntity>()
            for (i in 0 until sessionItems.length()) {
                val item = sessionItems.getJSONObject(i)
                val session = WorkoutSessionEntity()
                session.uuid = requiredString(item, "uuid")
                session.updatedAt = item.getLong("updatedAt")
                session.routineUuid = nullableString(item, "routineUuid")
                session.sessionName = nullableString(item, "sessionName")
                session.category = RoutineCategory.fromRaw(item.optString("category", "")).storageValue
                session.startTimestamp = nullableLong(item, "startTimestamp")
                session.durationSeconds = item.optLong("durationSeconds", 0L)
                session.isFinished = item.optBoolean("isFinished", false)
                session.isDeleted = item.optBoolean("isDeleted", false)
                sessions.add(session)
            }

            val sets = ArrayList<SetLogEntity>()
            for (i in 0 until setItems.length()) {
                val item = setItems.getJSONObject(i)
                val set = SetLogEntity()
                set.uuid = requiredString(item, "uuid")
                set.updatedAt = item.getLong("updatedAt")
                set.sessionUuid = requiredString(item, "sessionUuid")
                set.exerciseName = requiredString(item, "exerciseName")
                set.setNumber = item.getInt("setNumber")
                set.setType = requiredString(item, "setType")
                set.weightKg = item.getDouble("weightKg")
                set.reps = item.getInt("reps")
                set.notes = item.optString("notes", "")
                set.isCompleted = item.optBoolean("isCompleted", true)
                set.isDeleted = item.optBoolean("isDeleted", false)
                sets.add(set)
            }

            // Retrocompatible con respaldos v1 que no incluyen el arreglo "meals"
            val meals = ArrayList<MealLogEntity>()
            val mealItems = root.optJSONArray("meals")
            if (mealItems != null) {
                for (i in 0 until mealItems.length()) {
                    val item = mealItems.getJSONObject(i)
                    val meal = MealLogEntity()
                    meal.uuid = requiredString(item, "uuid")
                    meal.updatedAt = item.getLong("updatedAt")
                    meal.dateEpochMillis = item.getLong("dateEpochMillis")
                    val rawMealType = requiredString(item, "mealType").trim()
                    meal.mealType = try {
                        MealType.valueOf(rawMealType.uppercase(Locale.US)).name
                    } catch (_: IllegalArgumentException) {
                        rawMealType
                    }
                    meal.foodName = requiredString(item, "foodName")
                    meal.calories = nonNegativeDouble(item, "calories")
                    meal.proteinGrams = nonNegativeDouble(item, "proteinGrams")
                    meal.carbsGrams = nonNegativeDouble(item, "carbsGrams")
                    meal.fatGrams = nonNegativeDouble(item, "fatGrams")
                    meal.mealTag = MealTag.fromRaw(item.optString("mealTag", "")).storageKey
                    meal.isDeleted = item.optBoolean("isDeleted", false)
                    meals.add(meal)
                }
            }

            val mealGroups = ArrayList<MealGroupEntity>()
            val groupItems = root.optJSONArray("mealGroups")
            if (groupItems != null) {
                for (i in 0 until groupItems.length()) {
                    val item = groupItems.getJSONObject(i)
                    val group = MealGroupEntity()
                    group.uuid = requiredString(item, "uuid")
                    group.name = requiredString(item, "name")
                    group.sortOrder = item.optInt("sortOrder", i)
                    group.updatedAt = item.optLong("updatedAt", System.currentTimeMillis())
                    group.isDeleted = item.optBoolean("isDeleted", false)
                    mealGroups.add(group)
                }
            }

            val bodyMeasurements = ArrayList<BodyMeasurementEntity>()
            val bmItems = root.optJSONArray("bodyMeasurements")
            if (bmItems != null) {
                for (i in 0 until bmItems.length()) {
                    val item = bmItems.getJSONObject(i)
                    val bm = BodyMeasurementEntity()
                    bm.uuid = requiredString(item, "uuid")
                    bm.dateEpochMillis = item.getLong("dateEpochMillis")
                    bm.weightKg = nullablePositiveDouble(item, "weightKg")
                    bm.neckCm = nullablePositiveDouble(item, "neckCm")
                    bm.waistCm = nullablePositiveDouble(item, "waistCm")
                    bm.chestCm = nullablePositiveDouble(item, "chestCm")
                    bm.hipCm = nullablePositiveDouble(item, "hipCm")
                    bm.armCm = nullablePositiveDouble(item, "armCm")
                    bm.leftArmCm = nullablePositiveDouble(item, "leftArmCm")
                    bm.rightArmCm = nullablePositiveDouble(item, "rightArmCm")
                    bm.leftForearmCm = nullablePositiveDouble(item, "leftForearmCm")
                    bm.rightForearmCm = nullablePositiveDouble(item, "rightForearmCm")
                    bm.thighCm = nullablePositiveDouble(item, "thighCm")
                    bm.leftThighCm = nullablePositiveDouble(item, "leftThighCm")
                    bm.rightThighCm = nullablePositiveDouble(item, "rightThighCm")
                    bm.leftCalfCm = nullablePositiveDouble(item, "leftCalfCm")
                    bm.rightCalfCm = nullablePositiveDouble(item, "rightCalfCm")
                    bm.bodyFatPercent = nullableBodyFatDouble(item, "bodyFatPercent")
                    bm.navyBodyFatPercent = nullableBodyFatDouble(item, "navyBodyFatPercent")
                    bm.classicBodyFatPercent = nullableBodyFatDouble(item, "classicBodyFatPercent")
                    bm.notes = item.optString("notes", "")
                    bm.updatedAt = item.optLong("updatedAt", bm.dateEpochMillis)
                    bm.isDeleted = item.optBoolean("isDeleted", false)
                    if (bm.isDeleted || bm.hasAnyMeasurement()) {
                        bodyMeasurements.add(bm)
                    }
                }
            }

            return GymRepository.BackupSnapshot(
                routines,
                sessions,
                sets,
                meals,
                mealGroups,
                bodyMeasurements
            )
        }

        @JvmStatic
        fun parseCustomExerciseMuscles(json: String): Map<String, CustomExerciseMuscleStore.MuscleAssignment> {
            return try {
                val root = JSONObject(json)
                val mapObj = root.optJSONObject("customExerciseMuscles") ?: return emptyMap()
                CustomExerciseMuscleStore.parseJson(mapObj.toString())
            } catch (_: JSONException) {
                emptyMap()
            }
        }

        @JvmStatic
        fun serializeCsv(snapshot: GymRepository.BackupSnapshot): String {
            val routinesByUuid = HashMap<String, RoutineEntity>()
            for (routine in snapshot.routines) {
                routinesByUuid[routine.uuid] = routine
            }
            val sessionsByUuid = HashMap<String, WorkoutSessionEntity>()
            val sessionNames = HashMap<String, String>()
            for (session in snapshot.sessions) {
                sessionsByUuid[session.uuid] = session
                val routine = routinesByUuid[session.routineUuid]
                sessionNames[session.uuid] = if (routine == null) {
                    text(session.sessionName)
                } else {
                    text(routine.name)
                }
            }

            val csv = StringBuilder(CSV_HEADER).append('\n')
            for (set in snapshot.sets) {
                val session = sessionsByUuid[set.sessionUuid]
                val startTs = session?.startTimestamp
                if (session == null || startTs == null || set.isDeleted || session.isDeleted) {
                    continue
                }
                appendCsvRow(
                    csv,
                    arrayOf(
                        formatTimestamp(startTs),
                        sessionNames[set.sessionUuid],
                        set.exerciseName,
                        set.setNumber.toString(),
                        set.setType,
                        set.weightKg.toString(),
                        set.reps.toString(),
                        (set.weightKg * set.reps).toString(),
                        set.notes
                    )
                )
            }

            if (snapshot.meals != null) {
                val activeMeals = snapshot.meals.filterNot { it.isDeleted }
                if (activeMeals.isNotEmpty()) {
                    csv.append('\n').append(MEALS_CSV_HEADER).append('\n')
                    for (meal in activeMeals) {
                        appendCsvRow(
                            csv,
                            arrayOf(
                                formatTimestamp(meal.dateEpochMillis),
                                meal.mealType,
                                meal.foodName,
                                meal.calories.toString(),
                                meal.proteinGrams.toString(),
                                meal.carbsGrams.toString(),
                                meal.fatGrams.toString()
                            )
                        )
                    }
                }
            }
            return csv.toString()
        }

        @JvmStatic
        fun sameMealSignature(first: MealLogEntity, second: MealLogEntity): Boolean =
            GymRepository.mealSignature(first) == GymRepository.mealSignature(second)

        @JvmStatic
        fun sameBodyMeasurementSignature(
            first: BodyMeasurementEntity,
            second: BodyMeasurementEntity
        ): Boolean = GymRepository.bodyMeasurementSignature(first) ==
            GymRepository.bodyMeasurementSignature(second)

        @JvmStatic
        fun sameRoutineSignature(first: RoutineEntity, second: RoutineEntity): Boolean =
            GymRepository.routineSignature(first) == GymRepository.routineSignature(second)

        @JvmStatic
        fun sameSessionSignature(first: WorkoutSessionEntity, second: WorkoutSessionEntity): Boolean =
            GymRepository.sessionSignature(first) == GymRepository.sessionSignature(second)

        @JvmStatic
        fun sameSetSignature(first: SetLogEntity, second: SetLogEntity): Boolean =
            GymRepository.setSignature(first) == GymRepository.setSignature(second)

        @Throws(JSONException::class)
        private fun requiredString(jsonObj: JSONObject, key: String): String {
            val value = jsonObj.getString(key)
            if (value.trim().isEmpty()) {
                throw JSONException("El campo '$key' no puede estar vacío.")
            }
            return value
        }

        private fun nullableString(jsonObj: JSONObject, key: String): String? =
            if (jsonObj.isNull(key)) null else jsonObj.optString(key, null)

        @Throws(JSONException::class)
        private fun nullableLong(jsonObj: JSONObject, key: String): Long? =
            if (jsonObj.isNull(key)) null else jsonObj.getLong(key)

        @Throws(JSONException::class)
        private fun nonNegativeDouble(jsonObj: JSONObject, key: String): Double {
            val value = jsonObj.getDouble(key)
            if (!value.isFinite() || value < 0.0) {
                throw JSONException("El campo '$key' debe ser un número no negativo.")
            }
            return value
        }

        @Throws(JSONException::class)
        private fun nullablePositiveDouble(jsonObj: JSONObject, key: String): Double? {
            if (!jsonObj.has(key) || jsonObj.isNull(key)) {
                return null
            }
            val value = jsonObj.getDouble(key)
            if (!value.isFinite() || value <= 0.0 || value >= 1000.0) {
                throw JSONException("El campo '$key' debe ser un número positivo válido.")
            }
            return value
        }

        @Throws(JSONException::class)
        private fun nullableBodyFatDouble(jsonObj: JSONObject, key: String): Double? {
            if (!jsonObj.has(key) || jsonObj.isNull(key)) {
                return null
            }
            val value = jsonObj.getDouble(key)
            if (!value.isFinite() || value < 1.0 || value > 75.0) {
                throw JSONException("El campo '$key' debe estar entre 1 y 75.")
            }
            return value
        }

        private fun nullable(value: Any?): Any = value ?: JSONObject.NULL

        private fun text(value: String?): String = value ?: ""

        private fun formatTimestamp(timestamp: Long): String {
            val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
            format.timeZone = TimeZone.getTimeZone("UTC")
            return format.format(Date(timestamp))
        }

        private fun appendCsvRow(csv: StringBuilder, fields: Array<String?>) {
            for (i in fields.indices) {
                if (i > 0) {
                    csv.append(',')
                }
                val field = text(fields[i])
                csv.append('"').append(field.replace("\"", "\"\"")).append('"')
            }
            csv.append('\n')
        }
    }
}
