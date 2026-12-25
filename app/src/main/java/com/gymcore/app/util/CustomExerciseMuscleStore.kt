package com.gymcore.app.util

import android.content.Context
import com.gymcore.app.models.MuscleGroup
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.Collections

/**
 * Local persistent store of user-assigned primary and secondary [MuscleGroup]s
 * for custom exercises (or user overrides). Pure JSON helpers are 100% JVM-testable and
 * included in BackupManager v5 so custom muscle mappings survive backup & restore.
 */
object CustomExerciseMuscleStore {

    private const val PREFS_NAME = "custom_exercise_muscles_v1"
    private const val KEY_MAP_JSON = "mappings_json"

    class MuscleAssignment @JvmOverloads constructor(
        @JvmField val normalizedKey: String,
        @JvmField val displayName: String,
        @JvmField val primary: MuscleGroup,
        secondary: List<MuscleGroup>?,
        equipmentKey: String? = "",
        notes: String? = ""
    ) {
        @JvmField
        val secondary: List<MuscleGroup> = run {
            val dedup = LinkedHashSet<MuscleGroup>()
            secondary?.forEach { g ->
                if (g != primary) dedup.add(g)
            }
            Collections.unmodifiableList(ArrayList(dedup))
        }

        @JvmField
        val equipmentKey: String = equipmentKey?.trim().orEmpty()

        @JvmField
        val notes: String = notes?.trim().orEmpty()
    }

    @JvmStatic
    fun loadAll(context: Context): Map<String, MuscleAssignment> {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_MAP_JSON, null)
        if (raw.isNullOrBlank()) return emptyMap()
        return try {
            parseJson(raw)
        } catch (_: JSONException) {
            emptyMap()
        }
    }

    @JvmStatic
    fun get(context: Context, exerciseName: String?): MuscleAssignment? {
        val key = ExerciseCatalogMatcher.normalize(exerciseName)
        if (key.isEmpty()) return null
        return loadAll(context)[key]
    }

    @JvmStatic
    @JvmOverloads
    fun save(
        context: Context,
        exerciseName: String,
        primary: MuscleGroup,
        secondary: List<MuscleGroup>?,
        equipmentKey: String? = "",
        notes: String? = ""
    ) {
        val key = ExerciseCatalogMatcher.normalize(exerciseName)
        if (key.isEmpty()) return
        val map = LinkedHashMap(loadAll(context))
        map[key] = MuscleAssignment(key, exerciseName.trim(), primary, secondary, equipmentKey, notes)
        persistAll(context, map)
    }

    @JvmStatic
    fun mergeAll(context: Context, incoming: Map<String, MuscleAssignment>?) {
        if (incoming.isNullOrEmpty()) return
        val current = LinkedHashMap(loadAll(context))
        current.putAll(incoming)
        persistAll(context, current)
    }

    @JvmStatic
    fun persistAll(context: Context, map: Map<String, MuscleAssignment>) {
        try {
            val json = toJson(map)
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_MAP_JSON, json)
                .apply()
        } catch (_: JSONException) {
        }
    }

    @JvmStatic
    @Throws(JSONException::class)
    fun toJson(map: Map<String, MuscleAssignment>): String {
        val root = JSONObject()
        for ((key, assignment) in map) {
            val obj = JSONObject().apply {
                put("displayName", assignment.displayName)
                put("primary", assignment.primary.key)
                val sec = JSONArray()
                assignment.secondary.forEach { sec.put(it.key) }
                put("secondary", sec)
                if (assignment.equipmentKey.isNotEmpty()) put("equipment", assignment.equipmentKey)
                if (assignment.notes.isNotEmpty()) put("notes", assignment.notes)
            }
            root.put(key, obj)
        }
        return root.toString()
    }

    @JvmStatic
    @Throws(JSONException::class)
    fun parseJson(raw: String?): Map<String, MuscleAssignment> {
        if (raw.isNullOrBlank()) return emptyMap()
        val root = JSONObject(raw)
        val out = LinkedHashMap<String, MuscleAssignment>()
        val keys = root.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val obj = root.optJSONObject(key) ?: continue
            val primary = MuscleGroup.fromKey(obj.optString("primary", "")) ?: continue
            val displayName = obj.optString("displayName", key).trim()
            val secondary = ArrayList<MuscleGroup>()
            val secArr = obj.optJSONArray("secondary")
            if (secArr != null) {
                for (i in 0 until secArr.length()) {
                    val g = MuscleGroup.fromKey(secArr.optString(i, ""))
                    if (g != null && g != primary) secondary.add(g)
                }
            }
            val equipmentKey = obj.optString("equipment", "").trim()
            val notes = obj.optString("notes", "").trim()
            val normKey = ExerciseCatalogMatcher.normalize(key)
            if (normKey.isNotEmpty()) {
                out[normKey] = MuscleAssignment(
                    normKey, displayName, primary, secondary, equipmentKey, notes
                )
            }
        }
        return out
    }
}
