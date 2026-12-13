package com.gymcore.app.nutrition;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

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
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class OfflineFoodMatcher {
    public static final String CATALOG_ASSET_PATH = "foods_nutrition_db.json";
    public static final int DEFAULT_TOP_CANDIDATES = 5;
    /** Minimum ML Kit confidence for a label to count as evidence that the photo shows food/drink. */
    public static final float FOOD_LABEL_MIN_CONFIDENCE = 0.55f;
    /** Minimum label-only score (prevents a single generic "Food" tag + random background color from passing). */
    public static final double MIN_CONFIDENT_LABEL_SCORE = 1.0;
    /** Minimum combined score (labels + HSV color profile) of the best candidate to trust it. */
    public static final double MIN_CONFIDENT_COMBINED_SCORE = 1.65;

    /** Generic labels that describe containers, not food: never count as food evidence. */
    private static final Set<String> CONTAINER_LABELS = new HashSet<>(Arrays.asList(
            "bowl", "cup", "mug", "glass", "bottle"
    ));

    private static final Set<String> IGNORED_NOISE_LABELS = new HashSet<>(Arrays.asList(
            "tableware", "dishware", "plate", "cutlery", "fork", "spoon", "knife",
            "table", "wood", "hand", "finger", "kitchenware", "serveware", "linen",
            "napkin", "furniture", "room", "indoor", "recipe", "plant", "material",
            "plastic", "ceramic", "metal", "porcelain", "countertop", "silverware"
    ));

    private static final Set<String> GENERIC_FOOD_LABELS = new HashSet<>(Arrays.asList(
            "food", "dish", "cuisine", "meal", "ingredient", "natural foods", "whole food",
            "produce", "fast food", "junk food", "comfort food", "breakfast", "lunch",
            "dinner", "brunch", "supper", "snack", "drink", "beverage", "fruit",
            "vegetable", "meat", "seafood", "dairy", "dessert", "baked goods", "pastry",
            "bowl", "cup", "mug", "glass", "bottle", "fried food", "superfood",
            "vegetarian food", "vegan nutrition", "side dish", "staple food", "finger food"
    ));

    private static final List<String> DEFAULT_FALLBACK_IDS = Arrays.asList(
            "chicken_rice_broccoli",
            "enchiladas_rojas_pollo",
            "scrambled_eggs",
            "tacos_al_pastor",
            "greek_yogurt_plain"
    );

    private static volatile List<FoodCatalogItem> cachedCatalog;

    private OfflineFoodMatcher() {
    }

    @NonNull
    public static List<FoodCatalogItem> loadCatalog(@NonNull Context context) {
        List<FoodCatalogItem> snapshot = cachedCatalog;
        if (snapshot != null) {
            return snapshot;
        }
        synchronized (OfflineFoodMatcher.class) {
            if (cachedCatalog != null) {
                return cachedCatalog;
            }
            try (InputStream stream = context.getApplicationContext().getAssets().open(CATALOG_ASSET_PATH);
                 BufferedReader reader = new BufferedReader(
                         new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line).append('\n');
                }
                cachedCatalog = parseCatalog(sb.toString());
                return cachedCatalog;
            } catch (IOException | JSONException exception) {
                return Collections.emptyList();
            }
        }
    }

    @NonNull
    public static List<FoodCatalogItem> parseCatalog(@NonNull String rawJson) throws JSONException {
        JSONObject root = new JSONObject(rawJson);
        JSONArray array = root.getJSONArray("foods");
        List<FoodCatalogItem> items = new ArrayList<>(array.length());
        for (int i = 0; i < array.length(); i++) {
            JSONObject obj = array.getJSONObject(i);
            List<String> labels = new ArrayList<>();
            JSONArray labelsArr = obj.optJSONArray("labels");
            if (labelsArr != null) {
                for (int j = 0; j < labelsArr.length(); j++) {
                    String label = labelsArr.optString(j, "").trim();
                    if (!label.isEmpty()) {
                        labels.add(label);
                    }
                }
            }
            items.add(new FoodCatalogItem(
                    obj.getString("id"),
                    obj.getString("nameEs"),
                    obj.getString("nameEn"),
                    FoodCategory.fromRaw(obj.optString("category", "MEAL")),
                    FoodColorProfile.fromRaw(obj.optString("colorProfile", "NEUTRAL")),
                    obj.optInt("servingGrams", 150),
                    obj.optString("servingEs", "1 porción"),
                    obj.optString("servingEn", "1 serving"),
                    obj.optInt("calories", 0),
                    obj.optDouble("proteinGrams", 0.0),
                    obj.optDouble("carbsGrams", 0.0),
                    obj.optDouble("fatGrams", 0.0),
                    labels
            ));
        }
        return Collections.unmodifiableList(items);
    }

    @NonNull
    public static List<FoodCatalogItem> matchVisualLabels(
            @NonNull List<FoodCatalogItem> catalog,
            @NonNull List<VisualLabel> visualLabels,
            int maxResults
    ) {
        return matchVisualLabels(catalog, visualLabels, null, maxResults);
    }

    @NonNull
    public static List<FoodCatalogItem> matchVisualLabels(
            @NonNull List<FoodCatalogItem> catalog,
            @NonNull List<VisualLabel> visualLabels,
            @Nullable ImageColorProfile colorProfile,
            int maxResults
    ) {
        if (catalog.isEmpty() || maxResults <= 0) {
            return Collections.emptyList();
        }

        List<NormalizedVisualLabel> activeLabels = new ArrayList<>();
        boolean hasSauceCue = false;
        boolean hasMexicanCue = false;
        for (VisualLabel label : visualLabels) {
            if (label == null || label.text == null) {
                continue;
            }
            String norm = normalize(label.text);
            if (norm.isEmpty() || IGNORED_NOISE_LABELS.contains(norm)) {
                continue;
            }
            if (norm.contains("sauce") || norm.contains("salsa") || norm.contains("gravy")
                    || norm.contains("dip") || norm.contains("stew") || norm.contains("soup")) {
                hasSauceCue = true;
            }
            if (norm.contains("mexican") || norm.contains("tortilla") || norm.contains("enchilada")
                    || norm.contains("taco") || norm.contains("chilaquil") || norm.contains("quesadilla")) {
                hasMexicanCue = true;
            }
            float conf = Math.max(0.1f, Math.min(1.0f, label.confidence));
            boolean generic = GENERIC_FOOD_LABELS.contains(norm);
            activeLabels.add(new NormalizedVisualLabel(norm, conf, generic));
        }

        List<ScoredItem> scored = new ArrayList<>(catalog.size());
        for (FoodCatalogItem item : catalog) {
            double score = scoreItemForVisualLabels(
                    item, activeLabels, colorProfile, hasSauceCue, hasMexicanCue);
            if (score > 0.0) {
                scored.add(new ScoredItem(item, score));
            }
        }

        if (scored.isEmpty()) {
            return pickFallbackItems(catalog, maxResults);
        }

        Collections.sort(scored, (a, b) -> {
            int cmp = Double.compare(b.score, a.score);
            if (cmp != 0) {
                return cmp;
            }
            return a.item.id.compareTo(b.item.id);
        });

        List<FoodCatalogItem> selected = new ArrayList<>(maxResults);
        Set<String> seenIds = new HashSet<>();
        for (ScoredItem entry : scored) {
            if (selected.size() >= maxResults) {
                break;
            }
            if (seenIds.add(entry.item.id)) {
                selected.add(entry.item);
            }
        }

        if (selected.size() < maxResults) {
            for (FoodCatalogItem fallback : pickFallbackItems(catalog, maxResults)) {
                if (selected.size() >= maxResults) {
                    break;
                }
                if (seenIds.add(fallback.id)) {
                    selected.add(fallback);
                }
            }
        }
        return selected;
    }

    private static double scoreItemForVisualLabels(
            FoodCatalogItem item,
            List<NormalizedVisualLabel> labels,
            @Nullable ImageColorProfile colorProfile,
            boolean hasSauceCue,
            boolean hasMexicanCue
    ) {
        if (labels.isEmpty() && colorProfile == null) {
            return 0.0;
        }

        String normEs = normalize(item.nameEs);
        String normEn = normalize(item.nameEn);
        List<String> normItemLabels = new ArrayList<>(item.labels.size());
        for (String raw : item.labels) {
            normItemLabels.add(normalize(raw));
        }

        double score = 0.0;
        int specificHits = 0;

        for (NormalizedVisualLabel vl : labels) {
            double bestForThisLabel = 0.0;
            boolean hitSpecific = false;

            for (int i = 0; i < normItemLabels.size(); i++) {
                String itemLabel = normItemLabels.get(i);
                if (itemLabel.equals(vl.text)) {
                    if (vl.generic) {
                        bestForThisLabel = Math.max(bestForThisLabel, vl.confidence * 0.85);
                    } else {
                        double primaryBonus = (i == 0) ? 1.8 : (i == 1 ? 0.6 : 0.0);
                        bestForThisLabel = Math.max(bestForThisLabel,
                                vl.confidence * (4.6 + primaryBonus));
                        hitSpecific = true;
                    }
                } else if (!vl.generic && vl.text.length() >= 4 && itemLabel.length() >= 4) {
                    if (containsWholeWord(itemLabel, vl.text) || containsWholeWord(vl.text, itemLabel)) {
                        bestForThisLabel = Math.max(bestForThisLabel, vl.confidence * 3.1);
                        hitSpecific = true;
                    }
                }
            }

            if (!vl.generic && vl.text.length() >= 3) {
                if (containsWholeWord(normEn, vl.text) || containsWholeWord(normEs, vl.text)) {
                    bestForThisLabel = Math.max(bestForThisLabel, vl.confidence * 3.6);
                    hitSpecific = true;
                }
            }

            // Category alignment boost for broad visual cues
            bestForThisLabel += categoryCueBonus(item.category, vl.text, vl.confidence);

            if (hitSpecific) {
                specificHits++;
            }
            score += bestForThisLabel;
        }

        // Synergy bonus when a composite dish matches 2+ distinct specific visual cues
        if (specificHits >= 2) {
            score += (specificHits - 1) * 2.4;
        }

        // High-precision HSV colorProfile scoring to disambiguate generic ML Kit labels
        // (e.g., Enchiladas rojas / verdes vs Molletes con frijoles)
        if (colorProfile != null) {
            score += colorProfileScore(item, colorProfile, hasSauceCue, hasMexicanCue);
        }

        return score;
    }

    private static double categoryCueBonus(FoodCategory category, String normLabel, float conf) {
        switch (category) {
            case DRINK:
                if ("drink".equals(normLabel) || "beverage".equals(normLabel)
                        || "cup".equals(normLabel) || "mug".equals(normLabel)
                        || "glass".equals(normLabel) || "bottle".equals(normLabel)
                        || "smoothie".equals(normLabel) || "coffee".equals(normLabel)
                        || "juice".equals(normLabel)) {
                    return conf * 0.9;
                }
                break;
            case VEGGIE_FRUIT:
                if ("fruit".equals(normLabel) || "vegetable".equals(normLabel)
                        || "produce".equals(normLabel) || "natural foods".equals(normLabel)) {
                    return conf * 0.8;
                }
                break;
            case PROTEIN:
                if ("meat".equals(normLabel) || "seafood".equals(normLabel)
                        || "fish".equals(normLabel) || "poultry".equals(normLabel)) {
                    return conf * 0.7;
                }
                break;
            case DAIRY:
                if ("dairy".equals(normLabel) || "cheese".equals(normLabel)
                        || "yogurt".equals(normLabel) || "milk".equals(normLabel)) {
                    return conf * 0.85;
                }
                break;
            case SNACK:
                if ("snack".equals(normLabel) || "dessert".equals(normLabel)
                        || "pastry".equals(normLabel) || "nut".equals(normLabel)) {
                    return conf * 0.75;
                }
                break;
            case CARBS:
                if ("baked goods".equals(normLabel) || "bread".equals(normLabel)
                        || "cereal".equals(normLabel) || "pasta".equals(normLabel)) {
                    return conf * 0.65;
                }
                break;
            case MEAL:
                if ("meal".equals(normLabel) || "dish".equals(normLabel)
                        || "fast food".equals(normLabel) || "cuisine".equals(normLabel)
                        || "lunch".equals(normLabel) || "dinner".equals(normLabel)) {
                    return conf * 0.55;
                }
                break;
        }
        return 0.0;
    }

    static double colorProfileScore(
            FoodCatalogItem item,
            ImageColorProfile profile,
            boolean hasSauceCue,
            boolean hasMexicanCue
    ) {
        double delta = 0.0;
        FoodColorProfile expected = item.colorProfile;
        boolean redDominant = profile.warmRedRatio >= 0.22f
                && profile.warmRedRatio >= profile.greenRatio * 1.15f;
        boolean greenDominant = profile.greenRatio >= 0.20f
                && profile.greenRatio >= profile.warmRedRatio * 1.15f;
        boolean brownDarkDominant = profile.darkRatio >= 0.26f
                && profile.darkRatio >= profile.warmRedRatio
                && profile.darkRatio >= profile.greenRatio;
        boolean goldenDominant = profile.goldenBrownRatio >= 0.26f;
        boolean whiteDominant = profile.brightNeutralRatio >= 0.34f;

        switch (expected) {
            case RED_SAUCE:
                if (redDominant) {
                    double strength = Math.min(1.5, profile.warmRedRatio / 0.28);
                    delta += 3.6 * strength;
                    if (hasSauceCue) {
                        delta += 2.2;
                    }
                    if (hasMexicanCue && item.category == FoodCategory.MEAL) {
                        delta += 1.2;
                    }
                } else if (profile.warmRedRatio >= 0.14f) {
                    delta += 1.1;
                } else if (greenDominant || brownDarkDominant) {
                    delta -= 2.0;
                }
                break;

            case GREEN_SAUCE:
                if (greenDominant) {
                    double strength = Math.min(1.5, profile.greenRatio / 0.25);
                    delta += 3.8 * strength;
                    if (hasSauceCue) {
                        delta += 2.3;
                    }
                    if (hasMexicanCue && item.category == FoodCategory.MEAL) {
                        delta += 1.2;
                    }
                } else if (profile.greenRatio >= 0.14f) {
                    delta += 1.0;
                } else if (redDominant || brownDarkDominant) {
                    delta -= 2.1;
                }
                break;

            case FRESH_GREEN:
                if (greenDominant) {
                    double strength = Math.min(1.4, profile.greenRatio / 0.28);
                    delta += 3.0 * strength;
                    if (!hasSauceCue) {
                        delta += 0.9;
                    }
                } else if (profile.greenRatio >= 0.14f) {
                    delta += 0.8;
                } else if (redDominant) {
                    delta -= 1.5;
                }
                break;

            case BROWN_BEAN_MEAT:
                if (brownDarkDominant) {
                    double strength = Math.min(1.45, profile.darkRatio / 0.32);
                    delta += 3.4 * strength;
                } else if (profile.darkRatio >= 0.18f && !redDominant && !greenDominant) {
                    delta += 1.0;
                } else if (redDominant || greenDominant) {
                    delta -= 2.2;
                }
                break;

            case GOLDEN_BAKED:
                if (goldenDominant && !redDominant && !greenDominant) {
                    double strength = Math.min(1.4, profile.goldenBrownRatio / 0.34);
                    delta += 2.8 * strength;
                } else if (profile.goldenBrownRatio >= 0.18f && !redDominant && !greenDominant) {
                    delta += 0.9;
                } else if (redDominant && hasSauceCue) {
                    delta -= 1.6;
                } else if (greenDominant && hasSauceCue) {
                    delta -= 1.6;
                }
                break;

            case WHITE_DAIRY:
                if (whiteDominant && !redDominant && !greenDominant) {
                    double strength = Math.min(1.4, profile.brightNeutralRatio / 0.42);
                    delta += 3.0 * strength;
                } else if (profile.brightNeutralRatio >= 0.24f && !redDominant && !brownDarkDominant) {
                    delta += 0.8;
                } else if (redDominant || brownDarkDominant) {
                    delta -= 1.5;
                }
                break;

            case NEUTRAL:
            default:
                if (!redDominant && !greenDominant && !brownDarkDominant) {
                    delta += 0.35;
                }
                break;
        }
        return delta;
    }

    @NonNull
    public static List<FoodCatalogItem> searchByText(
            @NonNull List<FoodCatalogItem> catalog,
            @Nullable String rawQuery,
            boolean english,
            int limit
    ) {
        List<ScoredCatalogMatch> scored = searchByTextScored(catalog, rawQuery, english, limit);
        List<FoodCatalogItem> result = new ArrayList<>(scored.size());
        for (ScoredCatalogMatch match : scored) {
            result.add(match.item);
        }
        return result;
    }

    @NonNull
    public static List<ScoredCatalogMatch> searchByTextScored(
            @NonNull List<FoodCatalogItem> catalog,
            @Nullable String rawQuery,
            boolean english,
            int limit
    ) {
        if (catalog.isEmpty() || limit <= 0) {
            return Collections.emptyList();
        }
        String query = normalize(rawQuery == null ? "" : rawQuery);
        if (query.isEmpty()) {
            return Collections.emptyList();
        }
        String[] tokens = query.split("\\s+");

        List<ScoredItem> scored = new ArrayList<>();
        for (FoodCatalogItem item : catalog) {
            String primaryName = normalize(item.getLocalizedName(english));
            String secondaryName = normalize(item.getLocalizedName(!english));

            double score = 0.0;
            if (primaryName.equals(query) || secondaryName.equals(query)) {
                score += 100.0;
            } else if (primaryName.startsWith(query)) {
                score += 70.0;
            } else if (secondaryName.startsWith(query)) {
                score += 55.0;
            } else if (containsWholeWord(primaryName, query)) {
                score += 48.0;
            } else if (containsWholeWord(secondaryName, query)) {
                score += 44.0;
            } else if (primaryName.contains(query)) {
                score += 36.0;
            } else if (secondaryName.contains(query)) {
                score += 28.0;
            }

            if (tokens.length > 1) {
                int tokenMatches = 0;
                for (String token : tokens) {
                    if (token.length() < 2) {
                        continue;
                    }
                    if (primaryName.contains(token) || secondaryName.contains(token)) {
                        tokenMatches++;
                    } else {
                        for (String label : item.labels) {
                            if (normalize(label).contains(token)) {
                                tokenMatches++;
                                break;
                            }
                        }
                    }
                }
                if (tokenMatches == tokens.length) {
                    score += 42.0;
                } else if (tokenMatches > 0) {
                    score += tokenMatches * 12.0;
                }
            }

            if (score == 0.0) {
                for (String label : item.labels) {
                    String normLabel = normalize(label);
                    if (normLabel.equals(query)) {
                        score += 24.0;
                        break;
                    } else if (normLabel.startsWith(query) || normLabel.contains(query)) {
                        score += 14.0;
                        break;
                    }
                }
            }

            if (score > 0.0) {
                scored.add(new ScoredItem(item, score));
            }
        }

        Collections.sort(scored, new Comparator<ScoredItem>() {
            @Override
            public int compare(ScoredItem a, ScoredItem b) {
                int cmp = Double.compare(b.score, a.score);
                if (cmp != 0) {
                    return cmp;
                }
                return Integer.compare(
                        a.item.getLocalizedName(english).length(),
                        b.item.getLocalizedName(english).length());
            }
        });

        List<ScoredCatalogMatch> result = new ArrayList<>(Math.min(limit, scored.size()));
        for (int i = 0; i < scored.size() && result.size() < limit; i++) {
            ScoredItem entry = scored.get(i);
            result.add(new ScoredCatalogMatch(entry.item, entry.score));
        }
        return result;
    }

    public static final class ScoredCatalogMatch {
        @NonNull
        public final FoodCatalogItem item;
        public final double score;

        public ScoredCatalogMatch(@NonNull FoodCatalogItem item, double score) {
            this.item = item;
            this.score = score;
        }
    }

    /**
     * Confidence gate for the offline scanner. Returns true only when ML Kit produced at least one
     * food/drink related label with confidence >= {@link #FOOD_LABEL_MIN_CONFIDENCE} AND the best
     * catalog candidate's combined score (labels + HSV color) reaches
     * {@link #MIN_CONFIDENT_COMBINED_SCORE}. Otherwise the result must be shown as uncertain.
     */
    public static boolean isConfidentFoodMatch(
            @NonNull List<FoodCatalogItem> catalog,
            @NonNull List<VisualLabel> visualLabels,
            @Nullable ImageColorProfile colorProfile
    ) {
        if (catalog.isEmpty()) {
            return false;
        }
        List<NormalizedVisualLabel> activeLabels = new ArrayList<>();
        boolean hasSauceCue = false;
        boolean hasMexicanCue = false;
        boolean hasFoodEvidence = false;
        for (VisualLabel label : visualLabels) {
            if (label == null || label.text == null) {
                continue;
            }
            String norm = normalize(label.text);
            if (norm.isEmpty() || IGNORED_NOISE_LABELS.contains(norm)) {
                continue;
            }
            boolean generic = GENERIC_FOOD_LABELS.contains(norm);
            float conf = Math.max(0.1f, Math.min(1.0f, label.confidence));
            if (norm.contains("sauce") || norm.contains("salsa") || norm.contains("stew")
                    || norm.contains("soup")) {
                hasSauceCue = true;
            }
            if (norm.contains("mexican") || norm.contains("tortilla") || norm.contains("taco")) {
                hasMexicanCue = true;
            }
            if (label.confidence >= FOOD_LABEL_MIN_CONFIDENCE && !CONTAINER_LABELS.contains(norm)
                    && (generic || matchesAnyCatalogItem(catalog, norm))) {
                hasFoodEvidence = true;
            }
            activeLabels.add(new NormalizedVisualLabel(norm, conf, generic));
        }
        if (!hasFoodEvidence) {
            return false;
        }
        double bestCombined = 0.0;
        double bestLabelOnly = 0.0;
        for (FoodCatalogItem item : catalog) {
            double labelOnly = scoreItemForVisualLabels(
                    item, activeLabels, null, hasSauceCue, hasMexicanCue);
            double combined = scoreItemForVisualLabels(
                    item, activeLabels, colorProfile, hasSauceCue, hasMexicanCue);
            if (labelOnly > bestLabelOnly) {
                bestLabelOnly = labelOnly;
            }
            if (combined > bestCombined) {
                bestCombined = combined;
            }
        }
        return bestLabelOnly >= MIN_CONFIDENT_LABEL_SCORE
                && bestCombined >= MIN_CONFIDENT_COMBINED_SCORE;
    }

    /**
     * Full offline visual classification pipeline used by {@link FoodPhotoAnalyzer}:
     * evaluates the strict food-confidence threshold and returns either a confident dish match
     * or an explicit {@code isUncertain = true} result with zeroed macros and no fake suggestions.
     */
    @NonNull
    public static FoodAnalysisResult analyzeVisualLabels(
            @NonNull List<FoodCatalogItem> catalog,
            @NonNull List<VisualLabel> visualLabels,
            @Nullable ImageColorProfile colorProfile,
            boolean english
    ) {
        List<String> tagTexts = new ArrayList<>(visualLabels.size());
        for (VisualLabel label : visualLabels) {
            if (label != null && label.text != null) {
                tagTexts.add(label.text);
            }
        }
        if (!isConfidentFoodMatch(catalog, visualLabels, colorProfile)) {
            return buildUncertainResult(Collections.emptyList(), tagTexts);
        }
        List<FoodCatalogItem> topMatches = matchVisualLabels(
                catalog, visualLabels, colorProfile, DEFAULT_TOP_CANDIDATES);
        if (topMatches.isEmpty()) {
            return buildUncertainResult(Collections.emptyList(), tagTexts);
        }
        return buildLocalResult(topMatches, tagTexts, english);
    }

    private static boolean matchesAnyCatalogItem(List<FoodCatalogItem> catalog, String normLabel) {
        if (normLabel.length() < 3) {
            return false;
        }
        for (FoodCatalogItem item : catalog) {
            for (String raw : item.labels) {
                if (normalize(raw).equals(normLabel)) {
                    return true;
                }
            }
            if (containsWholeWord(normalize(item.nameEn), normLabel)
                    || containsWholeWord(normalize(item.nameEs), normLabel)) {
                return true;
            }
        }
        return false;
    }

    /**
     * "Not sure" result: no invented macros (all 0) and empty name; keeps visual suggestions so the
     * user can pick the exact dish or search the local catalog manually.
     */
    @NonNull
    public static FoodAnalysisResult buildUncertainResult(
            @NonNull List<FoodCatalogItem> suggestions,
            @NonNull List<String> visualTagTexts
    ) {
        return new FoodAnalysisResult(
                true, "", "", 0, 0.0, 0.0, 0.0,
                Collections.emptyList(), FoodCategory.MEAL, 100, false,
                suggestions, visualTagTexts, true);
    }

    @NonNull
    public static FoodAnalysisResult buildLocalResult(
            @NonNull List<FoodCatalogItem> topMatches,
            @NonNull List<String> visualTagTexts,
            boolean english
    ) {
        FoodCatalogItem primary = topMatches.get(0);
        FoodAnalysisResult.DetectedItem item = new FoodAnalysisResult.DetectedItem(
                primary.getLocalizedName(english),
                primary.getLocalizedServing(english),
                primary.calories,
                primary.proteinGrams,
                primary.carbsGrams,
                primary.fatGrams
        );
        return new FoodAnalysisResult(
                true,
                primary.getLocalizedName(english),
                primary.getLocalizedServing(english),
                primary.calories,
                primary.proteinGrams,
                primary.carbsGrams,
                primary.fatGrams,
                Collections.singletonList(item),
                primary.category,
                primary.servingGrams,
                false,
                topMatches,
                visualTagTexts
        );
    }

    @NonNull
    private static List<FoodCatalogItem> pickFallbackItems(List<FoodCatalogItem> catalog, int maxResults) {
        List<FoodCatalogItem> result = new ArrayList<>(maxResults);
        for (String fallbackId : DEFAULT_FALLBACK_IDS) {
            if (result.size() >= maxResults) {
                break;
            }
            for (FoodCatalogItem item : catalog) {
                if (fallbackId.equals(item.id)) {
                    result.add(item);
                    break;
                }
            }
        }
        for (FoodCatalogItem item : catalog) {
            if (result.size() >= maxResults) {
                break;
            }
            if (!result.contains(item)) {
                result.add(item);
            }
        }
        return result;
    }

    static boolean containsWholeWord(String haystack, String needle) {
        if (haystack.isEmpty() || needle.isEmpty()) {
            return false;
        }
        String paddedHaystack = " " + haystack + " ";
        String paddedNeedle = " " + needle + " ";
        return paddedHaystack.contains(paddedNeedle);
    }

    @NonNull
    public static String normalize(@NonNull String input) {
        String decomposed = Normalizer.normalize(input, Normalizer.Form.NFD);
        String stripped = decomposed.replaceAll("\\p{InCombiningDiacriticalMarks}+", "");
        return stripped.toLowerCase(Locale.US)
                .replaceAll("[^a-z0-9\\s]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    public static final class VisualLabel {
        public final String text;
        public final float confidence;

        public VisualLabel(@NonNull String text, float confidence) {
            this.text = text;
            this.confidence = confidence;
        }
    }

    public static final class ImageColorProfile {
        public final float greenRatio;
        public final float warmRedRatio;
        public final float goldenBrownRatio;
        public final float darkRatio;
        public final float brightNeutralRatio;

        public ImageColorProfile(float greenRatio, float warmRedRatio, float goldenBrownRatio,
                                 float darkRatio, float brightNeutralRatio) {
            this.greenRatio = greenRatio;
            this.warmRedRatio = warmRedRatio;
            this.goldenBrownRatio = goldenBrownRatio;
            this.darkRatio = darkRatio;
            this.brightNeutralRatio = brightNeutralRatio;
        }

        @NonNull
        public FoodColorProfile dominantColorProfile(boolean hasSauceCue) {
            if (warmRedRatio >= 0.22f && warmRedRatio >= greenRatio && warmRedRatio >= darkRatio) {
                return FoodColorProfile.RED_SAUCE;
            }
            if (greenRatio >= 0.20f && greenRatio >= warmRedRatio && greenRatio >= darkRatio) {
                return hasSauceCue ? FoodColorProfile.GREEN_SAUCE : FoodColorProfile.FRESH_GREEN;
            }
            if (darkRatio >= 0.26f && darkRatio >= goldenBrownRatio) {
                return FoodColorProfile.BROWN_BEAN_MEAT;
            }
            if (goldenBrownRatio >= 0.26f) {
                return FoodColorProfile.GOLDEN_BAKED;
            }
            if (brightNeutralRatio >= 0.34f) {
                return FoodColorProfile.WHITE_DAIRY;
            }
            return FoodColorProfile.NEUTRAL;
        }

        @NonNull
        public static ImageColorProfile fromHsvPixels(@NonNull float[][] hsvSamples) {
            if (hsvSamples.length == 0) {
                return new ImageColorProfile(0f, 0f, 0f, 0f, 0f);
            }
            int total = hsvSamples.length;
            int green = 0;
            int warmRed = 0;
            int golden = 0;
            int dark = 0;
            int brightNeutral = 0;

            for (float[] hsv : hsvSamples) {
                float h = hsv[0];
                float s = hsv[1];
                float v = hsv[2];
                if (v < 0.24f || (h >= 8f && h <= 46f && s >= 0.18f && v <= 0.45f)) {
                    dark++;
                } else if (s < 0.18f && v > 0.72f) {
                    brightNeutral++;
                } else if (h >= 56f && h <= 165f && s >= 0.20f && v >= 0.16f) {
                    green++;
                } else if ((h < 23f || h >= 342f) && s >= 0.30f && v >= 0.24f) {
                    warmRed++;
                } else if (h >= 23f && h < 56f && s >= 0.22f && v > 0.45f) {
                    golden++;
                }
            }
            return new ImageColorProfile(
                    (float) green / total,
                    (float) warmRed / total,
                    (float) golden / total,
                    (float) dark / total,
                    (float) brightNeutral / total
            );
        }

        @NonNull
        public static ImageColorProfile extractFromBitmap(@NonNull Bitmap bitmap) {
            int width = Math.max(1, bitmap.getWidth());
            int height = Math.max(1, bitmap.getHeight());
            // Focus on the central 60% crop where the dish sits, ignoring table/plate rims
            int cropX = Math.max(0, Math.round(width * 0.20f));
            int cropY = Math.max(0, Math.round(height * 0.20f));
            int cropW = Math.max(1, Math.min(width - cropX, Math.round(width * 0.60f)));
            int cropH = Math.max(1, Math.min(height - cropY, Math.round(height * 0.60f)));

            int grid = 28;
            float[][] samples = new float[grid * grid][3];
            int idx = 0;
            for (int gy = 0; gy < grid; gy++) {
                int py = cropY + (int) ((gy + 0.5f) * cropH / grid);
                if (py >= height) py = height - 1;
                for (int gx = 0; gx < grid; gx++) {
                    int px = cropX + (int) ((gx + 0.5f) * cropW / grid);
                    if (px >= width) px = width - 1;
                    int pixel = bitmap.getPixel(px, py);
                    Color.colorToHSV(pixel, samples[idx]);
                    idx++;
                }
            }
            return fromHsvPixels(samples);
        }
    }

    private static final class NormalizedVisualLabel {
        final String text;
        final float confidence;
        final boolean generic;

        NormalizedVisualLabel(String text, float confidence, boolean generic) {
            this.text = text;
            this.confidence = confidence;
            this.generic = generic;
        }
    }

    private static final class ScoredItem {
        final FoodCatalogItem item;
        final double score;

        ScoredItem(FoodCatalogItem item, double score) {
            this.item = item;
            this.score = score;
        }
    }
}
