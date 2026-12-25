package com.gymcore.app.nutrition

import com.gymcore.app.ui.view.MacroRingView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Paths
import java.util.EnumSet

class OfflineFoodMatcherTest {

    companion object {
        private lateinit var catalog: List<FoodCatalogItem>

        @JvmStatic
        @BeforeClass
        fun loadCatalogFromAssets() {
            var dbPath = Paths.get("src", "main", "assets", OfflineFoodMatcher.CATALOG_ASSET_PATH)
            if (!Files.exists(dbPath)) {
                dbPath = Paths.get("app", "src", "main", "assets", OfflineFoodMatcher.CATALOG_ASSET_PATH)
            }
            assertTrue("Missing foods_nutrition_db.json asset", Files.exists(dbPath))
            val json = String(Files.readAllBytes(dbPath), StandardCharsets.UTF_8)
            catalog = OfflineFoodMatcher.parseCatalog(json)
        }
    }

    @Test
    fun loadsAtLeast350UniqueBilingualFoodsCoveringAllCategoriesAndColorProfiles() {
        assertTrue("Expected >= 350 items, got ${catalog.size}", catalog.size >= 350)

        val ids = HashSet<String>()
        val seenCategories = EnumSet.noneOf(FoodCategory::class.java)
        val seenColorProfiles = EnumSet.noneOf(FoodColorProfile::class.java)
        for (item in catalog) {
            assertTrue("Duplicate id: ${item.id}", ids.add(item.id))
            assertFalse("Empty ES name on ${item.id}", item.nameEs.trim().isEmpty())
            assertFalse("Empty EN name on ${item.id}", item.nameEn.trim().isEmpty())
            assertFalse("Empty labels on ${item.id}", item.labels.isEmpty())
            assertNotNull("Missing colorProfile on ${item.id}", item.colorProfile)
            assertTrue("Non-positive serving grams on ${item.id}", item.servingGrams > 0)
            assertTrue("Negative calories on ${item.id}", item.calories >= 0)
            assertTrue("Negative protein on ${item.id}", item.proteinGrams >= 0.0)
            assertTrue("Negative carbs on ${item.id}", item.carbsGrams >= 0.0)
            assertTrue("Negative fat on ${item.id}", item.fatGrams >= 0.0)
            seenCategories.add(item.category)
            seenColorProfiles.add(item.colorProfile)
        }

        assertEquals("Expected all 7 FoodCategory values to be present", EnumSet.allOf(FoodCategory::class.java), seenCategories)
        assertEquals("Expected all 7 FoodColorProfile values to be present", EnumSet.allOf(FoodColorProfile::class.java), seenColorProfiles)
    }

    @Test
    fun disambiguatesMexicanEnchiladasVsMolletesUsingCentralHsvColorProfile() {
        val genericSauceLabels = listOf(
            OfflineFoodMatcher.VisualLabel("Dish", 0.94f),
            OfflineFoodMatcher.VisualLabel("Sauce", 0.86f),
            OfflineFoodMatcher.VisualLabel("Cheese", 0.80f),
            OfflineFoodMatcher.VisualLabel("Mexican", 0.72f),
            OfflineFoodMatcher.VisualLabel("Food", 0.95f)
        )

        val redSaucePhoto = OfflineFoodMatcher.ImageColorProfile(0.04f, 0.44f, 0.14f, 0.06f, 0.18f)
        val redMatches = OfflineFoodMatcher.matchVisualLabels(catalog, genericSauceLabels, redSaucePhoto, 5)
        assertEquals(5, redMatches.size)
        assertEquals(FoodColorProfile.RED_SAUCE, redMatches[0].colorProfile)
        assertFalse("Red sauce photo should not pick Molletes first", redMatches[0].id.contains("molletes"))

        val greenSaucePhoto = OfflineFoodMatcher.ImageColorProfile(0.42f, 0.04f, 0.12f, 0.05f, 0.22f)
        val greenMatches = OfflineFoodMatcher.matchVisualLabels(catalog, genericSauceLabels, greenSaucePhoto, 5)
        assertEquals(5, greenMatches.size)
        assertEquals(FoodColorProfile.GREEN_SAUCE, greenMatches[0].colorProfile)

        val molletesLabels = listOf(
            OfflineFoodMatcher.VisualLabel("Bread", 0.88f),
            OfflineFoodMatcher.VisualLabel("Bean", 0.82f),
            OfflineFoodMatcher.VisualLabel("Cheese", 0.80f),
            OfflineFoodMatcher.VisualLabel("Dish", 0.92f)
        )
        val brownBeanPhoto = OfflineFoodMatcher.ImageColorProfile(0.05f, 0.06f, 0.24f, 0.44f, 0.12f)
        val molleteMatches = OfflineFoodMatcher.matchVisualLabels(catalog, molletesLabels, brownBeanPhoto, 5)
        assertEquals(5, molleteMatches.size)
        assertTrue("Expected Molletes in top match, got ${molleteMatches[0].id}", molleteMatches[0].id.contains("molletes"))
    }

    @Test
    fun hsvSampleClassifierSeparatesRedGreenBrownGoldenAndWhite() {
        val redSamples = Array(10) { floatArrayOf(10f, 0.75f, 0.72f) }
        val red = OfflineFoodMatcher.ImageColorProfile.fromHsvPixels(redSamples)
        assertEquals(FoodColorProfile.RED_SAUCE, red.dominantColorProfile(true))

        val greenSamples = Array(10) { floatArrayOf(95f, 0.55f, 0.58f) }
        val green = OfflineFoodMatcher.ImageColorProfile.fromHsvPixels(greenSamples)
        assertEquals(FoodColorProfile.GREEN_SAUCE, green.dominantColorProfile(true))
        assertEquals(FoodColorProfile.FRESH_GREEN, green.dominantColorProfile(false))

        val brownSamples = Array(10) { floatArrayOf(24f, 0.52f, 0.28f) }
        val brown = OfflineFoodMatcher.ImageColorProfile.fromHsvPixels(brownSamples)
        assertEquals(FoodColorProfile.BROWN_BEAN_MEAT, brown.dominantColorProfile(false))

        val goldenSamples = Array(10) { floatArrayOf(38f, 0.52f, 0.78f) }
        val golden = OfflineFoodMatcher.ImageColorProfile.fromHsvPixels(goldenSamples)
        assertEquals(FoodColorProfile.GOLDEN_BAKED, golden.dominantColorProfile(false))

        val whiteSamples = Array(10) { floatArrayOf(0f, 0.05f, 0.94f) }
        val white = OfflineFoodMatcher.ImageColorProfile.fromHsvPixels(whiteSamples)
        assertEquals(FoodColorProfile.WHITE_DAIRY, white.dominantColorProfile(false))
    }

    @Test
    fun matchesMlKitVisualLabelsToAccurateTop5Foods() {
        val bananaMatches = OfflineFoodMatcher.matchVisualLabels(
            catalog,
            listOf(
                OfflineFoodMatcher.VisualLabel("Banana", 0.94f),
                OfflineFoodMatcher.VisualLabel("Fruit", 0.89f),
                OfflineFoodMatcher.VisualLabel("Food", 0.96f)
            ),
            5
        )
        assertEquals(5, bananaMatches.size)
        assertEquals("banana", bananaMatches[0].id)

        val bowlMatches = OfflineFoodMatcher.matchVisualLabels(
            catalog,
            listOf(
                OfflineFoodMatcher.VisualLabel("Chicken", 0.88f),
                OfflineFoodMatcher.VisualLabel("Rice", 0.84f),
                OfflineFoodMatcher.VisualLabel("Broccoli", 0.80f),
                OfflineFoodMatcher.VisualLabel("Dish", 0.92f)
            ),
            5
        )
        assertEquals(5, bowlMatches.size)
        assertEquals("chicken_rice_broccoli", bowlMatches[0].id)

        val tacoMatches = OfflineFoodMatcher.matchVisualLabels(
            catalog,
            listOf(
                OfflineFoodMatcher.VisualLabel("Taco", 0.91f),
                OfflineFoodMatcher.VisualLabel("Mexican", 0.78f),
                OfflineFoodMatcher.VisualLabel("Dish", 0.90f)
            ),
            5
        )
        assertEquals(5, tacoMatches.size)
        assertTrue("Expected top match to be tacos, got ${tacoMatches[0].id}", tacoMatches[0].id.contains("taco"))

        val coffeeMatches = OfflineFoodMatcher.matchVisualLabels(
            catalog,
            listOf(
                OfflineFoodMatcher.VisualLabel("Coffee", 0.93f),
                OfflineFoodMatcher.VisualLabel("Cup", 0.88f),
                OfflineFoodMatcher.VisualLabel("Drink", 0.90f)
            ),
            5
        )
        assertEquals(5, coffeeMatches.size)
        assertEquals(FoodCategory.DRINK, coffeeMatches[0].category)
    }

    @Test
    fun fallsBackGracefullyWhenOnlyTablewareOrEmptyLabelsAreDetected() {
        val noiseOnly = OfflineFoodMatcher.matchVisualLabels(
            catalog,
            listOf(
                OfflineFoodMatcher.VisualLabel("Plate", 0.95f),
                OfflineFoodMatcher.VisualLabel("Tableware", 0.92f),
                OfflineFoodMatcher.VisualLabel("Fork", 0.80f)
            ),
            5
        )
        assertEquals(5, noiseOnly.size)

        val empty = OfflineFoodMatcher.matchVisualLabels(catalog, emptyList(), 5)
        assertEquals(5, empty.size)
    }

    @Test
    fun searchesBilinguallyAndAccentInsensitivelyOffline() {
        val spanishAccentFree = OfflineFoodMatcher.searchByText(catalog, "platano", false, 5)
        assertFalse(spanishAccentFree.isEmpty())
        assertEquals("banana", spanishAccentFree[0].id)

        val enchiladasRojas = OfflineFoodMatcher.searchByText(catalog, "enchiladas rojas", false, 5)
        assertFalse(enchiladasRojas.isEmpty())
        assertEquals("enchiladas_rojas_pollo", enchiladasRojas[0].id)

        val spanishDish = OfflineFoodMatcher.searchByText(catalog, "tacos al pastor", false, 5)
        assertFalse(spanishDish.isEmpty())
        assertEquals("tacos_al_pastor", spanishDish[0].id)

        val englishQuery = OfflineFoodMatcher.searchByText(catalog, "greek yogurt", true, 5)
        assertFalse(englishQuery.isEmpty())
        assertEquals("greek_yogurt_plain", englishQuery[0].id)
    }

    @Test
    fun scalesPortionMacrosProportionallyAndComputesMacroRingPercentages() {
        val sample = FoodCatalogItem(
            "test_chicken_bowl", "Pollo con arroz", "Chicken & rice",
            FoodCategory.MEAL, FoodColorProfile.FRESH_GREEN,
            400, "1 plato (400 g)", "1 plate (400 g)",
            500, 45.0, 55.0, 10.0, listOf("chicken", "rice")
        )

        val small = sample.scaleByMultiplier(0.5)
        assertEquals(200, small.grams)
        assertEquals(250, small.calories)
        assertEquals(22.5, small.proteinGrams, 0.01)
        assertEquals(27.5, small.carbsGrams, 0.01)
        assertEquals(5.0, small.fatGrams, 0.01)

        val large = sample.scaleByMultiplier(1.5)
        assertEquals(600, large.grams)
        assertEquals(750, large.calories)
        assertEquals(67.5, large.proteinGrams, 0.01)
        assertEquals(82.5, large.carbsGrams, 0.01)
        assertEquals(15.0, large.fatGrams, 0.01)

        val triple = sample.scaleByMultiplier(3.0)
        assertEquals(1200, triple.grams)
        assertEquals(1500, triple.calories)
        assertEquals(135.0, triple.proteinGrams, 0.01)
        assertEquals(165.0, triple.carbsGrams, 0.01)
        assertEquals(30.0, triple.fatGrams, 0.01)

        val pct = MacroRingView.computePercentages(large.proteinGrams, large.carbsGrams, large.fatGrams)
        assertEquals(100, pct.proteinPercent + pct.carbsPercent + pct.fatPercent)
        assertTrue(pct.proteinPercent > 0)
        assertTrue(pct.carbsPercent > 0)
        assertTrue(pct.fatPercent > 0)
    }

    @Test
    fun marksResultUncertainForNonFoodOrLowConfidenceLabelsWithoutInventingMacros() {
        val strongRedHsv = OfflineFoodMatcher.ImageColorProfile(0.02f, 0.70f, 0.05f, 0.05f, 0.05f)

        val nonFoodResult = OfflineFoodMatcher.analyzeVisualLabels(
            catalog,
            listOf(
                OfflineFoodMatcher.VisualLabel("Keyboard", 0.94f),
                OfflineFoodMatcher.VisualLabel("Electronics", 0.91f),
                OfflineFoodMatcher.VisualLabel("Furniture", 0.85f)
            ),
            strongRedHsv,
            false
        )
        assertTrue("Non-food photo must be marked uncertain", nonFoodResult.isUncertain)
        assertEquals("", nonFoodResult.foodName)
        assertEquals(0, nonFoodResult.calories)
        assertEquals(0.0, nonFoodResult.proteinGrams, 0.001)
        assertEquals(0.0, nonFoodResult.carbsGrams, 0.001)
        assertEquals(0.0, nonFoodResult.fatGrams, 0.001)
        assertTrue("Uncertain non-food photo must not invent candidate dishes", nonFoodResult.topMatches.isEmpty())

        val containerOnly = OfflineFoodMatcher.analyzeVisualLabels(
            catalog,
            listOf(
                OfflineFoodMatcher.VisualLabel("Cup", 0.92f),
                OfflineFoodMatcher.VisualLabel("Tableware", 0.88f)
            ),
            null,
            true
        )
        assertTrue("Empty mug/tableware must be marked uncertain", containerOnly.isUncertain)
        assertEquals(0, containerOnly.calories)

        val lowConfidence = OfflineFoodMatcher.analyzeVisualLabels(
            catalog,
            listOf(
                OfflineFoodMatcher.VisualLabel("Food", 0.50f),
                OfflineFoodMatcher.VisualLabel("Dish", 0.48f)
            ),
            strongRedHsv,
            false
        )
        assertTrue("Low-confidence food labels (< 0.55f) must be uncertain", lowConfidence.isUncertain)
        assertEquals(0, lowConfidence.calories)

        val confidentDish = OfflineFoodMatcher.analyzeVisualLabels(
            catalog,
            listOf(
                OfflineFoodMatcher.VisualLabel("Dish", 0.82f),
                OfflineFoodMatcher.VisualLabel("Sauce", 0.72f),
                OfflineFoodMatcher.VisualLabel("Cheese", 0.68f),
                OfflineFoodMatcher.VisualLabel("Mexican", 0.65f)
            ),
            strongRedHsv,
            false
        )
        assertFalse("Clear food dish must not be uncertain", confidentDish.isUncertain)
        assertFalse(confidentDish.foodName.trim().isEmpty())
        assertTrue(confidentDish.calories > 0)
        assertFalse(confidentDish.topMatches.isEmpty())
    }
}
