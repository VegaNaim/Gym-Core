package com.gymcore.app.util

import android.content.Context
import com.gymcore.app.models.PresetRoutine
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.nio.charset.StandardCharsets

object PresetRoutineLoader {
    const val ASSET_FILE_NAME = "preset_routines.json"

    @JvmStatic
    @Throws(IOException::class, JSONException::class)
    fun loadFromAssets(context: Context): PresetRoutine.Catalog {
        val raw = context.assets.open(ASSET_FILE_NAME).bufferedReader(StandardCharsets.UTF_8).use {
            it.readText()
        }
        return parseJson(raw)
    }

    @JvmStatic
    @Throws(JSONException::class)
    fun parseJson(rawJson: String): PresetRoutine.Catalog {
        val root = JSONObject(rawJson)

        val categories = ArrayList<PresetRoutine.PresetCategory>()
        val categoriesById = HashMap<String, PresetRoutine.PresetCategory>()
        val categoriesArray = root.getJSONArray("categories")
        for (i in 0 until categoriesArray.length()) {
            val catObj = categoriesArray.getJSONObject(i)
            val id = requiredNonEmpty(catObj, "id")
            val nameObj = catObj.getJSONObject("name")
            val category = PresetRoutine.PresetCategory(
                id,
                requiredNonEmpty(nameObj, "es"),
                requiredNonEmpty(nameObj, "en")
            )
            categories.add(category)
            categoriesById[id] = category
        }

        val routines = ArrayList<PresetRoutine>()
        val routinesArray = root.getJSONArray("routines")
        for (i in 0 until routinesArray.length()) {
            val item = routinesArray.getJSONObject(i)
            val id = requiredNonEmpty(item, "id")
            val categoryId = requiredNonEmpty(item, "categoryId")
            val category = categoriesById[categoryId]
            val categoryEs = category?.nameEs ?: categoryId
            val categoryEn = category?.nameEn ?: categoryId

            val nameObj = item.getJSONObject("name")
            val descObj = item.getJSONObject("description")
            val level = requiredNonEmpty(item, "level")
            val daysPerWeek = item.getInt("daysPerWeek")

            val exercisesArray = item.getJSONArray("exercises")
            val exercises = ArrayList<PresetRoutine.PresetExercise>(exercisesArray.length())
            for (j in 0 until exercisesArray.length()) {
                val exObj = exercisesArray.getJSONObject(j)
                val exName = exObj.getJSONObject("name")
                exercises.add(
                    PresetRoutine.PresetExercise(
                        requiredNonEmpty(exName, "es"),
                        requiredNonEmpty(exName, "en"),
                        requiredNonEmpty(exObj, "sets"),
                        exObj.getInt("restSeconds")
                    )
                )
            }

            routines.add(
                PresetRoutine(
                    id,
                    categoryId,
                    categoryEs,
                    categoryEn,
                    requiredNonEmpty(nameObj, "es"),
                    requiredNonEmpty(nameObj, "en"),
                    requiredNonEmpty(descObj, "es"),
                    requiredNonEmpty(descObj, "en"),
                    level,
                    daysPerWeek,
                    exercises
                )
            )
        }

        return PresetRoutine.Catalog(categories, routines)
    }

    @Throws(JSONException::class)
    private fun requiredNonEmpty(obj: JSONObject, key: String): String {
        val value = obj.getString(key).trim()
        if (value.isEmpty()) throw JSONException("Required field '$key' is empty.")
        return value
    }
}
