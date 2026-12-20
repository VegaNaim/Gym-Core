package com.gymcore.app.models;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.gymcore.app.ui.WorkoutTimerController;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Per-exercise target configuration inside a {@link com.gymcore.app.data.local.RoutineEntity}:
 * target sets count, target repetition count/range (e.g. "8-12" or "10"), and rest duration
 * in seconds (always displayed/edited in {@code mm:ss} via {@link WorkoutTimerController}).
 */
public final class RoutineExerciseConfig {

    public static final int DEFAULT_TARGET_SETS = 3;
    public static final String DEFAULT_TARGET_REPS = "8-12";
    public static final int DEFAULT_REST_SECONDS = 90;

    public static final int MIN_TARGET_SETS = 1;
    public static final int MAX_TARGET_SETS = 20;
    public static final int MIN_REST_SECONDS = 5;
    public static final int MAX_REST_SECONDS = 3600;

    @NonNull
    public final String name;
    public final int targetSets;
    @NonNull
    public final String targetReps;
    public final int restSeconds;
    public final double targetWeightKg;

    public RoutineExerciseConfig(@NonNull String name,
                                 int targetSets,
                                 @Nullable String targetReps,
                                 int restSeconds) {
        this(name, targetSets, targetReps, restSeconds, 0.0);
    }

    public RoutineExerciseConfig(@NonNull String name,
                                 int targetSets,
                                 @Nullable String targetReps,
                                 int restSeconds,
                                 double targetWeightKg) {
        this.name = name.trim();
        this.targetSets = clampSets(targetSets);
        this.targetReps = sanitizeReps(targetReps);
        this.restSeconds = clampRestSeconds(restSeconds);
        this.targetWeightKg = sanitizeWeightKg(targetWeightKg);
    }

    public RoutineExerciseConfig(@NonNull String name) {
        this(name, DEFAULT_TARGET_SETS, DEFAULT_TARGET_REPS, DEFAULT_REST_SECONDS, 0.0);
    }

    public int getSuggestedNumericReps(int fallback) {
        StringBuilder digits = new StringBuilder();
        boolean started = false;
        for (int i = 0; i < targetReps.length(); i++) {
            char ch = targetReps.charAt(i);
            if (Character.isDigit(ch)) {
                digits.append(ch);
                started = true;
            } else if (started) {
                break;
            }
        }
        if (digits.length() == 0) {
            return fallback;
        }
        try {
            int parsed = Integer.parseInt(digits.toString());
            return parsed > 0 ? parsed : fallback;
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    @NonNull
    public String getFormattedRestMmSs() {
        return WorkoutTimerController.formatRestSecondsMmSs(restSeconds);
    }

    public static int clampSets(int sets) {
        return Math.max(MIN_TARGET_SETS, Math.min(MAX_TARGET_SETS, sets));
    }

    public static int clampRestSeconds(int restSeconds) {
        if (restSeconds <= 0) {
            return DEFAULT_REST_SECONDS;
        }
        return Math.max(MIN_REST_SECONDS, Math.min(MAX_REST_SECONDS, restSeconds));
    }

    @NonNull
    public static String sanitizeReps(@Nullable String raw) {
        if (raw == null) {
            return DEFAULT_TARGET_REPS;
        }
        String clean = raw.trim();
        if (clean.isEmpty()) {
            return DEFAULT_TARGET_REPS;
        }
        if (clean.length() > 16) {
            clean = clean.substring(0, 16).trim();
        }
        return clean.isEmpty() ? DEFAULT_TARGET_REPS : clean;
    }

    public static double sanitizeWeightKg(double weightKg) {
        if (!Double.isFinite(weightKg) || weightKg <= 0.0) {
            return 0.0;
        }
        return Math.round(weightKg * 100.0) / 100.0;
    }

    @NonNull
    public static String toJson(@Nullable List<RoutineExerciseConfig> configs) {
        if (configs == null || configs.isEmpty()) {
            return "[]";
        }
        JSONArray array = new JSONArray();
        for (RoutineExerciseConfig config : configs) {
            if (config == null || config.name.isEmpty()) {
                continue;
            }
            JSONObject obj = new JSONObject();
            try {
                obj.put("name", config.name);
                obj.put("sets", config.targetSets);
                obj.put("reps", config.targetReps);
                obj.put("rest", config.restSeconds);
                if (config.targetWeightKg > 0.0) {
                    obj.put("weightKg", config.targetWeightKg);
                }
                array.put(obj);
            } catch (JSONException ignored) {
            }
        }
        return array.toString();
    }

    @NonNull
    public static String toCsvNames(@Nullable List<RoutineExerciseConfig> configs) {
        if (configs == null || configs.isEmpty()) {
            return "";
        }
        List<String> names = new ArrayList<>();
        for (RoutineExerciseConfig config : configs) {
            if (config != null && !config.name.isEmpty()) {
                names.add(config.name);
            }
        }
        return String.join(", ", names);
    }

    @NonNull
    public static List<RoutineExerciseConfig> fromNames(@Nullable List<String> names) {
        List<RoutineExerciseConfig> list = new ArrayList<>();
        if (names == null) {
            return list;
        }
        for (String name : names) {
            if (name != null) {
                String clean = name.trim();
                if (!clean.isEmpty()) {
                    list.add(new RoutineExerciseConfig(clean));
                }
            }
        }
        return list;
    }

    @NonNull
    public static List<RoutineExerciseConfig> fromEntity(@Nullable String exerciseNamesCsv,
                                                         @Nullable String exerciseConfigsJson) {
        List<RoutineExerciseConfig> parsedJson = parseJsonArray(exerciseConfigsJson);
        List<String> csvNames = splitCsvNames(exerciseNamesCsv);

        if (parsedJson.isEmpty()) {
            return fromNames(csvNames);
        }
        if (csvNames.isEmpty()) {
            return parsedJson;
        }
        // If both match in count & names (case-insensitive), return parsedJson directly.
        if (parsedJson.size() == csvNames.size()) {
            boolean allMatch = true;
            for (int i = 0; i < parsedJson.size(); i++) {
                if (!parsedJson.get(i).name.equalsIgnoreCase(csvNames.get(i))) {
                    allMatch = false;
                    break;
                }
            }
            if (allMatch) {
                return parsedJson;
            }
        }

        // Reconcile legacy CSV edits with existing JSON configs by name.
        Map<String, RoutineExerciseConfig> byKey = new HashMap<>();
        for (RoutineExerciseConfig c : parsedJson) {
            byKey.put(c.name.toLowerCase(Locale.US), c);
        }
        List<RoutineExerciseConfig> reconciled = new ArrayList<>(csvNames.size());
        for (String csvName : csvNames) {
            RoutineExerciseConfig existing = byKey.get(csvName.toLowerCase(Locale.US));
            if (existing != null) {
                reconciled.add(new RoutineExerciseConfig(
                        csvName, existing.targetSets, existing.targetReps,
                        existing.restSeconds, existing.targetWeightKg));
            } else {
                reconciled.add(new RoutineExerciseConfig(csvName));
            }
        }
        return reconciled;
    }

    @NonNull
    public static List<RoutineExerciseConfig> parseJsonArray(@Nullable String json) {
        List<RoutineExerciseConfig> list = new ArrayList<>();
        if (json == null || json.trim().isEmpty()) {
            return list;
        }
        try {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.optJSONObject(i);
                if (obj == null) {
                    continue;
                }
                String name = obj.optString("name", "").trim();
                if (name.isEmpty()) {
                    continue;
                }
                int sets = obj.optInt("sets", DEFAULT_TARGET_SETS);
                String reps = obj.optString("reps", DEFAULT_TARGET_REPS);
                int rest = obj.optInt("rest", DEFAULT_REST_SECONDS);
                double weightKg = obj.optDouble("weightKg", 0.0);
                list.add(new RoutineExerciseConfig(name, sets, reps, rest, weightKg));
            }
        } catch (JSONException ignored) {
        }
        return list;
    }

    @NonNull
    private static List<String> splitCsvNames(@Nullable String csv) {
        List<String> names = new ArrayList<>();
        if (csv == null || csv.trim().isEmpty()) {
            return names;
        }
        for (String part : csv.split(",")) {
            String clean = part.trim();
            if (!clean.isEmpty()) {
                names.add(clean);
            }
        }
        return names;
    }
}
