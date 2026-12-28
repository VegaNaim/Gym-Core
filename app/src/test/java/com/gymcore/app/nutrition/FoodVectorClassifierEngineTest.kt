package com.gymcore.app.nutrition

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

class FoodVectorClassifierEngineTest {

    private fun testCatalog(): List<FoodCatalogItem> = listOf(
        FoodCatalogItem(
            "enchiladas_rojas_pollo", "Enchiladas rojas de pollo (3 pzas)", "Red chicken enchiladas (3 pcs)",
            FoodCategory.MEAL, FoodColorProfile.RED_SAUCE, 280, "3 piezas", "3 pcs",
            490, 28.0, 42.0, 22.0, listOf("enchiladas", "enchiladas rojas", "red enchiladas")
        ),
        FoodCatalogItem(
            "enchiladas_verdes", "Enchiladas verdes de pollo (3 pzas)", "Green chicken enchiladas (3 pcs)",
            FoodCategory.MEAL, FoodColorProfile.GREEN_SAUCE, 280, "3 piezas", "3 pcs",
            470, 27.0, 40.0, 21.0, listOf("enchiladas verdes", "green enchiladas")
        ),
        FoodCatalogItem(
            "enchiladas_mole", "Enmoladas / Enchiladas de mole (3 pzas)", "Mole chicken enchiladas (3 pcs)",
            FoodCategory.MEAL, FoodColorProfile.BROWN_BEAN_MEAT, 290, "3 piezas", "3 pcs",
            540, 26.0, 46.0, 26.0, listOf("enmoladas", "mole")
        ),
        FoodCatalogItem(
            "tacos_al_pastor", "Tacos al pastor (3 piezas)", "Tacos al pastor (3 pcs)",
            FoodCategory.MEAL, FoodColorProfile.RED_SAUCE, 210, "3 tacos", "3 tacos",
            420, 24.0, 38.0, 18.0, listOf("tacos", "tacos al pastor")
        ),
        FoodCatalogItem(
            "cheeseburger", "Hamburguesa clásica con queso", "Classic cheeseburger",
            FoodCategory.MEAL, FoodColorProfile.GOLDEN_BAKED, 230, "1 pieza", "1 burger",
            520, 28.0, 42.0, 26.0, listOf("hamburger", "cheeseburger", "hamburguesa")
        ),
        FoodCatalogItem(
            "salmon_avocado_sushi", "Sushi de salmón y aguacate (8 pzas)", "Salmon avocado sushi roll (8 pcs)",
            FoodCategory.MEAL, FoodColorProfile.RED_SAUCE, 220, "8 piezas", "8 pcs",
            360, 18.0, 44.0, 12.0, listOf("sushi", "salmon sushi")
        ),
        FoodCatalogItem(
            "california_sushi_roll", "Rollo de sushi California (8 pzas)", "California sushi roll (8 pcs)",
            FoodCategory.MEAL, FoodColorProfile.WHITE_DAIRY, 220, "8 piezas", "8 pcs",
            310, 10.0, 48.0, 8.0, listOf("california roll", "sushi")
        )
    )

    private fun solidArgbPixels(r: Int, g: Int, b: Int, count: Int = 36 * 36): IntArray {
        val px = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        return IntArray(count) { px }
    }

    @Test
    fun bundledAiyFoodV1AssetsExistAndContainExpectedClasses() {
        val modelFile = File("src/main/assets/models/aiy_vision_classifier_food_V1.tflite")
        val csvFile = File("src/main/assets/models/aiy_food_V1_labelmap.csv")
        assertTrue("AIY Food V1 .tflite must be bundled", modelFile.exists() && modelFile.length() > 15_000_000L)
        assertTrue("AIY Food V1 labelmap CSV must be bundled", csvFile.exists() && csvFile.length() > 20_000L)

        val labels = BufferedReader(InputStreamReader(FileInputStream(csvFile), StandardCharsets.UTF_8)).use {
            FoodVectorClassifierEngine.parseLabelMapCsv(it)
        }
        assertTrue("Expected >= 2000 AIY food classes, got ${labels.size}", labels.size >= 2000)
        assertEquals("__background__", labels[0])
        assertTrue(labels.any { it.equals("Enchilada", ignoreCase = true) })
        assertTrue(labels.any { it.equals("Taco", ignoreCase = true) })
        assertTrue(labels.any { it.equals("Hamburger", ignoreCase = true) })
        assertTrue(labels.any { it.equals("Sushi", ignoreCase = true) })
    }

    @Test
    fun disambiguatesRedAndGreenEnchiladasUsingVisualHsvVector() {
        val catalog = testCatalog()
        val preds = listOf(FoodVectorClassifierEngine.AiyPrediction(1690, "Enchilada", 0.72))

        // Red-sauce plate (enchiladas rojas) -> must pick enchiladas_rojas_pollo, NOT sushi or green
        val redVector = FoodVectorClassifierEngine.extractVisualVectorFromArgb(
            solidArgbPixels(195, 42, 30), 36, 36
        )
        val redResult = FoodVectorClassifierEngine.buildAnalysisResult(preds, 0.02, redVector, catalog, english = false)
        assertFalse(redResult.isUncertain)
        assertEquals("enchiladas_rojas_pollo", redResult.topMatches[0].id)
        assertEquals(FoodVisionEngine.EngineType.VECTOR_FOOD_CLASSIFIER, redResult.engineType)

        // Green-sauce plate (enchiladas verdes) -> must pick enchiladas_verdes
        val greenVector = FoodVectorClassifierEngine.extractVisualVectorFromArgb(
            solidArgbPixels(55, 145, 58), 36, 36
        )
        val greenResult = FoodVectorClassifierEngine.buildAnalysisResult(preds, 0.02, greenVector, catalog, english = false)
        assertFalse(greenResult.isUncertain)
        assertEquals("enchiladas_verdes", greenResult.topMatches[0].id)
    }

    @Test
    fun mapsTacoHamburgerAndSushiCorrectly() {
        val catalog = testCatalog()
        val goldenVector = FoodVectorClassifierEngine.extractVisualVectorFromArgb(
            solidArgbPixels(215, 170, 75), 36, 36
        )
        val whiteVector = FoodVectorClassifierEngine.extractVisualVectorFromArgb(
            solidArgbPixels(240, 238, 232), 36, 36
        )
        val redVector = FoodVectorClassifierEngine.extractVisualVectorFromArgb(
            solidArgbPixels(205, 55, 40), 36, 36
        )

        val tacoRes = FoodVectorClassifierEngine.buildAnalysisResult(
            listOf(FoodVectorClassifierEngine.AiyPrediction(1274, "Taco", 0.68)),
            0.03, redVector, catalog, english = false
        )
        assertEquals("tacos_al_pastor", tacoRes.topMatches[0].id)

        val burgerRes = FoodVectorClassifierEngine.buildAnalysisResult(
            listOf(FoodVectorClassifierEngine.AiyPrediction(1621, "Hamburger", 0.74)),
            0.01, goldenVector, catalog, english = true
        )
        assertEquals("cheeseburger", burgerRes.topMatches[0].id)

        val sushiRes = FoodVectorClassifierEngine.buildAnalysisResult(
            listOf(FoodVectorClassifierEngine.AiyPrediction(1234, "Sushi", 0.71)),
            0.02, whiteVector, catalog, english = true
        )
        assertEquals("california_sushi_roll", sushiRes.topMatches[0].id)
    }

    @Test
    fun cosineSimilarityAndStrictLowConfidenceRejectionWork() {
        val a = floatArrayOf(0.8f, 0.2f, 0.0f)
        val b = floatArrayOf(0.8f, 0.2f, 0.0f)
        val c = floatArrayOf(0.0f, 0.0f, 1.0f)
        assertEquals(1.0, FoodVectorClassifierEngine.cosineSimilarity(a, b), 1e-6)
        assertEquals(0.0, FoodVectorClassifierEngine.cosineSimilarity(a, c), 1e-6)

        val catalog = testCatalog()
        val neutralVector = FoodVectorClassifierEngine.extractVisualVectorFromArgb(
            solidArgbPixels(120, 120, 120), 36, 36
        )
        // Non-food / background dominant photo must return uncertain with 0 kcal
        val uncertain = FoodVectorClassifierEngine.buildAnalysisResult(
            listOf(FoodVectorClassifierEngine.AiyPrediction(1234, "Sushi", 0.12)),
            backgroundProb = 0.65,
            visualVector = neutralVector,
            catalog = catalog,
            english = false
        )
        assertTrue("Background-dominant image must be marked uncertain", uncertain.isUncertain)
        assertEquals(0, uncertain.calories)
        assertTrue(uncertain.foodName.contains("No estoy seguro", ignoreCase = true))
    }
}
