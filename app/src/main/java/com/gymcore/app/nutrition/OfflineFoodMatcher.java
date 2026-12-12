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
            "chicken_rice_broccoli", "scrambled_eggs", "greek_yogurt_plain"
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
        for (VisualLabel label : visualLabels) {
            if (label == null || label.text == null) {
                continue;
            }
            String norm = normalize(label.text);
            if (norm.isEmpty() || IGNORED_NOISE_LABELS.contains(norm)) {
                continue;
            }
            float conf = Math.max(0.1f, Math.min(1.0f, label.confidence));
            boolean generic = GENERIC_FOOD_LABELS.contains(norm);
            activeLabels.add(new NormalizedVisualLabel(norm, conf, generic));
        }

        List<ScoredItem> scored = new ArrayList<>(catalog.size());
        for (FoodCatalogItem item : catalog) {
            double score = scoreItemForVisualLabels(item, activeLabels, colorProfile);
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
            @Nullable ImageColorProfile colorProfile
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

        // Gentle image color profile tie-breaker when visual labels are broad
        if (colorProfile != null) {
            score += colorProfileBonus(item, colorProfile);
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

    private static double colorProfileBonus(FoodCatalogItem item, ImageColorProfile profile) {
        double bonus = 0.0;
        if (profile.greenRatio >= 0.24f
                && (item.category == FoodCategory.VEGGIE_FRUIT
                || item.labels.contains("salad") || item.labels.contains("green"))) {
            bonus += 0.38;
        }
        if (profile.warmRedRatio >= 0.26f
                && (item.labels.contains("tomato") || item.labels.contains("salsa")
                || item.labels.contains("pizza") || item.labels.contains("strawberry"))) {
            bonus += 0.28;
        }
        if (profile.darkRatio >= 0.35f
                && (item.labels.contains("coffee") || item.labels.contains("chocolate")
                || item.labels.contains("steak") || item.labels.contains("bean"))) {
            bonus += 0.26;
        }
        if (profile.brightNeutralRatio >= 0.38f
                && (item.category == FoodCategory.DAIRY || item.labels.contains("rice")
                || item.labels.contains("egg") || item.labels.contains("oatmeal"))) {
            bonus += 0.24;
        }
        if (profile.goldenBrownRatio >= 0.30f
                && (item.category == FoodCategory.MEAL || item.category == FoodCategory.PROTEIN
                || item.labels.contains("bread") || item.labels.contains("chicken"))) {
            bonus += 0.20;
        }
        return bonus;
    }

    @NonNull
    public static List<FoodCatalogItem> searchByText(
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
                int lenCmp = Integer.compare(
                        a.item.getLocalizedName(english).length(),
                        b.item.getLocalizedName(english).length());
                if (lenCmp != 0) {
                    return lenCmp;
                }
                return 0;
            }
        });

        List<FoodCatalogItem> result = new ArrayList<>(Math.min(limit, scored.size()));
        for (int i = 0; i < scored.size() && result.size() < limit; i++) {
            result.add(scored.get(i).item);
        }
        return result;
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
        public static ImageColorProfile extractFromBitmap(@NonNull Bitmap bitmap) {
            Bitmap sample = Bitmap.createScaledBitmap(bitmap, 24, 24, true);
            int total = 24 * 24;
            int green = 0;
            int warmRed = 0;
            int golden = 0;
            int dark = 0;
            int brightNeutral = 0;
            float[] hsv = new float[3];
            try {
                for (int y = 0; y < 24; y++) {
                    for (int x = 0; x < 24; x++) {
                        int pixel = sample.getPixel(x, y);
                        Color.colorToHSV(pixel, hsv);
                        float h = hsv[0];
                        float s = hsv[1];
                        float v = hsv[2];
                        if (v < 0.25f) {
                            dark++;
                        } else if (s < 0.16f && v > 0.72f) {
                            brightNeutral++;
                        } else if (h >= 68f && h <= 165f && s >= 0.20f) {
                            green++;
                        } else if ((h < 22f || h > 340f) && s >= 0.28f) {
                            warmRed++;
                        } else if (h >= 22f && h < 68f && s >= 0.22f) {
                            golden++;
                        }
                    }
                }
            } finally {
                if (sample != bitmap && !sample.isRecycled()) {
                    sample.recycle();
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
