package com.gymcore.app.util;

import android.content.Context;

import com.gymcore.app.models.PresetRoutine;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class PresetRoutineLoader {
    public static final String ASSET_FILE_NAME = "preset_routines.json";

    private PresetRoutineLoader() {
    }

    public static PresetRoutine.Catalog loadFromAssets(Context context) throws IOException, JSONException {
        try (InputStream stream = context.getAssets().open(ASSET_FILE_NAME);
             BufferedReader reader = new BufferedReader(
                     new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            StringBuilder builder = new StringBuilder();
            char[] buffer = new char[4096];
            int count;
            while ((count = reader.read(buffer)) != -1) {
                builder.append(buffer, 0, count);
            }
            return parseJson(builder.toString());
        }
    }

    public static PresetRoutine.Catalog parseJson(String rawJson) throws JSONException {
        JSONObject root = new JSONObject(rawJson);

        List<PresetRoutine.PresetCategory> categories = new ArrayList<>();
        Map<String, PresetRoutine.PresetCategory> categoriesById = new HashMap<>();
        JSONArray categoriesArray = root.getJSONArray("categories");
        for (int i = 0; i < categoriesArray.length(); i++) {
            JSONObject catObj = categoriesArray.getJSONObject(i);
            String id = requiredNonEmpty(catObj, "id");
            JSONObject nameObj = catObj.getJSONObject("name");
            PresetRoutine.PresetCategory category = new PresetRoutine.PresetCategory(
                    id,
                    requiredNonEmpty(nameObj, "es"),
                    requiredNonEmpty(nameObj, "en")
            );
            categories.add(category);
            categoriesById.put(id, category);
        }

        List<PresetRoutine> routines = new ArrayList<>();
        JSONArray routinesArray = root.getJSONArray("routines");
        for (int i = 0; i < routinesArray.length(); i++) {
            JSONObject item = routinesArray.getJSONObject(i);
            String id = requiredNonEmpty(item, "id");
            String categoryId = requiredNonEmpty(item, "categoryId");
            PresetRoutine.PresetCategory category = categoriesById.get(categoryId);
            String categoryEs = category != null ? category.nameEs : categoryId;
            String categoryEn = category != null ? category.nameEn : categoryId;

            JSONObject nameObj = item.getJSONObject("name");
            JSONObject descObj = item.getJSONObject("description");
            String level = requiredNonEmpty(item, "level");
            int daysPerWeek = item.getInt("daysPerWeek");

            JSONArray exercisesArray = item.getJSONArray("exercises");
            List<PresetRoutine.PresetExercise> exercises = new ArrayList<>();
            for (int j = 0; j < exercisesArray.length(); j++) {
                JSONObject exObj = exercisesArray.getJSONObject(j);
                JSONObject exName = exObj.getJSONObject("name");
                exercises.add(new PresetRoutine.PresetExercise(
                        requiredNonEmpty(exName, "es"),
                        requiredNonEmpty(exName, "en"),
                        requiredNonEmpty(exObj, "sets"),
                        exObj.getInt("restSeconds")
                ));
            }

            routines.add(new PresetRoutine(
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
            ));
        }

        return new PresetRoutine.Catalog(categories, routines);
    }

    private static String requiredNonEmpty(JSONObject obj, String key) throws JSONException {
        String value = obj.getString(key).trim();
        if (value.isEmpty()) {
            throw new JSONException("Required field '" + key + "' is empty.");
        }
        return value;
    }
}
