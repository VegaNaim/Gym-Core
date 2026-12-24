package com.gymcore.app.util;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.gymcore.app.models.MuscleGroup;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Local persistent store of user-assigned primary and secondary {@link MuscleGroup}s
 * for custom exercises (or user overrides). Pure JSON helpers are 100% JVM-testable and
 * included in BackupManager v5 so custom muscle mappings survive backup &amp; restore.
 */
public final class CustomExerciseMuscleStore {

    private static final String PREFS_NAME = "custom_exercise_muscles_v1";
    private static final String KEY_MAP_JSON = "mappings_json";

    private CustomExerciseMuscleStore() {
    }

    public static final class MuscleAssignment {
        @NonNull
        public final String normalizedKey;
        @NonNull
        public final String displayName;
        @NonNull
        public final MuscleGroup primary;
        @NonNull
        public final List<MuscleGroup> secondary;
        @NonNull
        public final String equipmentKey;
        @NonNull
        public final String notes;

        public MuscleAssignment(@NonNull String normalizedKey,
                                @NonNull String displayName,
                                @NonNull MuscleGroup primary,
                                @Nullable List<MuscleGroup> secondary) {
            this(normalizedKey, displayName, primary, secondary, "", "");
        }

        public MuscleAssignment(@NonNull String normalizedKey,
                                @NonNull String displayName,
                                @NonNull MuscleGroup primary,
                                @Nullable List<MuscleGroup> secondary,
                                @Nullable String equipmentKey,
                                @Nullable String notes) {
            this.normalizedKey = normalizedKey;
            this.displayName = displayName;
            this.primary = primary;
            Set<MuscleGroup> dedup = new LinkedHashSet<>();
            if (secondary != null) {
                for (MuscleGroup g : secondary) {
                    if (g != null && g != primary) {
                        dedup.add(g);
                    }
                }
            }
            this.secondary = Collections.unmodifiableList(new ArrayList<>(dedup));
            this.equipmentKey = equipmentKey == null ? "" : equipmentKey.trim();
            this.notes = notes == null ? "" : notes.trim();
        }
    }

    @NonNull
    public static Map<String, MuscleAssignment> loadAll(@NonNull Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_MAP_JSON, null);
        if (raw == null || raw.trim().isEmpty()) {
            return Collections.emptyMap();
        }
        try {
            return parseJson(raw);
        } catch (JSONException ignored) {
            return Collections.emptyMap();
        }
    }

    @Nullable
    public static MuscleAssignment get(@NonNull Context context, @Nullable String exerciseName) {
        String key = ExerciseCatalogMatcher.normalize(exerciseName);
        if (key.isEmpty()) {
            return null;
        }
        return loadAll(context).get(key);
    }

    public static void save(@NonNull Context context,
                            @NonNull String exerciseName,
                            @NonNull MuscleGroup primary,
                            @Nullable List<MuscleGroup> secondary) {
        save(context, exerciseName, primary, secondary, "", "");
    }

    public static void save(@NonNull Context context,
                            @NonNull String exerciseName,
                            @NonNull MuscleGroup primary,
                            @Nullable List<MuscleGroup> secondary,
                            @Nullable String equipmentKey,
                            @Nullable String notes) {
        String key = ExerciseCatalogMatcher.normalize(exerciseName);
        if (key.isEmpty()) {
            return;
        }
        Map<String, MuscleAssignment> map = new LinkedHashMap<>(loadAll(context));
        map.put(key, new MuscleAssignment(
                key, exerciseName.trim(), primary, secondary, equipmentKey, notes));
        persistAll(context, map);
    }

    public static void mergeAll(@NonNull Context context,
                                @Nullable Map<String, MuscleAssignment> incoming) {
        if (incoming == null || incoming.isEmpty()) {
            return;
        }
        Map<String, MuscleAssignment> current = new LinkedHashMap<>(loadAll(context));
        current.putAll(incoming);
        persistAll(context, current);
    }

    public static void persistAll(@NonNull Context context,
                                  @NonNull Map<String, MuscleAssignment> map) {
        try {
            String json = toJson(map);
            context.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_MAP_JSON, json)
                    .apply();
        } catch (JSONException ignored) {
        }
    }

    @NonNull
    public static String toJson(@NonNull Map<String, MuscleAssignment> map) throws JSONException {
        JSONObject root = new JSONObject();
        for (Map.Entry<String, MuscleAssignment> entry : map.entrySet()) {
            MuscleAssignment a = entry.getValue();
            if (a == null) continue;
            JSONObject obj = new JSONObject();
            obj.put("displayName", a.displayName);
            obj.put("primary", a.primary.key);
            JSONArray sec = new JSONArray();
            for (MuscleGroup g : a.secondary) {
                sec.put(g.key);
            }
            obj.put("secondary", sec);
            if (!a.equipmentKey.isEmpty()) {
                obj.put("equipment", a.equipmentKey);
            }
            if (!a.notes.isEmpty()) {
                obj.put("notes", a.notes);
            }
            root.put(entry.getKey(), obj);
        }
        return root.toString();
    }

    @NonNull
    public static Map<String, MuscleAssignment> parseJson(@Nullable String raw) throws JSONException {
        if (raw == null || raw.trim().isEmpty()) {
            return Collections.emptyMap();
        }
        JSONObject root = new JSONObject(raw);
        Map<String, MuscleAssignment> out = new LinkedHashMap<>();
        Iterator<String> keys = root.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            JSONObject obj = root.optJSONObject(key);
            if (obj == null) continue;
            MuscleGroup primary = MuscleGroup.fromKey(obj.optString("primary", ""));
            if (primary == null) continue;
            String displayName = obj.optString("displayName", key).trim();
            List<MuscleGroup> secondary = new ArrayList<>();
            JSONArray secArr = obj.optJSONArray("secondary");
            if (secArr != null) {
                for (int i = 0; i < secArr.length(); i++) {
                    MuscleGroup g = MuscleGroup.fromKey(secArr.optString(i, ""));
                    if (g != null && g != primary) {
                        secondary.add(g);
                    }
                }
            }
            String equipmentKey = obj.optString("equipment", "").trim();
            String notes = obj.optString("notes", "").trim();
            String normKey = ExerciseCatalogMatcher.normalize(key);
            if (!normKey.isEmpty()) {
                out.put(normKey, new MuscleAssignment(
                        normKey, displayName, primary, secondary, equipmentKey, notes));
            }
        }
        return out;
    }
}
