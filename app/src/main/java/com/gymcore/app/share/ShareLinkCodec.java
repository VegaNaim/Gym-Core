package com.gymcore.app.share;

import com.gymcore.app.data.local.RoutineEntity;
import com.gymcore.app.models.RoutineExerciseConfig;
import com.gymcore.app.ui.WorkoutTimerController;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Pure-Java codec for compact, URL-safe interactive Gym Core share links.
 * Encodes routines, personal records, daily nutrition plans, and analytics summaries
 * using UTF-8 JSON + GZIP + RFC 4648 Base64URL (no padding), compatible with API 24+.
 */
public final class ShareLinkCodec {

    public static final int SCHEMA_VERSION = 1;
    public static final String WEB_LINK_PREFIX = "https://gymcore.app/s?d=";
    public static final String APP_LINK_PREFIX = "gymcore://share?d=";
    private static final int MAX_DECOMPRESSED_BYTES = 256 * 1024;

    private static final Pattern LINK_PARAM_PATTERN = Pattern.compile(
            "(?:https?://(?:www\\.)?gymcore\\.app/s|gymcore://share)\\?(?:[^\\s]*&)?d=([A-Za-z0-9_-]+)",
            Pattern.CASE_INSENSITIVE
    );

    private static final char[] BASE64_URL_ALPHABET =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_".toCharArray();
    private static final int[] BASE64_URL_DECODE = new int[128];

    static {
        Arrays.fill(BASE64_URL_DECODE, -1);
        for (int i = 0; i < BASE64_URL_ALPHABET.length; i++) {
            BASE64_URL_DECODE[BASE64_URL_ALPHABET[i]] = i;
        }
        // Also tolerate standard Base64 chars '+' and '/' if modified by messengers
        BASE64_URL_DECODE['+'] = 62;
        BASE64_URL_DECODE['/'] = 63;
    }

    private ShareLinkCodec() {
    }

    public enum PayloadType {
        ROUTINE,
        PR,
        NUTRITION,
        ANALYTICS;

        public static PayloadType fromString(String raw) {
            if (raw == null) {
                throw new IllegalArgumentException("Missing payload type.");
            }
            for (PayloadType type : values()) {
                if (type.name().equalsIgnoreCase(raw.trim())) {
                    return type;
                }
            }
            throw new IllegalArgumentException("Unsupported payload type: " + raw);
        }
    }

    public static String encodeToToken(SharePayload payload) {
        if (payload == null) {
            throw new IllegalArgumentException("Payload must not be null.");
        }
        try {
            String json = serializePayload(payload).toString();
            byte[] compressed = gzipCompress(json.getBytes(StandardCharsets.UTF_8));
            return encodeBase64Url(compressed);
        } catch (JSONException | IOException exception) {
            throw new IllegalArgumentException("Failed to encode share payload.", exception);
        }
    }

    public static String buildWebUrl(SharePayload payload) {
        return WEB_LINK_PREFIX + encodeToToken(payload);
    }

    public static String buildAppUrl(SharePayload payload) {
        return APP_LINK_PREFIX + encodeToToken(payload);
    }

    public static String extractPayloadToken(String rawTextOrUrl) {
        if (rawTextOrUrl == null) {
            return null;
        }
        String trimmed = rawTextOrUrl.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        Matcher matcher = LINK_PARAM_PATTERN.matcher(trimmed);
        if (matcher.find()) {
            return matcher.group(1);
        }
        // Accept raw token pasted directly
        if (trimmed.matches("^[A-Za-z0-9_-]{12,}$")) {
            return trimmed;
        }
        return null;
    }

    public static SharePayload decodeFromTextOrUrl(String rawTextOrUrl) {
        String token = extractPayloadToken(rawTextOrUrl);
        if (token == null || token.isEmpty()) {
            throw new IllegalArgumentException("No valid Gym Core share link found.");
        }
        return decodeFromToken(token);
    }

    public static SharePayload decodeFromToken(String token) {
        if (token == null || token.trim().isEmpty()) {
            throw new IllegalArgumentException("Empty share token.");
        }
        try {
            byte[] compressed = decodeBase64Url(token.trim());
            byte[] rawBytes = gzipDecompress(compressed);
            String json = new String(rawBytes, StandardCharsets.UTF_8);
            return deserializePayload(new JSONObject(json));
        } catch (IllegalArgumentException exception) {
            throw exception;
        } catch (JSONException | IOException exception) {
            throw new IllegalArgumentException("Invalid or corrupted Gym Core share link.", exception);
        }
    }

    public static String buildReadableShareMessage(SharePayload payload, boolean english) {
        String webUrl = buildWebUrl(payload);
        String appUrl = buildAppUrl(payload);
        StringBuilder sb = new StringBuilder();

        switch (payload.type) {
            case ROUTINE:
                sb.append(english ? "🏋️ Gym Core Routine: " : "🏋️ Rutina Gym Core: ")
                        .append(payload.title).append("\n");
                for (int i = 0; i < payload.exercises.size(); i++) {
                    SharedExercise ex = payload.exercises.get(i);
                    sb.append(i + 1).append(". ").append(ex.name)
                            .append(" (").append(ex.suggestedSets)
                            .append(" × ").append(ex.targetReps)
                            .append(" · ").append(WorkoutTimerController.formatRestSecondsMmSs(ex.restSeconds))
                            .append(")\n");
                }
                break;

            case PR:
                String unitLabel = "LB".equalsIgnoreCase(payload.unit) ? "lb" : "kg";
                double displayW = convertForUnit(payload.weightKg, unitLabel);
                double display1RM = convertForUnit(payload.estimated1RMKg, unitLabel);
                sb.append(english ? "🏆 New Gym Core Personal Record!\n" : "🏆 ¡Nuevo Récord Personal en Gym Core!\n");
                sb.append(payload.title).append(": ")
                        .append(formatNum(displayW)).append(" ").append(unitLabel)
                        .append(" × ").append(payload.reps).append(english ? " reps\n" : " reps\n");
                sb.append(english ? "Estimated 1RM: " : "1RM estimado: ")
                        .append(formatNum(display1RM)).append(" ").append(unitLabel);
                if (!payload.dateLabel.isEmpty()) {
                    sb.append(" · ").append(payload.dateLabel);
                }
                sb.append("\n");
                break;

            case NUTRITION:
                sb.append(english ? "🥗 Gym Core Nutrition Plan" : "🥗 Plan de alimentación Gym Core");
                if (!payload.dateLabel.isEmpty()) {
                    sb.append(" (").append(payload.dateLabel).append(")");
                }
                sb.append("\n");
                sb.append(String.format(Locale.US, "%.0f kcal · P: %.1fg · C: %.1fg · %s: %.1fg\n",
                        payload.totalCalories, payload.totalProtein, payload.totalCarbs,
                        english ? "F" : "G", payload.totalFat));
                int maxMeals = Math.min(payload.meals.size(), 6);
                for (int i = 0; i < maxMeals; i++) {
                    SharedMeal meal = payload.meals.get(i);
                    sb.append("• ").append(meal.foodName)
                            .append(" (").append(Math.round(meal.calories)).append(" kcal)\n");
                }
                break;

            case ANALYTICS:
                String volUnit = "LB".equalsIgnoreCase(payload.unit) ? "lb" : "kg";
                double displayVol = convertForUnit(payload.totalVolumeKg, volUnit);
                sb.append(english ? "📊 Gym Core Progress Summary (" : "📊 Resumen de Analítica Gym Core (")
                        .append(payload.periodLabel).append(")\n");
                sb.append(english ? "Sessions: " : "Sesiones: ").append(payload.sessionsCompleted)
                        .append(" · ").append(english ? "Total volume: " : "Volumen total: ")
                        .append(String.format(Locale.US, "%.0f %s\n", displayVol, volUnit));
                int topN = Math.min(payload.analyticsExercises.size(), 5);
                for (int i = 0; i < topN; i++) {
                    SharedExerciseSummary ex = payload.analyticsExercises.get(i);
                    double maxW = convertForUnit(ex.maxWeightKg, volUnit);
                    sb.append("• ").append(ex.exerciseName)
                            .append(" — ").append(formatNum(maxW)).append(" ").append(volUnit).append("\n");
                }
                break;
        }

        sb.append("\n")
                .append(english ? "Open in Gym Core:\n" : "Abrir en Gym Core:\n")
                .append(webUrl).append("\n")
                .append(english ? "Direct app link: " : "Enlace directo: ")
                .append(appUrl);
        return sb.toString();
    }

    private static JSONObject serializePayload(SharePayload p) throws JSONException {
        JSONObject root = new JSONObject();
        root.put("v", SCHEMA_VERSION);
        root.put("t", p.type.name());
        if (!p.title.isEmpty()) root.put("n", p.title);
        if (!p.notes.isEmpty()) root.put("nt", p.notes);
        if (!p.dateLabel.isEmpty()) root.put("dt", p.dateLabel);
        if (!p.unit.isEmpty()) root.put("u", p.unit);

        switch (p.type) {
            case ROUTINE: {
                JSONArray arr = new JSONArray();
                for (SharedExercise ex : p.exercises) {
                    JSONObject obj = new JSONObject();
                    obj.put("n", ex.name);
                    obj.put("s", ex.suggestedSets);
                    obj.put("rp", ex.targetReps);
                    obj.put("r", ex.restSeconds);
                    if (ex.targetWeightKg > 0.0) {
                        obj.put("w", Math.round(ex.targetWeightKg * 100.0) / 100.0);
                    }
                    arr.put(obj);
                }
                root.put("ex", arr);
                break;
            }
            case PR: {
                root.put("w", round1(p.weightKg));
                root.put("rp", p.reps);
                root.put("rm", round1(p.estimated1RMKg));
                break;
            }
            case NUTRITION: {
                root.put("kc", round1(p.totalCalories));
                root.put("pr", round1(p.totalProtein));
                root.put("cb", round1(p.totalCarbs));
                root.put("ft", round1(p.totalFat));
                JSONArray arr = new JSONArray();
                for (SharedMeal m : p.meals) {
                    JSONObject obj = new JSONObject();
                    obj.put("mt", m.mealType);
                    obj.put("n", m.foodName);
                    obj.put("kc", round1(m.calories));
                    obj.put("pr", round1(m.proteinGrams));
                    obj.put("cb", round1(m.carbsGrams));
                    obj.put("ft", round1(m.fatGrams));
                    arr.put(obj);
                }
                root.put("ml", arr);
                break;
            }
            case ANALYTICS: {
                root.put("pd", p.periodLabel);
                root.put("sc", p.sessionsCompleted);
                root.put("tv", round1(p.totalVolumeKg));
                JSONArray arr = new JSONArray();
                for (SharedExerciseSummary ex : p.analyticsExercises) {
                    JSONObject obj = new JSONObject();
                    obj.put("n", ex.exerciseName);
                    obj.put("mw", round1(ex.maxWeightKg));
                    obj.put("rm", round1(ex.estimated1RMKg));
                    obj.put("st", ex.latestSetsCount);
                    if (!ex.latestDate.isEmpty()) obj.put("dt", ex.latestDate);
                    arr.put(obj);
                }
                root.put("ax", arr);
                break;
            }
        }
        return root;
    }

    private static SharePayload deserializePayload(JSONObject root) throws JSONException {
        int version = root.optInt("v", 0);
        if (version <= 0 || version > SCHEMA_VERSION) {
            throw new IllegalArgumentException("Unsupported share link version: " + version);
        }
        PayloadType type = PayloadType.fromString(root.optString("t", ""));
        String title = root.optString("n", "").trim();
        String notes = root.optString("nt", "").trim();
        String dateLabel = root.optString("dt", "").trim();
        String unit = root.optString("u", "KG").trim();

        switch (type) {
            case ROUTINE: {
                if (title.isEmpty()) {
                    throw new IllegalArgumentException("Shared routine has no name.");
                }
                List<SharedExercise> exercises = new ArrayList<>();
                JSONArray arr = root.optJSONArray("ex");
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject obj = arr.optJSONObject(i);
                        if (obj == null) continue;
                        String exName = obj.optString("n", "").trim();
                        if (exName.isEmpty()) continue;
                        int sets = Math.max(1, obj.optInt("s", 3));
                        String targetReps = obj.optString("rp", RoutineExerciseConfig.DEFAULT_TARGET_REPS);
                        int rest = Math.max(5, obj.optInt("r", 90));
                        double weightKg = obj.optDouble("w", 0.0);
                        exercises.add(new SharedExercise(exName, sets, targetReps, rest, weightKg));
                    }
                }
                return SharePayload.forRoutine(title, notes, exercises);
            }
            case PR: {
                if (title.isEmpty()) {
                    throw new IllegalArgumentException("Shared PR has no exercise name.");
                }
                double w = Math.max(0.0, root.optDouble("w", 0.0));
                int reps = Math.max(1, root.optInt("rp", 1));
                double rm = Math.max(0.0, root.optDouble("rm", w));
                return SharePayload.forPr(title, w, reps, rm, unit, dateLabel);
            }
            case NUTRITION: {
                double kc = Math.max(0.0, root.optDouble("kc", 0.0));
                double pr = Math.max(0.0, root.optDouble("pr", 0.0));
                double cb = Math.max(0.0, root.optDouble("cb", 0.0));
                double ft = Math.max(0.0, root.optDouble("ft", 0.0));
                List<SharedMeal> meals = new ArrayList<>();
                JSONArray arr = root.optJSONArray("ml");
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject obj = arr.optJSONObject(i);
                        if (obj == null) continue;
                        String foodName = obj.optString("n", "").trim();
                        if (foodName.isEmpty()) continue;
                        meals.add(new SharedMeal(
                                obj.optString("mt", "COMIDA").trim(),
                                foodName,
                                Math.max(0.0, obj.optDouble("kc", 0.0)),
                                Math.max(0.0, obj.optDouble("pr", 0.0)),
                                Math.max(0.0, obj.optDouble("cb", 0.0)),
                                Math.max(0.0, obj.optDouble("ft", 0.0))
                        ));
                    }
                }
                return SharePayload.forNutrition(dateLabel, kc, pr, cb, ft, meals);
            }
            case ANALYTICS: {
                String period = root.optString("pd", "WEEK").trim();
                int sessions = Math.max(0, root.optInt("sc", 0));
                double vol = Math.max(0.0, root.optDouble("tv", 0.0));
                List<SharedExerciseSummary> list = new ArrayList<>();
                JSONArray arr = root.optJSONArray("ax");
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject obj = arr.optJSONObject(i);
                        if (obj == null) continue;
                        String exName = obj.optString("n", "").trim();
                        if (exName.isEmpty()) continue;
                        list.add(new SharedExerciseSummary(
                                exName,
                                Math.max(0.0, obj.optDouble("mw", 0.0)),
                                Math.max(0.0, obj.optDouble("rm", 0.0)),
                                Math.max(0, obj.optInt("st", 0)),
                                obj.optString("dt", "").trim()
                        ));
                    }
                }
                return SharePayload.forAnalytics(period, sessions, vol, unit, list);
            }
            default:
                throw new IllegalArgumentException("Unsupported payload type.");
        }
    }

    private static byte[] gzipCompress(byte[] raw) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(baos)) {
            gzip.write(raw);
        }
        return baos.toByteArray();
    }

    private static byte[] gzipDecompress(byte[] compressed) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(compressed))) {
            byte[] buffer = new byte[2048];
            int read;
            int total = 0;
            while ((read = gzip.read(buffer)) != -1) {
                total += read;
                if (total > MAX_DECOMPRESSED_BYTES) {
                    throw new IllegalArgumentException("Share payload exceeds maximum allowed size.");
                }
                baos.write(buffer, 0, read);
            }
        }
        return baos.toByteArray();
    }

    static String encodeBase64Url(byte[] data) {
        StringBuilder sb = new StringBuilder(((data.length + 2) / 3) * 4);
        int i = 0;
        while (i < data.length) {
            int b0 = data[i++] & 0xFF;
            boolean hasB1 = i < data.length;
            int b1 = hasB1 ? (data[i++] & 0xFF) : 0;
            boolean hasB2 = i < data.length;
            int b2 = hasB2 ? (data[i++] & 0xFF) : 0;

            sb.append(BASE64_URL_ALPHABET[b0 >>> 2]);
            sb.append(BASE64_URL_ALPHABET[((b0 & 0x03) << 4) | (b1 >>> 4)]);
            if (hasB1) {
                sb.append(BASE64_URL_ALPHABET[((b1 & 0x0F) << 2) | (b2 >>> 6)]);
            }
            if (hasB2) {
                sb.append(BASE64_URL_ALPHABET[b2 & 0x3F]);
            }
        }
        return sb.toString();
    }

    static byte[] decodeBase64Url(String encoded) {
        String clean = encoded.replace("=", "").replaceAll("\\s+", "");
        int len = clean.length();
        if (len == 0 || (len % 4) == 1) {
            throw new IllegalArgumentException("Malformed Base64URL share token.");
        }
        int outLen = (len * 3) / 4;
        byte[] out = new byte[outLen];
        int outPos = 0;
        int i = 0;
        while (i < len) {
            int c0 = decodeChar(clean.charAt(i++));
            int c1 = decodeChar(clean.charAt(i++));
            out[outPos++] = (byte) ((c0 << 2) | (c1 >>> 4));
            if (i < len) {
                int c2 = decodeChar(clean.charAt(i++));
                out[outPos++] = (byte) (((c1 & 0x0F) << 4) | (c2 >>> 2));
                if (i < len) {
                    int c3 = decodeChar(clean.charAt(i++));
                    out[outPos++] = (byte) (((c2 & 0x03) << 6) | c3);
                }
            }
        }
        return out;
    }

    private static int decodeChar(char ch) {
        if (ch >= 128 || BASE64_URL_DECODE[ch] < 0) {
            throw new IllegalArgumentException("Invalid character in share token.");
        }
        return BASE64_URL_DECODE[ch];
    }

    private static double convertForUnit(double kg, String unit) {
        return "lb".equalsIgnoreCase(unit) ? kg * 2.2046226218 : kg;
    }

    private static String formatNum(double value) {
        return String.format(Locale.US, "%.1f", value);
    }

    private static double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    public static final class SharedExercise {
        public final String name;
        public final int suggestedSets;
        public final String targetReps;
        public final int restSeconds;
        public final double targetWeightKg;

        public SharedExercise(String name, int suggestedSets, int restSeconds) {
            this(name, suggestedSets, RoutineExerciseConfig.DEFAULT_TARGET_REPS, restSeconds, 0.0);
        }

        public SharedExercise(String name, int suggestedSets, String targetReps, int restSeconds) {
            this(name, suggestedSets, targetReps, restSeconds, 0.0);
        }

        public SharedExercise(String name, int suggestedSets, String targetReps,
                              int restSeconds, double targetWeightKg) {
            this.name = name == null ? "" : name.trim();
            this.suggestedSets = RoutineExerciseConfig.clampSets(suggestedSets);
            this.targetReps = RoutineExerciseConfig.sanitizeReps(targetReps);
            this.restSeconds = RoutineExerciseConfig.clampRestSeconds(restSeconds);
            this.targetWeightKg = RoutineExerciseConfig.sanitizeWeightKg(targetWeightKg);
        }
    }

    public static final class SharedMeal {
        public final String mealType;
        public final String foodName;
        public final double calories;
        public final double proteinGrams;
        public final double carbsGrams;
        public final double fatGrams;

        public SharedMeal(String mealType, String foodName, double calories,
                          double proteinGrams, double carbsGrams, double fatGrams) {
            this.mealType = mealType == null || mealType.trim().isEmpty() ? "COMIDA" : mealType.trim();
            this.foodName = foodName == null ? "" : foodName.trim();
            this.calories = Math.max(0.0, calories);
            this.proteinGrams = Math.max(0.0, proteinGrams);
            this.carbsGrams = Math.max(0.0, carbsGrams);
            this.fatGrams = Math.max(0.0, fatGrams);
        }
    }

    public static final class SharedExerciseSummary {
        public final String exerciseName;
        public final double maxWeightKg;
        public final double estimated1RMKg;
        public final int latestSetsCount;
        public final String latestDate;

        public SharedExerciseSummary(String exerciseName, double maxWeightKg, double estimated1RMKg,
                                     int latestSetsCount, String latestDate) {
            this.exerciseName = exerciseName == null ? "" : exerciseName.trim();
            this.maxWeightKg = Math.max(0.0, maxWeightKg);
            this.estimated1RMKg = Math.max(0.0, estimated1RMKg);
            this.latestSetsCount = Math.max(0, latestSetsCount);
            this.latestDate = latestDate == null ? "" : latestDate.trim();
        }
    }

    public static final class SharePayload {
        public final PayloadType type;
        public final String title;
        public final String notes;
        public final String dateLabel;
        public final String unit;
        public final List<SharedExercise> exercises;
        public final double weightKg;
        public final int reps;
        public final double estimated1RMKg;
        public final double totalCalories;
        public final double totalProtein;
        public final double totalCarbs;
        public final double totalFat;
        public final List<SharedMeal> meals;
        public final String periodLabel;
        public final int sessionsCompleted;
        public final double totalVolumeKg;
        public final List<SharedExerciseSummary> analyticsExercises;

        private SharePayload(
                PayloadType type, String title, String notes, String dateLabel, String unit,
                List<SharedExercise> exercises, double weightKg, int reps, double estimated1RMKg,
                double totalCalories, double totalProtein, double totalCarbs, double totalFat,
                List<SharedMeal> meals, String periodLabel, int sessionsCompleted,
                double totalVolumeKg, List<SharedExerciseSummary> analyticsExercises
        ) {
            this.type = type;
            this.title = title == null ? "" : title;
            this.notes = notes == null ? "" : notes;
            this.dateLabel = dateLabel == null ? "" : dateLabel;
            this.unit = unit == null ? "KG" : unit;
            this.exercises = Collections.unmodifiableList(new ArrayList<>(exercises));
            this.weightKg = weightKg;
            this.reps = reps;
            this.estimated1RMKg = estimated1RMKg;
            this.totalCalories = totalCalories;
            this.totalProtein = totalProtein;
            this.totalCarbs = totalCarbs;
            this.totalFat = totalFat;
            this.meals = Collections.unmodifiableList(new ArrayList<>(meals));
            this.periodLabel = periodLabel == null ? "" : periodLabel;
            this.sessionsCompleted = sessionsCompleted;
            this.totalVolumeKg = totalVolumeKg;
            this.analyticsExercises = Collections.unmodifiableList(new ArrayList<>(analyticsExercises));
        }

        public static SharePayload forRoutine(String name, String notes, List<SharedExercise> exercises) {
            return new SharePayload(PayloadType.ROUTINE, name, notes, "", "KG",
                    exercises == null ? Collections.emptyList() : exercises,
                    0, 0, 0, 0, 0, 0, 0, Collections.emptyList(),
                    "", 0, 0, Collections.emptyList());
        }

        public static SharePayload fromRoutineEntity(RoutineEntity entity) {
            if (entity == null) {
                return forRoutine("", "", Collections.emptyList());
            }
            List<RoutineExerciseConfig> configs = RoutineExerciseConfig.fromEntity(
                    entity.exerciseNames, entity.exerciseConfigsJson);
            List<SharedExercise> shared = new ArrayList<>(configs.size());
            for (RoutineExerciseConfig c : configs) {
                shared.add(new SharedExercise(
                        c.name, c.targetSets, c.targetReps, c.restSeconds, c.targetWeightKg));
            }
            return forRoutine(entity.name, entity.notes == null ? "" : entity.notes, shared);
        }

        public static SharePayload forPr(String exerciseName, double weightKg, int reps,
                                         double estimated1RMKg, String unit, String dateLabel) {
            return new SharePayload(PayloadType.PR, exerciseName, "", dateLabel, unit,
                    Collections.emptyList(), weightKg, reps, estimated1RMKg,
                    0, 0, 0, 0, Collections.emptyList(),
                    "", 0, 0, Collections.emptyList());
        }

        public static SharePayload forNutrition(String dateLabel, double totalCalories,
                                                double totalProtein, double totalCarbs, double totalFat,
                                                List<SharedMeal> meals) {
            return new SharePayload(PayloadType.NUTRITION, "", "", dateLabel, "KG",
                    Collections.emptyList(), 0, 0, 0,
                    totalCalories, totalProtein, totalCarbs, totalFat,
                    meals == null ? Collections.emptyList() : meals,
                    "", 0, 0, Collections.emptyList());
        }

        public static SharePayload forAnalytics(String periodLabel, int sessionsCompleted,
                                                double totalVolumeKg, String unit,
                                                List<SharedExerciseSummary> analyticsExercises) {
            return new SharePayload(PayloadType.ANALYTICS, "", "", "", unit,
                    Collections.emptyList(), 0, 0, 0, 0, 0, 0, 0, Collections.emptyList(),
                    periodLabel, sessionsCompleted, totalVolumeKg,
                    analyticsExercises == null ? Collections.emptyList() : analyticsExercises);
        }
    }
}
