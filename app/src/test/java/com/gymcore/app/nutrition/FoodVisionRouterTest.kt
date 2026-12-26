package com.gymcore.app.nutrition

import android.graphics.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.BeforeClass
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Paths
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt

class FoodVisionRouterTest {

    companion object {
        private lateinit var catalog: List<FoodCatalogItem>

        @JvmStatic
        @BeforeClass
        fun loadRealCatalog() {
            var path = Paths.get("src", "main", "assets", "foods_nutrition_db.json")
            if (!Files.exists(path)) {
                path = Paths.get("app", "src", "main", "assets", "foods_nutrition_db.json")
            }
            val json = String(Files.readAllBytes(path), StandardCharsets.UTF_8)
            catalog = OfflineFoodMatcher.parseCatalog(json)
            assertTrue("Real catalog should contain 350+ items", catalog.size >= 350)
        }
    }

    private class RecordingLogger : FoodVisionRouter.Logger {
        val warnings = ArrayList<String>()
        val errors = ArrayList<String>()

        override fun warn(tag: String, message: String) {
            warnings.add("$tag: $message")
        }

        override fun error(tag: String, message: String, cause: Throwable?) {
            errors.add("$tag: $message")
        }
    }

    private class FakeEngine(
        private val type: FoodVisionEngine.EngineType,
        private val availability: FoodVisionEngine.Availability
    ) : FoodVisionEngine {
        private val scriptedOutcomes = ArrayList<Any>()
        val callCount = AtomicInteger(0)
        val retryFlags = ArrayList<Boolean>()
        @Volatile
        var cancelCalled = false

        fun addJson(rawJson: String): FakeEngine = apply {
            scriptedOutcomes.add(FoodVisionEngine.EngineOutput.ofRawJson(rawJson))
        }

        fun addDirectResult(result: FoodAnalysisResult): FakeEngine = apply {
            scriptedOutcomes.add(FoodVisionEngine.EngineOutput.ofDirectResult(result))
        }

        fun addFailure(reason: FoodVisionEngine.FailureReason, message: String): FakeEngine = apply {
            scriptedOutcomes.add(FoodVisionEngine.EngineFailureException(reason, message))
        }

        fun addLinkageError(error: LinkageError): FakeEngine = apply {
            scriptedOutcomes.add(error)
        }

        override val engineType: FoodVisionEngine.EngineType
            get() = type

        override fun checkAvailability(): FoodVisionEngine.Availability = availability

        @Throws(FoodVisionEngine.EngineFailureException::class)
        override fun analyze(
            bitmap: Bitmap?,
            colorProfile: OfflineFoodMatcher.ImageColorProfile?,
            catalog: List<FoodCatalogItem>,
            english: Boolean,
            isRetry: Boolean
        ): FoodVisionEngine.EngineOutput {
            val idx = callCount.getAndIncrement()
            retryFlags.add(isRetry)
            if (idx >= scriptedOutcomes.size) {
                throw FoodVisionEngine.EngineFailureException(
                    FoodVisionEngine.FailureReason.ENGINE_ERROR, "No scripted outcome"
                )
            }
            return when (val outcome = scriptedOutcomes[idx]) {
                is FoodVisionEngine.EngineFailureException -> throw outcome
                is LinkageError -> throw outcome
                else -> outcome as FoodVisionEngine.EngineOutput
            }
        }

        override fun cancelActiveRequest() {
            cancelCalled = true
        }

        override fun close() = Unit
    }

    private fun buildSampleFallbackResult(english: Boolean): FoodAnalysisResult {
        val matches = OfflineFoodMatcher.searchByText(catalog, "chicken breast", english, 5)
        return OfflineFoodMatcher.buildLocalResult(matches, listOf("Chicken"), english)
    }

    @Test
    fun resolvesFourItemMixedPlateWithExactCatalogScalingAndSpanishDisplayNames() {
        val fourItemJson = "{" +
            "\"isFood\":true," +
            "\"items\":[" +
            "{\"name\":\"Grilled chicken breast\",\"searchTerms\":[\"grilled chicken breast\",\"pechuga de pollo a la plancha\"],\"estimatedGrams\":200,\"confidence\":0.94}," +
            "{\"name\":\"White rice\",\"searchTerms\":[\"white rice\",\"arroz blanco\"],\"estimatedGrams\":150,\"confidence\":0.90}," +
            "{\"name\":\"Avocado\",\"searchTerms\":[\"avocado\",\"aguacate\"],\"estimatedGrams\":60,\"confidence\":0.86}," +
            "{\"name\":\"Black beans\",\"searchTerms\":[\"black beans\",\"frijoles negros\"],\"estimatedGrams\":100,\"confidence\":0.82}" +
            "]}"

        val primary = FakeEngine(FoodVisionEngine.EngineType.GEMINI_NANO, FoodVisionEngine.Availability.AVAILABLE)
            .addJson(fourItemJson)
        val fallback = FakeEngine(FoodVisionEngine.EngineType.LABELING_HSV, FoodVisionEngine.Availability.AVAILABLE)
            .addDirectResult(buildSampleFallbackResult(false))
        val router = FoodVisionRouter(primary, fallback, RecordingLogger())

        val result = router.analyze(null, null, catalog, false)

        assertEquals(FoodVisionEngine.EngineType.GEMINI_NANO, result.engineType)
        assertEquals(FoodVisionEngine.Availability.AVAILABLE, result.nanoAvailability)
        assertNull(result.fallbackReason)
        assertTrue(result.isFood)
        assertFalse(result.isUncertain)
        assertEquals(1, primary.callCount.get())
        assertEquals(0, fallback.callCount.get())
        assertEquals(4, result.resolvedItems.size)

        var expectedTotalCal = 0
        var expectedTotalP = 0.0
        var expectedTotalC = 0.0
        var expectedTotalF = 0.0
        for (item in result.resolvedItems) {
            assertTrue("Expected matched catalog item for ${item.detectedName}", item.matched)
            assertNotNull(item.catalogItem)
            val catItem = item.catalogItem!!
            val ratio = item.estimatedGrams.toDouble() / catItem.servingGrams.toDouble()
            assertEquals((catItem.calories * ratio).roundToInt(), item.getCalories())
            assertEquals(FoodAnalysisResult.round1(catItem.proteinGrams * ratio), item.getProteinGrams(), 0.01)
            assertEquals(FoodAnalysisResult.round1(catItem.carbsGrams * ratio), item.getCarbsGrams(), 0.01)
            assertEquals(FoodAnalysisResult.round1(catItem.fatGrams * ratio), item.getFatGrams(), 0.01)
            assertEquals(catItem.nameEs, item.getDisplayName(false))

            expectedTotalCal += item.getCalories()
            expectedTotalP += item.getProteinGrams()
            expectedTotalC += item.getCarbsGrams()
            expectedTotalF += item.getFatGrams()
        }
        assertEquals(expectedTotalCal, result.calories)
        assertEquals(FoodAnalysisResult.round1(expectedTotalP), result.proteinGrams, 0.05)
        assertEquals(FoodAnalysisResult.round1(expectedTotalC), result.carbsGrams, 0.05)
        assertEquals(FoodAnalysisResult.round1(expectedTotalF), result.fatGrams, 0.05)

        val first = result.resolvedItems[0]
        val doubled = first.withGrams(first.catalogItem!!.servingGrams * 2)
        assertEquals(first.catalogItem.calories * 2, doubled.getCalories())
        assertEquals(FoodAnalysisResult.round1(first.catalogItem.proteinGrams * 2.0), doubled.getProteinGrams(), 0.01)
    }

    @Test
    fun retriesOnceOnInvalidJsonAndSucceedsOnSecondAttempt() {
        val validJson = "{\"isFood\":true,\"items\":[{\"name\":\"Oatmeal\"," +
            "\"searchTerms\":[\"oatmeal\",\"avena\"],\"estimatedGrams\":250,\"confidence\":0.89}]}"
        val primary = FakeEngine(FoodVisionEngine.EngineType.GEMINI_NANO, FoodVisionEngine.Availability.AVAILABLE)
            .addJson("```json\n$validJson\n```")
            .addJson(validJson)
        val fallback = FakeEngine(FoodVisionEngine.EngineType.LABELING_HSV, FoodVisionEngine.Availability.AVAILABLE)
            .addDirectResult(buildSampleFallbackResult(false))
        val logger = RecordingLogger()

        val result = FoodVisionRouter(primary, fallback, logger).analyze(null, null, catalog, false)

        assertEquals(FoodVisionEngine.EngineType.GEMINI_NANO, result.engineType)
        assertEquals(2, primary.callCount.get())
        assertEquals(false, primary.retryFlags[0])
        assertEquals(true, primary.retryFlags[1])
        assertEquals(0, fallback.callCount.get())
        assertFalse(logger.warnings.isEmpty())
        assertEquals(1, result.resolvedItems.size)
        assertTrue(result.resolvedItems[0].matched)
    }

    @Test
    fun fallsBackToLabelingEngineAfterSecondInvalidJson() {
        val primary = FakeEngine(FoodVisionEngine.EngineType.GEMINI_NANO, FoodVisionEngine.Availability.AVAILABLE)
            .addJson("Sure! That looks like chicken.")
            .addJson("{\"isFood\":true,\"items\":[{\"name\":\"Chicken\",\"searchTerms\":[\"chicken\"],\"estimatedGrams\":150,\"confidence\":0.9,\"calories\":250}]}")
        val fallback = FakeEngine(FoodVisionEngine.EngineType.LABELING_HSV, FoodVisionEngine.Availability.AVAILABLE)
            .addDirectResult(buildSampleFallbackResult(false))
        val result = FoodVisionRouter(primary, fallback, RecordingLogger()).analyze(null, null, catalog, false)

        assertEquals(FoodVisionEngine.EngineType.LABELING_HSV, result.engineType)
        assertEquals("INVALID_JSON_AFTER_RETRY", result.fallbackReason)
        assertEquals(2, primary.callCount.get())
        assertEquals(1, fallback.callCount.get())
        assertEquals(1, result.resolvedItems.size)
    }

    @Test
    fun returnsUncertainZeroMacrosWhenModelReportsNotFoodOrLowConfidence() {
        val notFoodPrimary = FakeEngine(FoodVisionEngine.EngineType.GEMINI_NANO, FoodVisionEngine.Availability.AVAILABLE)
            .addJson("{\"isFood\":false,\"items\":[]}")
        val fallback = FakeEngine(FoodVisionEngine.EngineType.LABELING_HSV, FoodVisionEngine.Availability.AVAILABLE)
            .addDirectResult(buildSampleFallbackResult(false))

        val notFoodResult = FoodVisionRouter(notFoodPrimary, fallback, RecordingLogger()).analyze(null, null, catalog, false)

        assertEquals(FoodVisionEngine.EngineType.GEMINI_NANO, notFoodResult.engineType)
        assertFalse(notFoodResult.isFood)
        assertTrue(notFoodResult.isUncertain)
        assertEquals(0, notFoodResult.calories)
        assertEquals(0.0, notFoodResult.proteinGrams, 0.001)
        assertEquals(0.0, notFoodResult.carbsGrams, 0.001)
        assertEquals(0.0, notFoodResult.fatGrams, 0.001)
        assertTrue(notFoodResult.resolvedItems.isEmpty())
        assertEquals(0, fallback.callCount.get())

        val lowConfPrimary = FakeEngine(FoodVisionEngine.EngineType.GEMINI_NANO, FoodVisionEngine.Availability.AVAILABLE)
            .addJson("{\"isFood\":true,\"items\":[{\"name\":\"Mystery soup\",\"searchTerms\":[\"soup\"],\"estimatedGrams\":200,\"confidence\":0.32}]}")
        val lowConfResult = FoodVisionRouter(lowConfPrimary, fallback, RecordingLogger()).analyze(null, null, catalog, false)

        assertTrue(lowConfResult.isUncertain)
        assertEquals(0, lowConfResult.calories)
        assertTrue(lowConfResult.resolvedItems.isEmpty())
    }

    @Test
    fun marksUnmatchedExoticDishWithZeroMacrosAndAllowsManualBinding() {
        val exoticJson = "{\"isFood\":true,\"items\":[{\"name\":\"Durian mooncake\"," +
            "\"searchTerms\":[\"durian mooncake\",\"pastel lunar de durian\"]," +
            "\"estimatedGrams\":120,\"confidence\":0.88}]}"
        val primary = FakeEngine(FoodVisionEngine.EngineType.GEMINI_NANO, FoodVisionEngine.Availability.AVAILABLE)
            .addJson(exoticJson)
        val fallback = FakeEngine(FoodVisionEngine.EngineType.LABELING_HSV, FoodVisionEngine.Availability.AVAILABLE)
            .addDirectResult(buildSampleFallbackResult(false))

        val result = FoodVisionRouter(primary, fallback, RecordingLogger()).analyze(null, null, catalog, false)

        assertEquals(FoodVisionEngine.EngineType.GEMINI_NANO, result.engineType)
        assertFalse(result.isUncertain)
        assertEquals(1, result.resolvedItems.size)

        val unmatched = result.resolvedItems[0]
        assertFalse("Exotic dish below minimum score must not auto-bind", unmatched.matched)
        assertNull(unmatched.catalogItem)
        assertEquals(0, unmatched.getCalories())
        assertEquals(0.0, unmatched.getProteinGrams(), 0.001)
        assertEquals(0, result.calories)

        val manualPick = OfflineFoodMatcher.searchByText(catalog, "arroz blanco", false, 1)[0]
        val bound = unmatched.withCatalogItem(manualPick, false)
        assertTrue(bound.matched)
        assertEquals(120, bound.estimatedGrams)
        assertEquals((manualPick.calories * (120.0 / manualPick.servingGrams)).roundToInt(), bound.getCalories())

        val ambiguousJson = "{\"isFood\":true,\"items\":[{\"name\":\"Enchiladas\"," +
            "\"searchTerms\":[\"enchiladas\",\"enchiladas mexicanas\"]," +
            "\"estimatedGrams\":280,\"confidence\":0.84}]}"
        val ambigPrimary = FakeEngine(FoodVisionEngine.EngineType.GEMINI_NANO, FoodVisionEngine.Availability.AVAILABLE)
            .addJson(ambiguousJson)
        val ambigResult = FoodVisionRouter(ambigPrimary, fallback, RecordingLogger()).analyze(null, null, catalog, false)
        assertEquals(1, ambigResult.resolvedItems.size)
        assertTrue("Expected at least 2 close alternatives for ambiguous dish", ambigResult.resolvedItems[0].alternatives.size >= 2)
    }

    @Test
    fun fallsBackImmediatelyOnTimeoutQuotaBusyBackgroundAndLinkageError() {
        val reasons = arrayOf(
            FoodVisionEngine.FailureReason.TIMEOUT,
            FoodVisionEngine.FailureReason.QUOTA_EXCEEDED,
            FoodVisionEngine.FailureReason.BUSY,
            FoodVisionEngine.FailureReason.BACKGROUND_BLOCKED
        )
        for (reason in reasons) {
            val primary = FakeEngine(FoodVisionEngine.EngineType.GEMINI_NANO, FoodVisionEngine.Availability.AVAILABLE)
                .addFailure(reason, "Simulated $reason")
            val fallback = FakeEngine(FoodVisionEngine.EngineType.LABELING_HSV, FoodVisionEngine.Availability.AVAILABLE)
                .addDirectResult(buildSampleFallbackResult(true))
            val logger = RecordingLogger()

            val result = FoodVisionRouter(primary, fallback, logger).analyze(null, null, catalog, true)

            assertEquals(FoodVisionEngine.EngineType.LABELING_HSV, result.engineType)
            assertEquals(reason.name, result.fallbackReason)
            assertEquals("Should not retry on $reason", 1, primary.callCount.get())
            assertEquals(1, fallback.callCount.get())
            assertFalse("Fallback reason should be logged", logger.warnings.isEmpty())
        }

        val linkagePrimary = FakeEngine(FoodVisionEngine.EngineType.GEMINI_NANO, FoodVisionEngine.Availability.AVAILABLE)
            .addLinkageError(NoClassDefFoundError("com.google.mlkit.genai.prompt.Generation"))
        val fallback = FakeEngine(FoodVisionEngine.EngineType.LABELING_HSV, FoodVisionEngine.Availability.AVAILABLE)
            .addDirectResult(buildSampleFallbackResult(true))
        val logger = RecordingLogger()

        val result = FoodVisionRouter(linkagePrimary, fallback, logger).analyze(null, null, catalog, true)

        assertEquals(FoodVisionEngine.EngineType.LABELING_HSV, result.engineType)
        assertEquals("LINKAGE_ERROR", result.fallbackReason)
        assertFalse(logger.errors.isEmpty())
    }

    @Test
    fun routesNonAvailableStatesDirectlyToFallbackAndReportsAvailability() {
        val states = arrayOf(
            FoodVisionEngine.Availability.UNAVAILABLE,
            FoodVisionEngine.Availability.DOWNLOADABLE,
            FoodVisionEngine.Availability.DOWNLOADING
        )
        for (state in states) {
            val primary = FakeEngine(FoodVisionEngine.EngineType.GEMINI_NANO, state)
            val fallback = FakeEngine(FoodVisionEngine.EngineType.LABELING_HSV, FoodVisionEngine.Availability.AVAILABLE)
                .addDirectResult(buildSampleFallbackResult(false))

            val result = FoodVisionRouter(primary, fallback, RecordingLogger()).analyze(null, null, catalog, false)

            assertEquals(FoodVisionEngine.EngineType.LABELING_HSV, result.engineType)
            assertEquals(state, result.nanoAvailability)
            assertEquals(0, primary.callCount.get())
            assertEquals(1, fallback.callCount.get())
        }

        val fallback = FakeEngine(FoodVisionEngine.EngineType.LABELING_HSV, FoodVisionEngine.Availability.AVAILABLE)
            .addDirectResult(buildSampleFallbackResult(false))
        val api24Result = FoodVisionRouter(null, fallback, RecordingLogger()).analyze(null, null, catalog, false)

        assertEquals(FoodVisionEngine.EngineType.LABELING_HSV, api24Result.engineType)
        assertEquals(FoodVisionEngine.Availability.UNAVAILABLE, api24Result.nanoAvailability)
        assertEquals("API_BELOW_26", api24Result.fallbackReason)
    }

    @Test
    fun rejectsConcurrentRequestsAndCancelsCleanlyWithoutRunningFallback() {
        val enteredPrimary = CountDownLatch(1)
        val releasePrimary = CountDownLatch(1)

        val blockingPrimary = object : FoodVisionEngine {
            override val engineType: FoodVisionEngine.EngineType
                get() = FoodVisionEngine.EngineType.GEMINI_NANO
            override fun checkAvailability() = FoodVisionEngine.Availability.AVAILABLE
            @Throws(FoodVisionEngine.EngineFailureException::class)
            override fun analyze(
                bitmap: Bitmap?,
                colorProfile: OfflineFoodMatcher.ImageColorProfile?,
                catalog: List<FoodCatalogItem>,
                english: Boolean,
                isRetry: Boolean
            ): FoodVisionEngine.EngineOutput {
                enteredPrimary.countDown()
                try {
                    releasePrimary.await(5, TimeUnit.SECONDS)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
                throw FoodVisionEngine.EngineFailureException(
                    FoodVisionEngine.FailureReason.CANCELLED, "Cancelled mid-flight"
                )
            }

            override fun cancelActiveRequest() {
                releasePrimary.countDown()
            }

            override fun close() = Unit
        }

        val fallback = FakeEngine(FoodVisionEngine.EngineType.LABELING_HSV, FoodVisionEngine.Availability.AVAILABLE)
            .addDirectResult(buildSampleFallbackResult(false))
        val router = FoodVisionRouter(blockingPrimary, fallback, RecordingLogger())

        val firstError = AtomicReference<FoodAnalysisResult.FoodAnalysisException>()
        val worker = Thread {
            try {
                router.analyze(null, null, catalog, false)
            } catch (e: FoodAnalysisResult.FoodAnalysisException) {
                firstError.set(e)
            }
        }
        worker.start()

        assertTrue("Primary engine did not start in time", enteredPrimary.await(3, TimeUnit.SECONDS))
        assertTrue(router.isInFlight)

        try {
            router.analyze(null, null, catalog, false)
            fail("Expected CONCURRENT_REQUEST exception")
        } catch (concurrent: FoodAnalysisResult.FoodAnalysisException) {
            assertEquals(FoodAnalysisResult.ErrorType.CONCURRENT_REQUEST, concurrent.errorType)
        }

        router.cancelActiveRequest()
        worker.join(3000)

        assertNotNull(firstError.get())
        assertEquals(FoodAnalysisResult.ErrorType.CANCELLED, firstError.get().errorType)
        assertEquals("Cancelled request must not invoke fallback", 0, fallback.callCount.get())
        assertFalse("inFlight flag must be released after cancellation", router.isInFlight)
    }

    @Test
    fun routesLiteRtMexicanPrimaryDirectResultAndFallsBackWhenLowConfidenceOrUnavailable() {
        val manifest = MexicanFoodLabelsManifest.parseJson(
            """
            {
              "modelVersion": "1.0.0",
              "inputSize": 224,
              "inputType": "UINT8",
              "confidenceThreshold": 0.55,
              "uncertainThreshold": 0.30,
              "classes": [
                {"index": 0, "foodId": "tacos_al_pastor", "labelEs": "Tacos al pastor", "labelEn": "Al pastor tacos"},
                {"index": 1, "foodId": "chilaquiles_verdes_pollo", "labelEs": "Chilaquiles verdes con pollo", "labelEn": "Green chilaquiles with chicken"},
                {"index": 2, "foodId": "pozole_rojo_pollo", "labelEs": "Pozole rojo con pollo", "labelEn": "Red chicken pozole"}
              ]
            }
            """.trimIndent()
        )
        val confidentTopK = LiteRtMexicanFoodEngine.extractTopK(floatArrayOf(0.82f, 0.11f, 0.07f), manifest, 3)
        val confidentDirect = LiteRtMexicanFoodEngine.buildClassificationResult(
            confidentTopK, manifest, catalog, false, FoodVisionEngine.Availability.AVAILABLE
        )!!

        val primary = FakeEngine(FoodVisionEngine.EngineType.LITERT_MEXICAN, FoodVisionEngine.Availability.AVAILABLE)
            .addDirectResult(confidentDirect)
        val fallback = FakeEngine(FoodVisionEngine.EngineType.LABELING_HSV, FoodVisionEngine.Availability.AVAILABLE)
            .addDirectResult(buildSampleFallbackResult(false))

        val confidentResult = FoodVisionRouter(primary, fallback, RecordingLogger())
            .analyze(null, null, catalog, false)
        assertEquals(FoodVisionEngine.EngineType.LITERT_MEXICAN, confidentResult.engineType)
        assertFalse(confidentResult.isUncertain)
        assertEquals(1, primary.callCount.get())
        assertEquals(0, fallback.callCount.get())
        assertEquals(3, confidentResult.topMatches.size)

        val lowConfPrimary = FakeEngine(FoodVisionEngine.EngineType.LITERT_MEXICAN, FoodVisionEngine.Availability.AVAILABLE)
            .addFailure(FoodVisionEngine.FailureReason.ENGINE_ERROR, "LOW_CONFIDENCE")
        val fallbackOnLowConf = FakeEngine(FoodVisionEngine.EngineType.LABELING_HSV, FoodVisionEngine.Availability.AVAILABLE)
            .addDirectResult(buildSampleFallbackResult(false))
        val lowConfResult = FoodVisionRouter(lowConfPrimary, fallbackOnLowConf, RecordingLogger())
            .analyze(null, null, catalog, false)
        assertEquals(FoodVisionEngine.EngineType.LABELING_HSV, lowConfResult.engineType)
        assertEquals(1, lowConfPrimary.callCount.get())
        assertEquals(1, fallbackOnLowConf.callCount.get())

        val unavailablePrimary = FakeEngine(FoodVisionEngine.EngineType.LITERT_MEXICAN, FoodVisionEngine.Availability.UNAVAILABLE)
        val fallbackOnUnavailable = FakeEngine(FoodVisionEngine.EngineType.LABELING_HSV, FoodVisionEngine.Availability.AVAILABLE)
            .addDirectResult(buildSampleFallbackResult(false))
        val unavailResult = FoodVisionRouter(unavailablePrimary, fallbackOnUnavailable, RecordingLogger())
            .analyze(null, null, catalog, false)
        assertEquals(FoodVisionEngine.EngineType.LABELING_HSV, unavailResult.engineType)
        assertEquals("UNAVAILABLE", unavailResult.fallbackReason)
        assertEquals(0, unavailablePrimary.callCount.get())
        assertEquals(1, fallbackOnUnavailable.callCount.get())
    }
}
