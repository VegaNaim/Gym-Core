package com.gymcore.app.nutrition;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.gymcore.app.ui.view.MacroRingView;

import org.junit.BeforeClass;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class OfflineFoodMatcherTest {

    private static List<FoodCatalogItem> catalog;

    @BeforeClass
    public static void loadCatalogFromAssets() throws Exception {
        Path dbPath = Paths.get("src", "main", "assets", OfflineFoodMatcher.CATALOG_ASSET_PATH);
        if (!Files.exists(dbPath)) {
            dbPath = Paths.get("app", "src", "main", "assets", OfflineFoodMatcher.CATALOG_ASSET_PATH);
        }
        assertTrue("Missing foods_nutrition_db.json asset", Files.exists(dbPath));
        String json = new String(Files.readAllBytes(dbPath), StandardCharsets.UTF_8);
        catalog = OfflineFoodMatcher.parseCatalog(json);
    }

    @Test
    public void loadsAtLeast350UniqueBilingualFoodsCoveringAllCategoriesAndColorProfiles() {
        assertTrue("Expected >= 350 items, got " + catalog.size(), catalog.size() >= 350);

        Set<String> ids = new HashSet<>();
        EnumSet<FoodCategory> seenCategories = EnumSet.noneOf(FoodCategory.class);
        EnumSet<FoodColorProfile> seenColorProfiles = EnumSet.noneOf(FoodColorProfile.class);
        for (FoodCatalogItem item : catalog) {
            assertTrue("Duplicate id: " + item.id, ids.add(item.id));
            assertFalse("Empty ES name on " + item.id, item.nameEs.trim().isEmpty());
            assertFalse("Empty EN name on " + item.id, item.nameEn.trim().isEmpty());
            assertFalse("Empty labels on " + item.id, item.labels.isEmpty());
            assertNotNull("Missing colorProfile on " + item.id, item.colorProfile);
            assertTrue("Non-positive serving grams on " + item.id, item.servingGrams > 0);
            assertTrue("Negative calories on " + item.id, item.calories >= 0);
            assertTrue("Negative protein on " + item.id, item.proteinGrams >= 0.0);
            assertTrue("Negative carbs on " + item.id, item.carbsGrams >= 0.0);
            assertTrue("Negative fat on " + item.id, item.fatGrams >= 0.0);
            seenCategories.add(item.category);
            seenColorProfiles.add(item.colorProfile);
        }

        assertEquals("Expected all 7 FoodCategory values to be present",
                EnumSet.allOf(FoodCategory.class), seenCategories);
        assertEquals("Expected all 7 FoodColorProfile values to be present",
                EnumSet.allOf(FoodColorProfile.class), seenColorProfiles);
    }

    @Test
    public void disambiguatesMexicanEnchiladasVsMolletesUsingCentralHsvColorProfile() {
        // Generic ML Kit labels that previously confused Enchiladas with Molletes
        List<OfflineFoodMatcher.VisualLabel> genericSauceLabels = Arrays.asList(
                new OfflineFoodMatcher.VisualLabel("Dish", 0.94f),
                new OfflineFoodMatcher.VisualLabel("Sauce", 0.86f),
                new OfflineFoodMatcher.VisualLabel("Cheese", 0.80f),
                new OfflineFoodMatcher.VisualLabel("Mexican", 0.72f),
                new OfflineFoodMatcher.VisualLabel("Food", 0.95f)
        );

        // Red-sauce HSV profile -> Red Enchiladas / Red-sauce Mexican dish must win over Molletes
        OfflineFoodMatcher.ImageColorProfile redSaucePhoto =
                new OfflineFoodMatcher.ImageColorProfile(0.04f, 0.44f, 0.14f, 0.06f, 0.18f);
        List<FoodCatalogItem> redMatches = OfflineFoodMatcher.matchVisualLabels(
                catalog, genericSauceLabels, redSaucePhoto, 5);
        assertEquals(5, redMatches.size());
        assertEquals(FoodColorProfile.RED_SAUCE, redMatches.get(0).colorProfile);
        assertFalse("Red sauce photo should not pick Molletes first",
                redMatches.get(0).id.contains("molletes"));

        // Green-sauce HSV profile -> Enchiladas verdes / Chilaquiles verdes must win
        OfflineFoodMatcher.ImageColorProfile greenSaucePhoto =
                new OfflineFoodMatcher.ImageColorProfile(0.42f, 0.04f, 0.12f, 0.05f, 0.22f);
        List<FoodCatalogItem> greenMatches = OfflineFoodMatcher.matchVisualLabels(
                catalog, genericSauceLabels, greenSaucePhoto, 5);
        assertEquals(5, greenMatches.size());
        assertEquals(FoodColorProfile.GREEN_SAUCE, greenMatches.get(0).colorProfile);

        // Brown bean + bread labels + dark brown HSV profile -> Molletes must win
        List<OfflineFoodMatcher.VisualLabel> molletesLabels = Arrays.asList(
                new OfflineFoodMatcher.VisualLabel("Bread", 0.88f),
                new OfflineFoodMatcher.VisualLabel("Bean", 0.82f),
                new OfflineFoodMatcher.VisualLabel("Cheese", 0.80f),
                new OfflineFoodMatcher.VisualLabel("Dish", 0.92f)
        );
        OfflineFoodMatcher.ImageColorProfile brownBeanPhoto =
                new OfflineFoodMatcher.ImageColorProfile(0.05f, 0.06f, 0.24f, 0.44f, 0.12f);
        List<FoodCatalogItem> molleteMatches = OfflineFoodMatcher.matchVisualLabels(
                catalog, molletesLabels, brownBeanPhoto, 5);
        assertEquals(5, molleteMatches.size());
        assertTrue("Expected Molletes in top match, got " + molleteMatches.get(0).id,
                molleteMatches.get(0).id.contains("molletes"));
    }

    @Test
    public void hsvSampleClassifierSeparatesRedGreenBrownGoldenAndWhite() {
        float[][] redSamples = new float[10][3];
        for (int i = 0; i < 10; i++) redSamples[i] = new float[]{10f, 0.75f, 0.72f};
        OfflineFoodMatcher.ImageColorProfile red = OfflineFoodMatcher.ImageColorProfile.fromHsvPixels(redSamples);
        assertEquals(FoodColorProfile.RED_SAUCE, red.dominantColorProfile(true));

        float[][] greenSamples = new float[10][3];
        for (int i = 0; i < 10; i++) greenSamples[i] = new float[]{95f, 0.55f, 0.58f};
        OfflineFoodMatcher.ImageColorProfile green = OfflineFoodMatcher.ImageColorProfile.fromHsvPixels(greenSamples);
        assertEquals(FoodColorProfile.GREEN_SAUCE, green.dominantColorProfile(true));
        assertEquals(FoodColorProfile.FRESH_GREEN, green.dominantColorProfile(false));

        float[][] brownSamples = new float[10][3];
        for (int i = 0; i < 10; i++) brownSamples[i] = new float[]{24f, 0.52f, 0.28f};
        OfflineFoodMatcher.ImageColorProfile brown = OfflineFoodMatcher.ImageColorProfile.fromHsvPixels(brownSamples);
        assertEquals(FoodColorProfile.BROWN_BEAN_MEAT, brown.dominantColorProfile(false));

        float[][] goldenSamples = new float[10][3];
        for (int i = 0; i < 10; i++) goldenSamples[i] = new float[]{38f, 0.52f, 0.78f};
        OfflineFoodMatcher.ImageColorProfile golden = OfflineFoodMatcher.ImageColorProfile.fromHsvPixels(goldenSamples);
        assertEquals(FoodColorProfile.GOLDEN_BAKED, golden.dominantColorProfile(false));

        float[][] whiteSamples = new float[10][3];
        for (int i = 0; i < 10; i++) whiteSamples[i] = new float[]{0f, 0.05f, 0.94f};
        OfflineFoodMatcher.ImageColorProfile white = OfflineFoodMatcher.ImageColorProfile.fromHsvPixels(whiteSamples);
        assertEquals(FoodColorProfile.WHITE_DAIRY, white.dominantColorProfile(false));
    }

    @Test
    public void matchesMlKitVisualLabelsToAccurateTop5Foods() {
        // Banana photo
        List<FoodCatalogItem> bananaMatches = OfflineFoodMatcher.matchVisualLabels(
                catalog,
                Arrays.asList(
                        new OfflineFoodMatcher.VisualLabel("Banana", 0.94f),
                        new OfflineFoodMatcher.VisualLabel("Fruit", 0.89f),
                        new OfflineFoodMatcher.VisualLabel("Food", 0.96f)
                ),
                5
        );
        assertEquals(5, bananaMatches.size());
        assertEquals("banana", bananaMatches.get(0).id);

        // Composite gym plate: chicken + rice + broccoli
        List<FoodCatalogItem> bowlMatches = OfflineFoodMatcher.matchVisualLabels(
                catalog,
                Arrays.asList(
                        new OfflineFoodMatcher.VisualLabel("Chicken", 0.88f),
                        new OfflineFoodMatcher.VisualLabel("Rice", 0.84f),
                        new OfflineFoodMatcher.VisualLabel("Broccoli", 0.80f),
                        new OfflineFoodMatcher.VisualLabel("Dish", 0.92f)
                ),
                5
        );
        assertEquals(5, bowlMatches.size());
        assertEquals("chicken_rice_broccoli", bowlMatches.get(0).id);

        // Tacos photo
        List<FoodCatalogItem> tacoMatches = OfflineFoodMatcher.matchVisualLabels(
                catalog,
                Arrays.asList(
                        new OfflineFoodMatcher.VisualLabel("Taco", 0.91f),
                        new OfflineFoodMatcher.VisualLabel("Mexican", 0.78f),
                        new OfflineFoodMatcher.VisualLabel("Dish", 0.90f)
                ),
                5
        );
        assertEquals(5, tacoMatches.size());
        assertTrue("Expected top match to be tacos, got " + tacoMatches.get(0).id,
                tacoMatches.get(0).id.contains("taco"));

        // Coffee cup photo
        List<FoodCatalogItem> coffeeMatches = OfflineFoodMatcher.matchVisualLabels(
                catalog,
                Arrays.asList(
                        new OfflineFoodMatcher.VisualLabel("Coffee", 0.93f),
                        new OfflineFoodMatcher.VisualLabel("Cup", 0.88f),
                        new OfflineFoodMatcher.VisualLabel("Drink", 0.90f)
                ),
                5
        );
        assertEquals(5, coffeeMatches.size());
        assertEquals(FoodCategory.DRINK, coffeeMatches.get(0).category);
    }

    @Test
    public void fallsBackGracefullyWhenOnlyTablewareOrEmptyLabelsAreDetected() {
        List<FoodCatalogItem> noiseOnly = OfflineFoodMatcher.matchVisualLabels(
                catalog,
                Arrays.asList(
                        new OfflineFoodMatcher.VisualLabel("Plate", 0.95f),
                        new OfflineFoodMatcher.VisualLabel("Tableware", 0.92f),
                        new OfflineFoodMatcher.VisualLabel("Fork", 0.80f)
                ),
                5
        );
        assertEquals(5, noiseOnly.size());

        List<FoodCatalogItem> empty = OfflineFoodMatcher.matchVisualLabels(
                catalog, Collections.emptyList(), 5);
        assertEquals(5, empty.size());
    }

    @Test
    public void searchesBilinguallyAndAccentInsensitivelyOffline() {
        List<FoodCatalogItem> spanishAccentFree = OfflineFoodMatcher.searchByText(
                catalog, "platano", false, 5);
        assertFalse(spanishAccentFree.isEmpty());
        assertEquals("banana", spanishAccentFree.get(0).id);

        List<FoodCatalogItem> enchiladasRojas = OfflineFoodMatcher.searchByText(
                catalog, "enchiladas rojas", false, 5);
        assertFalse(enchiladasRojas.isEmpty());
        assertEquals("enchiladas_rojas_pollo", enchiladasRojas.get(0).id);

        List<FoodCatalogItem> spanishDish = OfflineFoodMatcher.searchByText(
                catalog, "tacos al pastor", false, 5);
        assertFalse(spanishDish.isEmpty());
        assertEquals("tacos_al_pastor", spanishDish.get(0).id);

        List<FoodCatalogItem> englishQuery = OfflineFoodMatcher.searchByText(
                catalog, "greek yogurt", true, 5);
        assertFalse(englishQuery.isEmpty());
        assertEquals("greek_yogurt_plain", englishQuery.get(0).id);
    }

    @Test
    public void scalesPortionMacrosProportionallyAndComputesMacroRingPercentages() {
        FoodCatalogItem sample = new FoodCatalogItem(
                "test_chicken_bowl",
                "Pollo con arroz",
                "Chicken & rice",
                FoodCategory.MEAL,
                FoodColorProfile.FRESH_GREEN,
                400,
                "1 plato (400 g)",
                "1 plate (400 g)",
                500,
                45.0,
                55.0,
                10.0,
                Arrays.asList("chicken", "rice")
        );

        FoodCatalogItem.ScaledMacros small = sample.scaleByMultiplier(0.5);
        assertEquals(200, small.grams);
        assertEquals(250, small.calories);
        assertEquals(22.5, small.proteinGrams, 0.01);
        assertEquals(27.5, small.carbsGrams, 0.01);
        assertEquals(5.0, small.fatGrams, 0.01);

        FoodCatalogItem.ScaledMacros large = sample.scaleByMultiplier(1.5);
        assertEquals(600, large.grams);
        assertEquals(750, large.calories);
        assertEquals(67.5, large.proteinGrams, 0.01);
        assertEquals(82.5, large.carbsGrams, 0.01);
        assertEquals(15.0, large.fatGrams, 0.01);

        FoodCatalogItem.ScaledMacros triple = sample.scaleByMultiplier(3.0);
        assertEquals(1200, triple.grams);
        assertEquals(1500, triple.calories);
        assertEquals(135.0, triple.proteinGrams, 0.01);
        assertEquals(165.0, triple.carbsGrams, 0.01);
        assertEquals(30.0, triple.fatGrams, 0.01);

        MacroRingView.MacroPercentages pct = MacroRingView.computePercentages(
                large.proteinGrams, large.carbsGrams, large.fatGrams);
        assertEquals(100, pct.proteinPercent + pct.carbsPercent + pct.fatPercent);
        assertTrue(pct.proteinPercent > 0);
        assertTrue(pct.carbsPercent > 0);
        assertTrue(pct.fatPercent > 0);
    }

    @Test
    public void marksResultUncertainForNonFoodOrLowConfidenceLabelsWithoutInventingMacros() {
        OfflineFoodMatcher.ImageColorProfile strongRedHsv =
                new OfflineFoodMatcher.ImageColorProfile(0.02f, 0.70f, 0.05f, 0.05f, 0.05f);

        // 1. Non-food labels (Keyboard, Electronics, Furniture) must always return isUncertain = true
        FoodAnalysisResult nonFoodResult = OfflineFoodMatcher.analyzeVisualLabels(
                catalog,
                Arrays.asList(
                        new OfflineFoodMatcher.VisualLabel("Keyboard", 0.94f),
                        new OfflineFoodMatcher.VisualLabel("Electronics", 0.91f),
                        new OfflineFoodMatcher.VisualLabel("Furniture", 0.85f)
                ),
                strongRedHsv,
                false
        );
        assertTrue("Non-food photo must be marked uncertain", nonFoodResult.isUncertain);
        assertEquals("", nonFoodResult.foodName);
        assertEquals(0, nonFoodResult.calories);
        assertEquals(0.0, nonFoodResult.proteinGrams, 0.001);
        assertEquals(0.0, nonFoodResult.carbsGrams, 0.001);
        assertEquals(0.0, nonFoodResult.fatGrams, 0.001);
        assertTrue("Uncertain non-food photo must not invent candidate dishes",
                nonFoodResult.topMatches.isEmpty());

        // 2. Empty labels or tableware/container-only labels must be uncertain
        FoodAnalysisResult containerOnly = OfflineFoodMatcher.analyzeVisualLabels(
                catalog,
                Arrays.asList(
                        new OfflineFoodMatcher.VisualLabel("Cup", 0.92f),
                        new OfflineFoodMatcher.VisualLabel("Tableware", 0.88f)
                ),
                null,
                true
        );
        assertTrue("Empty mug/tableware must be marked uncertain", containerOnly.isUncertain);
        assertEquals(0, containerOnly.calories);

        // 3. Sub-threshold food labels (< 0.55f) must be uncertain
        FoodAnalysisResult lowConfidence = OfflineFoodMatcher.analyzeVisualLabels(
                catalog,
                Arrays.asList(
                        new OfflineFoodMatcher.VisualLabel("Food", 0.50f),
                        new OfflineFoodMatcher.VisualLabel("Dish", 0.48f)
                ),
                strongRedHsv,
                false
        );
        assertTrue("Low-confidence food labels (< 0.55f) must be uncertain", lowConfidence.isUncertain);
        assertEquals(0, lowConfidence.calories);

        // 4. Genuine food photo with >= 0.55f label + combined score must pass confidently
        FoodAnalysisResult confidentDish = OfflineFoodMatcher.analyzeVisualLabels(
                catalog,
                Arrays.asList(
                        new OfflineFoodMatcher.VisualLabel("Dish", 0.82f),
                        new OfflineFoodMatcher.VisualLabel("Sauce", 0.72f),
                        new OfflineFoodMatcher.VisualLabel("Cheese", 0.68f),
                        new OfflineFoodMatcher.VisualLabel("Mexican", 0.65f)
                ),
                strongRedHsv,
                false
        );
        assertFalse("Clear food dish must not be uncertain", confidentDish.isUncertain);
        assertFalse(confidentDish.foodName.trim().isEmpty());
        assertTrue(confidentDish.calories > 0);
        assertFalse(confidentDish.topMatches.isEmpty());
    }
}
