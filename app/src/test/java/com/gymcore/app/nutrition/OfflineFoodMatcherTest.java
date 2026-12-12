package com.gymcore.app.nutrition;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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
    public void loadsAtLeast250UniqueBilingualFoodsCoveringAllVectorCategories() {
        assertTrue("Expected >= 250 items, got " + catalog.size(), catalog.size() >= 250);

        Set<String> ids = new HashSet<>();
        EnumSet<FoodCategory> seenCategories = EnumSet.noneOf(FoodCategory.class);
        for (FoodCatalogItem item : catalog) {
            assertTrue("Duplicate id: " + item.id, ids.add(item.id));
            assertFalse("Empty ES name on " + item.id, item.nameEs.trim().isEmpty());
            assertFalse("Empty EN name on " + item.id, item.nameEn.trim().isEmpty());
            assertFalse("Empty labels on " + item.id, item.labels.isEmpty());
            assertTrue("Non-positive serving grams on " + item.id, item.servingGrams > 0);
            assertTrue("Negative calories on " + item.id, item.calories >= 0);
            assertTrue("Negative protein on " + item.id, item.proteinGrams >= 0.0);
            assertTrue("Negative carbs on " + item.id, item.carbsGrams >= 0.0);
            assertTrue("Negative fat on " + item.id, item.fatGrams >= 0.0);
            seenCategories.add(item.category);
        }

        assertEquals("Expected all 7 FoodCategory values to be present",
                EnumSet.allOf(FoodCategory.class), seenCategories);
    }

    @Test
    public void matchesMlKitVisualLabelsToAccurateTop3Foods() {
        // Banana photo
        List<FoodCatalogItem> bananaMatches = OfflineFoodMatcher.matchVisualLabels(
                catalog,
                Arrays.asList(
                        new OfflineFoodMatcher.VisualLabel("Banana", 0.94f),
                        new OfflineFoodMatcher.VisualLabel("Fruit", 0.89f),
                        new OfflineFoodMatcher.VisualLabel("Food", 0.96f)
                ),
                3
        );
        assertEquals(3, bananaMatches.size());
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
                3
        );
        assertEquals(3, bowlMatches.size());
        assertEquals("chicken_rice_broccoli", bowlMatches.get(0).id);

        // Tacos photo
        List<FoodCatalogItem> tacoMatches = OfflineFoodMatcher.matchVisualLabels(
                catalog,
                Arrays.asList(
                        new OfflineFoodMatcher.VisualLabel("Taco", 0.91f),
                        new OfflineFoodMatcher.VisualLabel("Mexican", 0.78f),
                        new OfflineFoodMatcher.VisualLabel("Dish", 0.90f)
                ),
                3
        );
        assertEquals(3, tacoMatches.size());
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
                3
        );
        assertEquals(3, coffeeMatches.size());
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
                3
        );
        assertEquals(3, noiseOnly.size());

        List<FoodCatalogItem> empty = OfflineFoodMatcher.matchVisualLabels(
                catalog, Collections.emptyList(), 3);
        assertEquals(3, empty.size());
    }

    @Test
    public void searchesBilinguallyAndAccentInsensitivelyOffline() {
        List<FoodCatalogItem> spanishAccentFree = OfflineFoodMatcher.searchByText(
                catalog, "platano", false, 5);
        assertFalse(spanishAccentFree.isEmpty());
        assertEquals("banana", spanishAccentFree.get(0).id);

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

        // Verify MacroRingView calorie-weighted percentage distribution sums to 100%
        MacroRingView.MacroPercentages pct = MacroRingView.computePercentages(
                large.proteinGrams, large.carbsGrams, large.fatGrams);
        assertEquals(100, pct.proteinPercent + pct.carbsPercent + pct.fatPercent);
        assertTrue(pct.proteinPercent > 0);
        assertTrue(pct.carbsPercent > 0);
        assertTrue(pct.fatPercent > 0);
    }
}
