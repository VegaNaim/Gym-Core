package com.gymcore.app.nutrition;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.gymcore.app.data.local.MealLogEntity;
import com.gymcore.app.util.DateTimeFormatHelper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Persists user-created daily meal templates (saved from any day's menu) in user-scoped
 * SharedPreferences so they can be applied to any calendar date in one tap.
 */
public final class WeeklyMealPlanStore {
    private static final String PREFS_PREFIX = "weekly_meal_templates_";
    private static final String KEY_TEMPLATES_JSON = "saved_day_templates_v1";

    private WeeklyMealPlanStore() {
    }

    public static final class TemplateMeal {
        public final String mealType;
        public final String foodName;
        public final double calories;
        public final double proteinGrams;
        public final double carbsGrams;
        public final double fatGrams;
        public final String mealTag;
        public final int hourOfDay;
        public final int minute;

        public TemplateMeal(String mealType, String foodName, double calories,
                            double proteinGrams, double carbsGrams, double fatGrams,
                            String mealTag, int hourOfDay, int minute) {
            this.mealType = mealType;
            this.foodName = foodName;
            this.calories = calories;
            this.proteinGrams = proteinGrams;
            this.carbsGrams = carbsGrams;
            this.fatGrams = fatGrams;
            this.mealTag = mealTag == null ? "" : mealTag;
            this.hourOfDay = hourOfDay;
            this.minute = minute;
        }
    }

    public static final class SavedDayTemplate {
        public final String id;
        public final String name;
        public final long createdAt;
        public final List<TemplateMeal> meals;

        public SavedDayTemplate(String id, String name, long createdAt, List<TemplateMeal> meals) {
            this.id = id;
            this.name = name;
            this.createdAt = createdAt;
            this.meals = Collections.unmodifiableList(new ArrayList<>(meals));
        }

        public double totalCalories() {
            double total = 0;
            for (TemplateMeal m : meals) total += m.calories;
            return total;
        }

        public double totalProtein() {
            double total = 0;
            for (TemplateMeal m : meals) total += m.proteinGrams;
            return total;
        }
    }

    private static SharedPreferences getPrefs(@NonNull Context context) {
        String uid = "default";
        try {
            FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
            if (user != null && user.getUid() != null && !user.getUid().isEmpty()) {
                uid = user.getUid();
            }
        } catch (Throwable ignored) {
        }
        return context.getApplicationContext().getSharedPreferences(
                PREFS_PREFIX + uid, Context.MODE_PRIVATE);
    }

    @NonNull
    public static List<SavedDayTemplate> loadTemplates(@NonNull Context context) {
        String raw = getPrefs(context).getString(KEY_TEMPLATES_JSON, null);
        if (raw == null || raw.trim().isEmpty()) {
            return new ArrayList<>();
        }
        try {
            return parseTemplates(raw);
        } catch (JSONException ignored) {
            return new ArrayList<>();
        }
    }

    public static void saveTemplate(@NonNull Context context, @NonNull SavedDayTemplate template) {
        List<SavedDayTemplate> existing = new ArrayList<>(loadTemplates(context));
        existing.add(0, template);
        persistTemplates(context, existing);
    }

    public static void deleteTemplate(@NonNull Context context, @NonNull String templateId) {
        List<SavedDayTemplate> existing = loadTemplates(context);
        List<SavedDayTemplate> remaining = new ArrayList<>();
        for (SavedDayTemplate item : existing) {
            if (!item.id.equals(templateId)) {
                remaining.add(item);
            }
        }
        persistTemplates(context, remaining);
    }

    private static void persistTemplates(@NonNull Context context,
                                         @NonNull List<SavedDayTemplate> templates) {
        try {
            String json = serializeTemplates(templates);
            getPrefs(context).edit().putString(KEY_TEMPLATES_JSON, json).apply();
        } catch (JSONException ignored) {
        }
    }

    @NonNull
    public static SavedDayTemplate fromMealLogs(@NonNull String name,
                                                @NonNull List<MealLogEntity> dayMeals) {
        List<TemplateMeal> items = new ArrayList<>(dayMeals.size());
        Calendar cal = Calendar.getInstance();
        for (MealLogEntity meal : dayMeals) {
            cal.setTimeInMillis(meal.dateEpochMillis > 0
                    ? meal.dateEpochMillis : System.currentTimeMillis());
            items.add(new TemplateMeal(
                    meal.mealType,
                    meal.foodName,
                    meal.calories,
                    meal.proteinGrams,
                    meal.carbsGrams,
                    meal.fatGrams,
                    meal.mealTag,
                    cal.get(Calendar.HOUR_OF_DAY),
                    cal.get(Calendar.MINUTE)
            ));
        }
        return new SavedDayTemplate(
                UUID.randomUUID().toString(),
                name.trim(),
                System.currentTimeMillis(),
                items
        );
    }

    @NonNull
    public static List<MealLogEntity> toMealEntities(@NonNull SavedDayTemplate template,
                                                     long targetDayEpoch) {
        List<MealLogEntity> result = new ArrayList<>(template.meals.size());
        for (TemplateMeal m : template.meals) {
            MealLogEntity entity = new MealLogEntity();
            entity.mealType = m.mealType;
            entity.foodName = m.foodName;
            entity.calories = m.calories;
            entity.proteinGrams = m.proteinGrams;
            entity.carbsGrams = m.carbsGrams;
            entity.fatGrams = m.fatGrams;
            entity.mealTag = m.mealTag;
            entity.dateEpochMillis = DateTimeFormatHelper.combineDayWithHourMinute(
                    targetDayEpoch, m.hourOfDay, m.minute);
            result.add(entity);
        }
        return result;
    }

    @NonNull
    public static String serializeTemplates(@NonNull List<SavedDayTemplate> templates)
            throws JSONException {
        JSONArray arr = new JSONArray();
        for (SavedDayTemplate tpl : templates) {
            JSONObject obj = new JSONObject();
            obj.put("id", tpl.id);
            obj.put("name", tpl.name);
            obj.put("createdAt", tpl.createdAt);
            JSONArray mealsArr = new JSONArray();
            for (TemplateMeal m : tpl.meals) {
                JSONObject mObj = new JSONObject();
                mObj.put("mealType", m.mealType);
                mObj.put("foodName", m.foodName);
                mObj.put("calories", m.calories);
                mObj.put("proteinGrams", m.proteinGrams);
                mObj.put("carbsGrams", m.carbsGrams);
                mObj.put("fatGrams", m.fatGrams);
                mObj.put("mealTag", m.mealTag);
                mObj.put("hourOfDay", m.hourOfDay);
                mObj.put("minute", m.minute);
                mealsArr.put(mObj);
            }
            obj.put("meals", mealsArr);
            arr.put(obj);
        }
        return arr.toString();
    }

    @NonNull
    public static List<SavedDayTemplate> parseTemplates(@NonNull String rawJson)
            throws JSONException {
        JSONArray arr = new JSONArray(rawJson);
        List<SavedDayTemplate> result = new ArrayList<>(arr.length());
        for (int i = 0; i < arr.length(); i++) {
            JSONObject obj = arr.getJSONObject(i);
            String id = obj.optString("id", UUID.randomUUID().toString());
            String name = obj.optString("name", "").trim();
            if (name.isEmpty()) continue;
            long createdAt = obj.optLong("createdAt", 0L);
            JSONArray mealsArr = obj.optJSONArray("meals");
            List<TemplateMeal> meals = new ArrayList<>();
            if (mealsArr != null) {
                for (int j = 0; j < mealsArr.length(); j++) {
                    JSONObject mObj = mealsArr.getJSONObject(j);
                    meals.add(new TemplateMeal(
                            mObj.optString("mealType", "COMIDA"),
                            mObj.optString("foodName", ""),
                            mObj.optDouble("calories", 0.0),
                            mObj.optDouble("proteinGrams", 0.0),
                            mObj.optDouble("carbsGrams", 0.0),
                            mObj.optDouble("fatGrams", 0.0),
                            mObj.optString("mealTag", ""),
                            mObj.optInt("hourOfDay", 12),
                            mObj.optInt("minute", 0)
                    ));
                }
            }
            result.add(new SavedDayTemplate(id, name, createdAt, meals));
        }
        return result;
    }
}
