package com.gymcore.app.nutrition

import android.content.Context
import android.content.SharedPreferences
import com.google.firebase.auth.FirebaseAuth
import com.gymcore.app.data.local.MealLogEntity
import com.gymcore.app.util.DateTimeFormatHelper
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.Calendar
import java.util.Collections
import java.util.UUID

/**
 * Persists user-created daily meal templates (saved from any day's menu) in user-scoped
 * SharedPreferences so they can be applied to any calendar date in one tap.
 */
object WeeklyMealPlanStore {
    private const val PREFS_PREFIX = "weekly_meal_templates_"
    private const val KEY_TEMPLATES_JSON = "saved_day_templates_v1"

    class TemplateMeal(
        @JvmField val mealType: String,
        @JvmField val foodName: String,
        @JvmField val calories: Double,
        @JvmField val proteinGrams: Double,
        @JvmField val carbsGrams: Double,
        @JvmField val fatGrams: Double,
        mealTag: String?,
        @JvmField val hourOfDay: Int,
        @JvmField val minute: Int
    ) {
        @JvmField
        val mealTag: String = mealTag ?: ""
    }

    class SavedDayTemplate(
        @JvmField val id: String,
        @JvmField val name: String,
        @JvmField val createdAt: Long,
        meals: List<TemplateMeal>
    ) {
        @JvmField
        val meals: List<TemplateMeal> = Collections.unmodifiableList(ArrayList(meals))

        fun totalCalories(): Double = meals.sumOf { it.calories }

        fun totalProtein(): Double = meals.sumOf { it.proteinGrams }
    }

    private fun getPrefs(context: Context): SharedPreferences {
        var uid = "default"
        try {
            val user = FirebaseAuth.getInstance().currentUser
            if (user != null && !user.uid.isEmpty()) {
                uid = user.uid
            }
        } catch (_: Throwable) {
        }
        return context.applicationContext.getSharedPreferences(
            PREFS_PREFIX + uid,
            Context.MODE_PRIVATE
        )
    }

    @JvmStatic
    fun loadTemplates(context: Context): List<SavedDayTemplate> {
        val raw = getPrefs(context).getString(KEY_TEMPLATES_JSON, null)
        if (raw.isNullOrBlank()) {
            return ArrayList()
        }
        return try {
            parseTemplates(raw)
        } catch (_: JSONException) {
            ArrayList()
        }
    }

    @JvmStatic
    fun saveTemplate(context: Context, template: SavedDayTemplate) {
        val existing = ArrayList(loadTemplates(context))
        existing.add(0, template)
        persistTemplates(context, existing)
    }

    @JvmStatic
    fun deleteTemplate(context: Context, templateId: String) {
        val remaining = loadTemplates(context).filterNot { it.id == templateId }
        persistTemplates(context, remaining)
    }

    private fun persistTemplates(context: Context, templates: List<SavedDayTemplate>) {
        try {
            val json = serializeTemplates(templates)
            getPrefs(context).edit().putString(KEY_TEMPLATES_JSON, json).apply()
        } catch (_: JSONException) {
        }
    }

    @JvmStatic
    fun fromMealLogs(name: String, dayMeals: List<MealLogEntity>): SavedDayTemplate {
        val items = ArrayList<TemplateMeal>(dayMeals.size)
        val cal = Calendar.getInstance()
        for (meal in dayMeals) {
            cal.timeInMillis = if (meal.dateEpochMillis > 0) {
                meal.dateEpochMillis
            } else {
                System.currentTimeMillis()
            }
            items.add(
                TemplateMeal(
                    mealType = meal.mealType,
                    foodName = meal.foodName,
                    calories = meal.calories,
                    proteinGrams = meal.proteinGrams,
                    carbsGrams = meal.carbsGrams,
                    fatGrams = meal.fatGrams,
                    mealTag = meal.mealTag,
                    hourOfDay = cal.get(Calendar.HOUR_OF_DAY),
                    minute = cal.get(Calendar.MINUTE)
                )
            )
        }
        return SavedDayTemplate(
            id = UUID.randomUUID().toString(),
            name = name.trim(),
            createdAt = System.currentTimeMillis(),
            meals = items
        )
    }

    @JvmStatic
    fun toMealEntities(template: SavedDayTemplate, targetDayEpoch: Long): List<MealLogEntity> {
        val result = ArrayList<MealLogEntity>(template.meals.size)
        for (m in template.meals) {
            val entity = MealLogEntity()
            entity.mealType = m.mealType
            entity.foodName = m.foodName
            entity.calories = m.calories
            entity.proteinGrams = m.proteinGrams
            entity.carbsGrams = m.carbsGrams
            entity.fatGrams = m.fatGrams
            entity.mealTag = m.mealTag
            entity.dateEpochMillis = DateTimeFormatHelper.combineDayWithHourMinute(
                targetDayEpoch,
                m.hourOfDay,
                m.minute
            )
            result.add(entity)
        }
        return result
    }

    @JvmStatic
    @Throws(JSONException::class)
    fun serializeTemplates(templates: List<SavedDayTemplate>): String {
        val arr = JSONArray()
        for (tpl in templates) {
            val obj = JSONObject()
            obj.put("id", tpl.id)
            obj.put("name", tpl.name)
            obj.put("createdAt", tpl.createdAt)
            val mealsArr = JSONArray()
            for (m in tpl.meals) {
                val mObj = JSONObject()
                mObj.put("mealType", m.mealType)
                mObj.put("foodName", m.foodName)
                mObj.put("calories", m.calories)
                mObj.put("proteinGrams", m.proteinGrams)
                mObj.put("carbsGrams", m.carbsGrams)
                mObj.put("fatGrams", m.fatGrams)
                mObj.put("mealTag", m.mealTag)
                mObj.put("hourOfDay", m.hourOfDay)
                mObj.put("minute", m.minute)
                mealsArr.put(mObj)
            }
            obj.put("meals", mealsArr)
            arr.put(obj)
        }
        return arr.toString()
    }

    @JvmStatic
    @Throws(JSONException::class)
    fun parseTemplates(rawJson: String): List<SavedDayTemplate> {
        val arr = JSONArray(rawJson)
        val result = ArrayList<SavedDayTemplate>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val id = obj.optString("id", UUID.randomUUID().toString())
            val name = obj.optString("name", "").trim()
            if (name.isEmpty()) continue
            val createdAt = obj.optLong("createdAt", 0L)
            val mealsArr = obj.optJSONArray("meals")
            val meals = ArrayList<TemplateMeal>()
            if (mealsArr != null) {
                for (j in 0 until mealsArr.length()) {
                    val mObj = mealsArr.getJSONObject(j)
                    meals.add(
                        TemplateMeal(
                            mealType = mObj.optString("mealType", "COMIDA"),
                            foodName = mObj.optString("foodName", ""),
                            calories = mObj.optDouble("calories", 0.0),
                            proteinGrams = mObj.optDouble("proteinGrams", 0.0),
                            carbsGrams = mObj.optDouble("carbsGrams", 0.0),
                            fatGrams = mObj.optDouble("fatGrams", 0.0),
                            mealTag = mObj.optString("mealTag", ""),
                            hourOfDay = mObj.optInt("hourOfDay", 12),
                            minute = mObj.optInt("minute", 0)
                        )
                    )
                }
            }
            result.add(SavedDayTemplate(id, name, createdAt, meals))
        }
        return result
    }
}
