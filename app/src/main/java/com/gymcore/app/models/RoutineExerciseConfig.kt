package com.gymcore.app.models

import com.gymcore.app.ui.WorkoutTimerController
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/**
 * Per-exercise target configuration inside a [com.gymcore.app.data.local.RoutineEntity].
 */
class RoutineExerciseConfig @JvmOverloads constructor(
    name: String,
    targetSets: Int = DEFAULT_TARGET_SETS,
    targetReps: String? = DEFAULT_TARGET_REPS,
    restSeconds: Int = DEFAULT_REST_SECONDS,
    targetWeightKg: Double = 0.0,
    exerciseId: Long = 0L
) {
    @JvmField val name: String = name.trim()
    @JvmField val targetSets: Int = clampSets(targetSets)
    @JvmField val targetReps: String = sanitizeReps(targetReps)
    @JvmField val restSeconds: Int = clampRestSeconds(restSeconds)
    @JvmField val targetWeightKg: Double = sanitizeWeightKg(targetWeightKg)
    @JvmField val exerciseId: Long = max(0L, exerciseId)

    fun getSuggestedNumericReps(fallback: Int): Int {
        val digits = StringBuilder()
        var started = false
        for (ch in targetReps) {
            if (ch.isDigit()) {
                digits.append(ch)
                started = true
            } else if (started) {
                break
            }
        }
        if (digits.isEmpty()) return fallback
        return try {
            val parsed = digits.toString().toInt()
            if (parsed > 0) parsed else fallback
        } catch (_: NumberFormatException) {
            fallback
        }
    }

    val formattedRestMmSs: String
        get() = WorkoutTimerController.formatRestSecondsMmSs(restSeconds)

    companion object {
        const val DEFAULT_TARGET_SETS = 3
        const val DEFAULT_TARGET_REPS = "8-12"
        const val DEFAULT_REST_SECONDS = 90

        const val MIN_TARGET_SETS = 1
        const val MAX_TARGET_SETS = 20
        const val MIN_REST_SECONDS = 5
        const val MAX_REST_SECONDS = 3600

        @JvmStatic
        fun clampSets(sets: Int): Int = max(MIN_TARGET_SETS, min(MAX_TARGET_SETS, sets))

        @JvmStatic
        fun clampRestSeconds(restSeconds: Int): Int {
            if (restSeconds <= 0) return DEFAULT_REST_SECONDS
            return max(MIN_REST_SECONDS, min(MAX_REST_SECONDS, restSeconds))
        }

        @JvmStatic
        fun sanitizeReps(raw: String?): String {
            if (raw == null) return DEFAULT_TARGET_REPS
            var clean = raw.trim()
            if (clean.isEmpty()) return DEFAULT_TARGET_REPS
            if (clean.length > 16) clean = clean.substring(0, 16).trim()
            return clean.ifEmpty { DEFAULT_TARGET_REPS }
        }

        @JvmStatic
        fun sanitizeWeightKg(weightKg: Double): Double {
            if (!weightKg.isFinite() || weightKg <= 0.0) return 0.0
            return (weightKg * 100.0).roundToLong() / 100.0
        }

        @JvmStatic
        fun toJson(configs: List<RoutineExerciseConfig?>?): String {
            if (configs.isNullOrEmpty()) return "[]"
            val array = JSONArray()
            for (config in configs) {
                if (config == null || config.name.isEmpty()) continue
                val obj = JSONObject()
                try {
                    obj.put("name", config.name)
                    obj.put("sets", config.targetSets)
                    obj.put("reps", config.targetReps)
                    obj.put("rest", config.restSeconds)
                    if (config.targetWeightKg > 0.0) {
                        obj.put("weightKg", config.targetWeightKg)
                    }
                    if (config.exerciseId > 0L) {
                        obj.put("exerciseId", config.exerciseId)
                    }
                    array.put(obj)
                } catch (_: JSONException) {
                }
            }
            return array.toString()
        }

        @JvmStatic
        fun toCsvNames(configs: List<RoutineExerciseConfig?>?): String {
            if (configs.isNullOrEmpty()) return ""
            return configs.mapNotNull { it?.name?.takeIf(String::isNotEmpty) }.joinToString(", ")
        }

        @JvmStatic
        fun fromNames(names: List<String?>?): List<RoutineExerciseConfig> {
            if (names == null) return ArrayList()
            return names.mapNotNull { it?.trim()?.takeIf(String::isNotEmpty)?.let(::RoutineExerciseConfig) }
                .toMutableList()
        }

        @JvmStatic
        fun fromEntity(
            exerciseNamesCsv: String?,
            exerciseConfigsJson: String?
        ): List<RoutineExerciseConfig> {
            val parsedJson = parseJsonArray(exerciseConfigsJson)
            val csvNames = splitCsvNames(exerciseNamesCsv)

            if (parsedJson.isEmpty()) return fromNames(csvNames)
            if (csvNames.isEmpty()) return parsedJson
            if (parsedJson.size == csvNames.size &&
                parsedJson.indices.all { parsedJson[it].name.equals(csvNames[it], ignoreCase = true) }
            ) {
                return parsedJson
            }

            val byKey = parsedJson.associateBy { it.name.lowercase(Locale.US) }
            return csvNames.map { csvName ->
                val existing = byKey[csvName.lowercase(Locale.US)]
                if (existing != null) {
                    RoutineExerciseConfig(
                        csvName, existing.targetSets, existing.targetReps,
                        existing.restSeconds, existing.targetWeightKg, existing.exerciseId
                    )
                } else {
                    RoutineExerciseConfig(csvName)
                }
            }
        }

        @JvmStatic
        fun parseJsonArray(json: String?): List<RoutineExerciseConfig> {
            val list = ArrayList<RoutineExerciseConfig>()
            if (json.isNullOrBlank()) return list
            try {
                val array = JSONArray(json)
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val name = obj.optString("name", "").trim()
                    if (name.isEmpty()) continue
                    val sets = obj.optInt("sets", DEFAULT_TARGET_SETS)
                    val reps = obj.optString("reps", DEFAULT_TARGET_REPS)
                    val rest = obj.optInt("rest", DEFAULT_REST_SECONDS)
                    val weightKg = obj.optDouble("weightKg", 0.0)
                    val exerciseId = obj.optLong("exerciseId", 0L)
                    list.add(RoutineExerciseConfig(name, sets, reps, rest, weightKg, exerciseId))
                }
            } catch (_: JSONException) {
            }
            return list
        }

        private fun splitCsvNames(csv: String?): List<String> {
            if (csv.isNullOrBlank()) return emptyList()
            return csv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        }
    }
}
