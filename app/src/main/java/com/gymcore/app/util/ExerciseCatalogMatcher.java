package com.gymcore.app.util;

import android.content.Context;

import com.gymcore.app.models.ExerciseGuide;
import com.gymcore.app.models.MuscleGroup;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

public final class ExerciseCatalogMatcher {
    public static final String ASSET_FILE_NAME = "exercises_catalog.json";

    private static final Pattern DIACRITICS = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");
    private static final Pattern NON_ALNUM = Pattern.compile("[^a-z0-9]+");
    private static final Set<String> STOP_WORDS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "de", "con", "en", "el", "la", "los", "las", "al", "del", "por", "para", "o", "y",
            "a", "un", "una", "the", "with", "on", "in", "or", "and", "to", "of", "for"
    )));

    private static volatile List<ExerciseGuide> cachedCatalog;

    private ExerciseCatalogMatcher() {
    }

    public static List<ExerciseGuide> getCatalog(Context context) {
        List<ExerciseGuide> local = cachedCatalog;
        if (local != null) {
            return local;
        }
        synchronized (ExerciseCatalogMatcher.class) {
            if (cachedCatalog == null) {
                try {
                    cachedCatalog = loadFromAssets(context.getApplicationContext());
                } catch (Exception ignored) {
                    return Collections.emptyList();
                }
            }
            return cachedCatalog;
        }
    }

    public static List<ExerciseGuide> loadFromAssets(Context context) throws IOException, JSONException {
        try (InputStream stream = context.getAssets().open(ASSET_FILE_NAME);
             BufferedReader reader = new BufferedReader(
                     new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            char[] buffer = new char[4096];
            int count;
            while ((count = reader.read(buffer)) != -1) {
                sb.append(buffer, 0, count);
            }
            return parseJson(sb.toString());
        }
    }

    public static List<ExerciseGuide> parseJson(String rawJson) throws JSONException {
        JSONObject root = new JSONObject(rawJson);
        JSONArray array = root.getJSONArray("exercises");
        List<ExerciseGuide> guides = new ArrayList<>(array.length());

        for (int i = 0; i < array.length(); i++) {
            JSONObject obj = array.getJSONObject(i);
            String id = required(obj, "id");
            JSONObject name = obj.getJSONObject("name");
            JSONObject primary = obj.getJSONObject("primaryMuscle");
            JSONObject secondary = obj.getJSONObject("secondaryMuscles");
            JSONObject equipment = obj.getJSONObject("equipment");
            JSONObject steps = obj.getJSONObject("steps");
            JSONObject tip = obj.getJSONObject("tip");

            MuscleGroup primaryGroup = MuscleGroup.fromKey(obj.optString("primaryMuscleGroup", ""));
            List<MuscleGroup> secondaryGroups = new ArrayList<>();
            JSONArray secGroupsArr = obj.optJSONArray("secondaryMuscleGroups");
            if (secGroupsArr != null) {
                for (int s = 0; s < secGroupsArr.length(); s++) {
                    MuscleGroup mg = MuscleGroup.fromKey(secGroupsArr.optString(s, ""));
                    if (mg != null && mg != primaryGroup && !secondaryGroups.contains(mg)) {
                        secondaryGroups.add(mg);
                    }
                }
            }

            guides.add(new ExerciseGuide(
                    id,
                    required(name, "es"),
                    required(name, "en"),
                    readStringList(obj.getJSONArray("aliases")),
                    required(primary, "es"),
                    required(primary, "en"),
                    required(secondary, "es"),
                    required(secondary, "en"),
                    primaryGroup,
                    secondaryGroups,
                    required(equipment, "es"),
                    required(equipment, "en"),
                    required(obj, "animationAsset"),
                    required(obj, "motionType"),
                    readStringList(steps.getJSONArray("es")),
                    readStringList(steps.getJSONArray("en")),
                    required(tip, "es"),
                    required(tip, "en")
            ));
        }
        return Collections.unmodifiableList(guides);
    }

    public static ExerciseGuide findBestMatch(Context context, String exerciseQuery) {
        return findBestMatch(exerciseQuery, getCatalog(context));
    }

    public static ExerciseGuide findBestMatch(String exerciseQuery, List<ExerciseGuide> catalog) {
        String normalizedQuery = normalize(exerciseQuery);
        if (normalizedQuery.isEmpty() || catalog == null || catalog.isEmpty()) {
            return null;
        }

        // 1. Exact normalized match against nameEs, nameEn, or any alias
        for (ExerciseGuide guide : catalog) {
            if (normalizedQuery.equals(normalize(guide.nameEs))
                    || normalizedQuery.equals(normalize(guide.nameEn))) {
                return guide;
            }
            for (String alias : guide.aliases) {
                if (normalizedQuery.equals(normalize(alias))) {
                    return guide;
                }
            }
        }

        // 2. Scored substring + token overlap match
        Set<String> queryTokens = meaningfulTokens(normalizedQuery);
        ExerciseGuide bestGuide = null;
        int bestScore = 0;

        for (ExerciseGuide guide : catalog) {
            int guideScore = scoreCandidate(normalizedQuery, queryTokens, normalize(guide.nameEs));
            guideScore = Math.max(guideScore,
                    scoreCandidate(normalizedQuery, queryTokens, normalize(guide.nameEn)));
            for (String alias : guide.aliases) {
                guideScore = Math.max(guideScore,
                        scoreCandidate(normalizedQuery, queryTokens, normalize(alias)));
            }
            if (guideScore > bestScore) {
                bestScore = guideScore;
                bestGuide = guide;
            }
        }

        return bestScore >= 60 ? bestGuide : null;
    }

    private static int scoreCandidate(String query, Set<String> queryTokens, String candidate) {
        if (candidate.isEmpty()) {
            return 0;
        }
        // Prevent wrist/forearm curl variants from falsely matching generic bicep curl aliases.
        if (hasForearmQualifier(query) && !hasForearmQualifier(candidate)) {
            return 0;
        }
        // Whole phrase containment (e.g. "press de banca" or "rdl" inside "rdl con mancuernas")
        if (candidate.length() >= 3 && containsWholePhrase(query, candidate)) {
            return 500 + candidate.length();
        }
        if (query.length() >= 3 && containsWholePhrase(candidate, query)) {
            return 400 + query.length();
        }

        Set<String> candidateTokens = meaningfulTokens(candidate);
        if (queryTokens.isEmpty() || candidateTokens.isEmpty()) {
            return 0;
        }

        int matches = 0;
        for (String qt : queryTokens) {
            for (String ct : candidateTokens) {
                if (tokensMatch(qt, ct)) {
                    matches++;
                    break;
                }
            }
        }
        if (matches == 0) {
            return 0;
        }

        int minSize = Math.min(queryTokens.size(), candidateTokens.size());
        double ratio = (double) matches / (double) minSize;
        if (matches >= 2) {
            return (int) Math.round(100 + matches * 45 + ratio * 60);
        }
        // Single meaningful token match only counts if exact query was a single specific word >= 5 chars
        if (queryTokens.size() == 1 && ratio >= 1.0) {
            String single = queryTokens.iterator().next();
            if (single.length() >= 5) {
                return 80 + single.length();
            }
        }
        return 0;
    }

    public static boolean hasForearmQualifier(String normalized) {
        if (normalized == null || normalized.isEmpty()) {
            return false;
        }
        String padded = " " + normalized + " ";
        return padded.contains(" muneca ")
                || padded.contains(" munecas ")
                || padded.contains(" wrist ")
                || padded.contains(" wrists ")
                || padded.contains(" antebrazo ")
                || padded.contains(" antebrazos ")
                || padded.contains(" forearm ")
                || padded.contains(" forearms ");
    }

    private static boolean containsWholePhrase(String haystack, String needle) {
        String paddedHaystack = " " + haystack + " ";
        String paddedNeedle = " " + needle + " ";
        return paddedHaystack.contains(paddedNeedle);
    }

    private static boolean tokensMatch(String left, String right) {
        if (left.equals(right)) {
            return true;
        }
        if (left.length() >= 5 && right.length() >= 5) {
            int prefixLen = Math.min(left.length(), right.length());
            if (Math.abs(left.length() - right.length()) <= 2
                    && left.substring(0, prefixLen).equals(right.substring(0, prefixLen))) {
                return true;
            }
        }
        return false;
    }

    public static String normalize(String input) {
        if (input == null) {
            return "";
        }
        String decomposed = Normalizer.normalize(input, Normalizer.Form.NFD);
        String stripped = DIACRITICS.matcher(decomposed).replaceAll("");
        String lower = stripped.toLowerCase(Locale.US);
        return NON_ALNUM.matcher(lower).replaceAll(" ").trim();
    }

    private static Set<String> meaningfulTokens(String normalized) {
        Set<String> tokens = new HashSet<>();
        if (normalized.isEmpty()) {
            return tokens;
        }
        for (String part : normalized.split(" ")) {
            if (part.length() >= 2 && !STOP_WORDS.contains(part)) {
                tokens.add(part);
            }
        }
        return tokens;
    }

    private static String required(JSONObject obj, String key) throws JSONException {
        String value = obj.getString(key).trim();
        if (value.isEmpty()) {
            throw new JSONException("Missing required field: " + key);
        }
        return value;
    }

    private static List<String> readStringList(JSONArray array) throws JSONException {
        List<String> list = new ArrayList<>(array.length());
        for (int i = 0; i < array.length(); i++) {
            String value = array.getString(i).trim();
            if (!value.isEmpty()) {
                list.add(value);
            }
        }
        return list;
    }
}
