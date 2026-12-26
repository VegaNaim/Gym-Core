package com.gymcore.app.nutrition

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Paths

class LiteRtMexicanFoodEngineTest {

    companion object {
        private lateinit var catalog: List<FoodCatalogItem>
        private lateinit var manifest: MexicanFoodLabelsManifest

        @JvmStatic
        @BeforeClass
        fun loadRealAssets() {
            var catalogPath = Paths.get("src", "main", "assets", "foods_nutrition_db.json")
            if (!Files.exists(catalogPath)) {
                catalogPath = Paths.get("app", "src", "main", "assets", "foods_nutrition_db.json")
            }
            val catalogJson = String(Files.readAllBytes(catalogPath), StandardCharsets.UTF_8)
            catalog = OfflineFoodMatcher.parseCatalog(catalogJson)
            assertTrue("Catalog should have 350+ items", catalog.size >= 350)

            var manifestPath = Paths.get("src", "main", "assets", "models", "mexican_food_labels.json")
            if (!Files.exists(manifestPath)) {
                manifestPath = Paths.get("app", "src", "main", "assets", "models", "mexican_food_labels.json")
            }
            val manifestJson = String(Files.readAllBytes(manifestPath), StandardCharsets.UTF_8)
            manifest = MexicanFoodLabelsManifest.parseJson(manifestJson)
        }
    }

    @Test
    fun bundledManifestMaps100PercentToRealNutritionCatalogIds() {
        assertEquals(224, manifest.inputSize)
        assertEquals(MexicanFoodLabelsManifest.InputType.UINT8, manifest.inputType)
        assertEquals(0.55f, manifest.confidenceThreshold, 0.0001f)
        assertEquals(0.30f, manifest.uncertainThreshold, 0.0001f)
        assertTrue("Manifest should define at least 30 Mexican dishes", manifest.classes.size >= 30)

        val catalogIds = catalog.map { it.id }.toSet()
        val missing = manifest.findMissingCatalogIds(catalogIds)
        assertTrue("All manifest foodIds must exist in foods_nutrition_db.json, missing=$missing", missing.isEmpty())
    }

    @Test
    fun softmaxAndDequantizeProduceNormalizedProbabilities() {
        val probs = LiteRtMexicanFoodEngine.softmax(floatArrayOf(2.0f, 1.0f, 0.1f))
        assertEquals(3, probs.size)
        assertTrue(probs[0] > probs[1] && probs[1] > probs[2])
        assertEquals(1.0f, probs.sum(), 0.001f)

        val alreadyNormalized = LiteRtMexicanFoodEngine.softmax(floatArrayOf(0.70f, 0.20f, 0.10f))
        assertEquals(0.70f, alreadyNormalized[0], 0.001f)
        assertEquals(0.20f, alreadyNormalized[1], 0.001f)
        assertEquals(0.10f, alreadyNormalized[2], 0.001f)

        val uint8Probs = LiteRtMexicanFoodEngine.dequantizeUint8Scores(
            byteArrayOf(200.toByte(), 40.toByte(), 15.toByte())
        )
        assertEquals(3, uint8Probs.size)
        assertTrue(uint8Probs[0] > uint8Probs[1] && uint8Probs[1] > uint8Probs[2])
        assertEquals(1.0f, uint8Probs.sum(), 0.001f)
    }

    @Test
    fun confidentTop1BuildsExactCatalogMacrosAndTop3Candidates() {
        val probabilities = FloatArray(manifest.classes.size) { 0.001f }
        probabilities[0] = 0.78f
        probabilities[1] = 0.12f
        probabilities[2] = 0.07f

        val topK = LiteRtMexicanFoodEngine.extractTopK(probabilities, manifest, 3)
        assertEquals(3, topK.size)
        assertEquals(0, topK[0].foodClass.index)

        val result = LiteRtMexicanFoodEngine.buildClassificationResult(
            topK = topK,
            manifest = manifest,
            catalog = catalog,
            english = false,
            availability = FoodVisionEngine.Availability.AVAILABLE
        )
        assertNotNull(result)
        result!!
        assertEquals(FoodVisionEngine.EngineType.LITERT_MEXICAN, result.engineType)
        assertFalse(result.isUncertain)
        assertTrue(result.isFood)
        assertEquals(3, result.topMatches.size)
        assertEquals(1, result.resolvedItems.size)
        assertEquals(2, result.resolvedItems[0].alternatives.size)

        val expectedItem = catalog.first { it.id == manifest.classes[0].foodId }
        assertEquals(expectedItem.calories, result.calories)
        assertEquals(expectedItem.proteinGrams, result.proteinGrams, 0.001)
        assertEquals(expectedItem.carbsGrams, result.carbsGrams, 0.001)
        assertEquals(expectedItem.fatGrams, result.fatGrams, 0.001)
        assertEquals(expectedItem.nameEs, result.foodName)
    }

    @Test
    fun uncertainBandReturnsZeroMacrosWithTop3CandidatesForManualSelection() {
        val probabilities = FloatArray(manifest.classes.size) { 0.001f }
        probabilities[3] = 0.44f
        probabilities[4] = 0.25f
        probabilities[5] = 0.14f

        val topK = LiteRtMexicanFoodEngine.extractTopK(probabilities, manifest, 3)
        val result = LiteRtMexicanFoodEngine.buildClassificationResult(
            topK = topK,
            manifest = manifest,
            catalog = catalog,
            english = true,
            availability = FoodVisionEngine.Availability.AVAILABLE
        )
        assertNotNull(result)
        result!!
        assertEquals(FoodVisionEngine.EngineType.LITERT_MEXICAN, result.engineType)
        assertTrue(result.isUncertain)
        assertEquals(0, result.calories)
        assertEquals(0.0, result.proteinGrams, 0.001)
        assertEquals(0.0, result.carbsGrams, 0.001)
        assertEquals(0.0, result.fatGrams, 0.001)
        assertTrue(result.resolvedItems.isEmpty())
        assertEquals(3, result.topMatches.size)
        assertEquals(manifest.classes[3].foodId, result.topMatches[0].id)
    }

    @Test
    fun belowUncertainThresholdReturnsNullToTriggerFallbackEngine() {
        val probabilities = FloatArray(manifest.classes.size) { 0.01f }
        probabilities[0] = 0.29f
        probabilities[1] = 0.22f
        probabilities[2] = 0.18f

        val topK = LiteRtMexicanFoodEngine.extractTopK(probabilities, manifest, 3)
        val result = LiteRtMexicanFoodEngine.buildClassificationResult(
            topK = topK,
            manifest = manifest,
            catalog = catalog,
            english = false,
            availability = FoodVisionEngine.Availability.AVAILABLE
        )
        assertNull("Confidence < 0.30 must return null so router falls back to LabelingEngine", result)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsManifestWithDuplicateClassIndices() {
        val invalid = """
            {
              "modelVersion": "1.0.0",
              "inputSize": 224,
              "inputType": "UINT8",
              "classes": [
                {"index": 0, "foodId": "tacos_pastor", "labelEs": "Tacos al pastor", "labelEn": "Tacos al pastor"},
                {"index": 0, "foodId": "chilaquiles_verdes", "labelEs": "Chilaquiles", "labelEn": "Chilaquiles"}
              ]
            }
        """.trimIndent()
        MexicanFoodLabelsManifest.parseJson(invalid)
    }
}
