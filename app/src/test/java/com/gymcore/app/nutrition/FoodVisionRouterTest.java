package com.gymcore.app.nutrition;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.graphics.Bitmap;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.junit.BeforeClass;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

public class FoodVisionRouterTest {

    private static List<FoodCatalogItem> catalog;

    @BeforeClass
    public static void loadRealCatalog() throws Exception {
        Path path = Paths.get("src", "main", "assets", "foods_nutrition_db.json");
        if (!Files.exists(path)) {
            path = Paths.get("app", "src", "main", "assets", "foods_nutrition_db.json");
        }
        String json = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
        catalog = OfflineFoodMatcher.parseCatalog(json);
        assertTrue("Real catalog should contain 350+ items", catalog.size() >= 350);
    }

    private static final class RecordingLogger implements FoodVisionRouter.Logger {
        final List<String> warnings = new ArrayList<>();
        final List<String> errors = new ArrayList<>();

        @Override
        public void warn(@NonNull String tag, @NonNull String message) {
            warnings.add(tag + ": " + message);
        }

        @Override
        public void error(@NonNull String tag, @NonNull String message, @Nullable Throwable cause) {
            errors.add(tag + ": " + message);
        }
    }

    private static final class FakeEngine implements FoodVisionEngine {
        private final EngineType type;
        private final Availability availability;
        private final List<Object> scriptedOutcomes = new ArrayList<>();
        final AtomicInteger callCount = new AtomicInteger(0);
        final List<Boolean> retryFlags = new ArrayList<>();
        volatile boolean cancelCalled = false;

        FakeEngine(EngineType type, Availability availability) {
            this.type = type;
            this.availability = availability;
        }

        FakeEngine addJson(String rawJson) {
            scriptedOutcomes.add(EngineOutput.ofRawJson(rawJson));
            return this;
        }

        FakeEngine addDirectResult(FoodAnalysisResult result) {
            scriptedOutcomes.add(EngineOutput.ofDirectResult(result));
            return this;
        }

        FakeEngine addFailure(FailureReason reason, String message) {
            scriptedOutcomes.add(new EngineFailureException(reason, message));
            return this;
        }

        FakeEngine addLinkageError(LinkageError error) {
            scriptedOutcomes.add(error);
            return this;
        }

        @NonNull
        @Override
        public EngineType getEngineType() {
            return type;
        }

        @NonNull
        @Override
        public Availability checkAvailability() {
            return availability;
        }

        @NonNull
        @Override
        public EngineOutput analyze(@Nullable Bitmap bitmap,
                                    @Nullable OfflineFoodMatcher.ImageColorProfile colorProfile,
                                    @NonNull List<FoodCatalogItem> catalog,
                                    boolean english,
                                    boolean isRetry) throws EngineFailureException {
            int idx = callCount.getAndIncrement();
            retryFlags.add(isRetry);
            if (idx >= scriptedOutcomes.size()) {
                throw new EngineFailureException(FailureReason.ENGINE_ERROR, "No scripted outcome");
            }
            Object outcome = scriptedOutcomes.get(idx);
            if (outcome instanceof EngineFailureException) {
                throw (EngineFailureException) outcome;
            }
            if (outcome instanceof LinkageError) {
                throw (LinkageError) outcome;
            }
            return (EngineOutput) outcome;
        }

        @Override
        public void cancelActiveRequest() {
            cancelCalled = true;
        }

        @Override
        public void close() {
        }
    }

    private FoodAnalysisResult buildSampleFallbackResult(boolean english) {
        List<FoodCatalogItem> matches = OfflineFoodMatcher.searchByText(catalog, "chicken breast", english, 5);
        return OfflineFoodMatcher.buildLocalResult(matches, Collections.singletonList("Chicken"), english);
    }

    @Test
    public void resolvesFourItemMixedPlateWithExactCatalogScalingAndSpanishDisplayNames() throws Exception {
        String fourItemJson = "{"
                + "\"isFood\":true,"
                + "\"items\":["
                + "{\"name\":\"Grilled chicken breast\",\"searchTerms\":[\"grilled chicken breast\",\"pechuga de pollo a la plancha\"],\"estimatedGrams\":200,\"confidence\":0.94},"
                + "{\"name\":\"White rice\",\"searchTerms\":[\"white rice\",\"arroz blanco\"],\"estimatedGrams\":150,\"confidence\":0.90},"
                + "{\"name\":\"Avocado\",\"searchTerms\":[\"avocado\",\"aguacate\"],\"estimatedGrams\":60,\"confidence\":0.86},"
                + "{\"name\":\"Black beans\",\"searchTerms\":[\"black beans\",\"frijoles negros\"],\"estimatedGrams\":100,\"confidence\":0.82}"
                + "]}";

        FakeEngine primary = new FakeEngine(FoodVisionEngine.EngineType.GEMINI_NANO,
                FoodVisionEngine.Availability.AVAILABLE).addJson(fourItemJson);
        FakeEngine fallback = new FakeEngine(FoodVisionEngine.EngineType.LABELING_HSV,
                FoodVisionEngine.Availability.AVAILABLE).addDirectResult(buildSampleFallbackResult(false));
        RecordingLogger logger = new RecordingLogger();

        FoodVisionRouter router = new FoodVisionRouter(primary, fallback, logger);
        FoodAnalysisResult result = router.analyze(null, null, catalog, false);

        assertEquals(FoodVisionEngine.EngineType.GEMINI_NANO, result.engineType);
        assertEquals(FoodVisionEngine.Availability.AVAILABLE, result.nanoAvailability);
        assertNull(result.fallbackReason);
        assertTrue(result.isFood);
        assertFalse(result.isUncertain);
        assertEquals(1, primary.callCount.get());
        assertEquals(0, fallback.callCount.get());
        assertEquals(4, result.resolvedItems.size());

        int expectedTotalCal = 0;
        double expectedTotalP = 0.0;
        double expectedTotalC = 0.0;
        double expectedTotalF = 0.0;
        for (FoodAnalysisResult.ResolvedFoodItem item : result.resolvedItems) {
            assertTrue("Expected matched catalog item for " + item.detectedName, item.matched);
            assertNotNull(item.catalogItem);
            double ratio = (double) item.estimatedGrams / (double) item.catalogItem.servingGrams;
            assertEquals((int) Math.round(item.catalogItem.calories * ratio), item.getCalories());
            assertEquals(FoodAnalysisResult.round1(item.catalogItem.proteinGrams * ratio),
                    item.getProteinGrams(), 0.01);
            assertEquals(FoodAnalysisResult.round1(item.catalogItem.carbsGrams * ratio),
                    item.getCarbsGrams(), 0.01);
            assertEquals(FoodAnalysisResult.round1(item.catalogItem.fatGrams * ratio),
                    item.getFatGrams(), 0.01);
            // Must display Spanish catalog name when english=false
            assertEquals(item.catalogItem.nameEs, item.getDisplayName(false));

            expectedTotalCal += item.getCalories();
            expectedTotalP += item.getProteinGrams();
            expectedTotalC += item.getCarbsGrams();
            expectedTotalF += item.getFatGrams();
        }
        assertEquals(expectedTotalCal, result.calories);
        assertEquals(FoodAnalysisResult.round1(expectedTotalP), result.proteinGrams, 0.05);
        assertEquals(FoodAnalysisResult.round1(expectedTotalC), result.carbsGrams, 0.05);
        assertEquals(FoodAnalysisResult.round1(expectedTotalF), result.fatGrams, 0.05);

        // Editing grams recalculates macros live strictly from catalog ratio
        FoodAnalysisResult.ResolvedFoodItem first = result.resolvedItems.get(0);
        FoodAnalysisResult.ResolvedFoodItem doubled = first.withGrams(first.catalogItem.servingGrams * 2);
        assertEquals(first.catalogItem.calories * 2, doubled.getCalories());
        assertEquals(FoodAnalysisResult.round1(first.catalogItem.proteinGrams * 2.0),
                doubled.getProteinGrams(), 0.01);
    }

    @Test
    public void retriesOnceOnInvalidJsonAndSucceedsOnSecondAttempt() throws Exception {
        String validJson = "{\"isFood\":true,\"items\":[{\"name\":\"Oatmeal\","
                + "\"searchTerms\":[\"oatmeal\",\"avena\"],\"estimatedGrams\":250,\"confidence\":0.89}]}";
        FakeEngine primary = new FakeEngine(FoodVisionEngine.EngineType.GEMINI_NANO,
                FoodVisionEngine.Availability.AVAILABLE)
                .addJson("```json\n" + validJson + "\n```") // invalid due to markdown fences
                .addJson(validJson);                        // valid on retry
        FakeEngine fallback = new FakeEngine(FoodVisionEngine.EngineType.LABELING_HSV,
                FoodVisionEngine.Availability.AVAILABLE)
                .addDirectResult(buildSampleFallbackResult(false));
        RecordingLogger logger = new RecordingLogger();

        FoodVisionRouter router = new FoodVisionRouter(primary, fallback, logger);
        FoodAnalysisResult result = router.analyze(null, null, catalog, false);

        assertEquals(FoodVisionEngine.EngineType.GEMINI_NANO, result.engineType);
        assertEquals(2, primary.callCount.get());
        assertEquals(Boolean.FALSE, primary.retryFlags.get(0));
        assertEquals(Boolean.TRUE, primary.retryFlags.get(1));
        assertEquals(0, fallback.callCount.get());
        assertFalse(logger.warnings.isEmpty());
        assertEquals(1, result.resolvedItems.size());
        assertTrue(result.resolvedItems.get(0).matched);
    }

    @Test
    public void fallsBackToLabelingEngineAfterSecondInvalidJson() throws Exception {
        FakeEngine primary = new FakeEngine(FoodVisionEngine.EngineType.GEMINI_NANO,
                FoodVisionEngine.Availability.AVAILABLE)
                .addJson("Sure! That looks like chicken.")
                .addJson("{\"isFood\":true,\"items\":[{\"name\":\"Chicken\",\"searchTerms\":[\"chicken\"],\"estimatedGrams\":150,\"confidence\":0.9,\"calories\":250}]}");
        FakeEngine fallback = new FakeEngine(FoodVisionEngine.EngineType.LABELING_HSV,
                FoodVisionEngine.Availability.AVAILABLE)
                .addDirectResult(buildSampleFallbackResult(false));
        RecordingLogger logger = new RecordingLogger();

        FoodVisionRouter router = new FoodVisionRouter(primary, fallback, logger);
        FoodAnalysisResult result = router.analyze(null, null, catalog, false);

        assertEquals(FoodVisionEngine.EngineType.LABELING_HSV, result.engineType);
        assertEquals("INVALID_JSON_AFTER_RETRY", result.fallbackReason);
        assertEquals(2, primary.callCount.get());
        assertEquals(1, fallback.callCount.get());
        assertEquals(1, result.resolvedItems.size());
    }

    @Test
    public void returnsUncertainZeroMacrosWhenModelReportsNotFoodOrLowConfidence() throws Exception {
        FakeEngine notFoodPrimary = new FakeEngine(FoodVisionEngine.EngineType.GEMINI_NANO,
                FoodVisionEngine.Availability.AVAILABLE)
                .addJson("{\"isFood\":false,\"items\":[]}");
        FakeEngine fallback = new FakeEngine(FoodVisionEngine.EngineType.LABELING_HSV,
                FoodVisionEngine.Availability.AVAILABLE)
                .addDirectResult(buildSampleFallbackResult(false));

        FoodVisionRouter router = new FoodVisionRouter(notFoodPrimary, fallback, new RecordingLogger());
        FoodAnalysisResult notFoodResult = router.analyze(null, null, catalog, false);

        assertEquals(FoodVisionEngine.EngineType.GEMINI_NANO, notFoodResult.engineType);
        assertFalse(notFoodResult.isFood);
        assertTrue(notFoodResult.isUncertain);
        assertEquals(0, notFoodResult.calories);
        assertEquals(0.0, notFoodResult.proteinGrams, 0.001);
        assertEquals(0.0, notFoodResult.carbsGrams, 0.001);
        assertEquals(0.0, notFoodResult.fatGrams, 0.001);
        assertTrue(notFoodResult.resolvedItems.isEmpty());
        assertEquals(0, fallback.callCount.get());

        // Low confidence (< 0.50) also returns uncertain with zeroed macros
        FakeEngine lowConfPrimary = new FakeEngine(FoodVisionEngine.EngineType.GEMINI_NANO,
                FoodVisionEngine.Availability.AVAILABLE)
                .addJson("{\"isFood\":true,\"items\":[{\"name\":\"Mystery soup\","
                        + "\"searchTerms\":[\"soup\"],\"estimatedGrams\":200,\"confidence\":0.32}]}");
        FoodVisionRouter lowConfRouter = new FoodVisionRouter(lowConfPrimary, fallback, new RecordingLogger());
        FoodAnalysisResult lowConfResult = lowConfRouter.analyze(null, null, catalog, false);

        assertTrue(lowConfResult.isUncertain);
        assertEquals(0, lowConfResult.calories);
        assertTrue(lowConfResult.resolvedItems.isEmpty());
    }

    @Test
    public void marksUnmatchedExoticDishWithZeroMacrosAndAllowsManualBinding() throws Exception {
        String exoticJson = "{\"isFood\":true,\"items\":[{\"name\":\"Durian mooncake\","
                + "\"searchTerms\":[\"durian mooncake\",\"pastel lunar de durian\"],"
                + "\"estimatedGrams\":120,\"confidence\":0.88}]}";
        FakeEngine primary = new FakeEngine(FoodVisionEngine.EngineType.GEMINI_NANO,
                FoodVisionEngine.Availability.AVAILABLE).addJson(exoticJson);
        FakeEngine fallback = new FakeEngine(FoodVisionEngine.EngineType.LABELING_HSV,
                FoodVisionEngine.Availability.AVAILABLE)
                .addDirectResult(buildSampleFallbackResult(false));

        FoodVisionRouter router = new FoodVisionRouter(primary, fallback, new RecordingLogger());
        FoodAnalysisResult result = router.analyze(null, null, catalog, false);

        assertEquals(FoodVisionEngine.EngineType.GEMINI_NANO, result.engineType);
        assertFalse(result.isUncertain);
        assertEquals(1, result.resolvedItems.size());

        FoodAnalysisResult.ResolvedFoodItem unmatched = result.resolvedItems.get(0);
        assertFalse("Exotic dish below minimum score must not auto-bind", unmatched.matched);
        assertNull(unmatched.catalogItem);
        assertEquals(0, unmatched.getCalories());
        assertEquals(0.0, unmatched.getProteinGrams(), 0.001);
        assertEquals(0, result.calories);

        // Binding manually from catalog calculates scaled macros immediately
        FoodCatalogItem manualPick = OfflineFoodMatcher.searchByText(catalog, "arroz blanco", false, 1).get(0);
        FoodAnalysisResult.ResolvedFoodItem bound = unmatched.withCatalogItem(manualPick, false);
        assertTrue(bound.matched);
        assertEquals(120, bound.estimatedGrams);
        assertEquals((int) Math.round(manualPick.calories * (120.0 / manualPick.servingGrams)),
                bound.getCalories());
        // Ambiguous dish (e.g. "Enchiladas") surfaces multiple close catalog alternatives
        String ambiguousJson = "{\"isFood\":true,\"items\":[{\"name\":\"Enchiladas\","
                + "\"searchTerms\":[\"enchiladas\",\"enchiladas mexicanas\"],"
                + "\"estimatedGrams\":280,\"confidence\":0.84}]}";
        FakeEngine ambigPrimary = new FakeEngine(FoodVisionEngine.EngineType.GEMINI_NANO,
                FoodVisionEngine.Availability.AVAILABLE).addJson(ambiguousJson);
        FoodVisionRouter ambigRouter = new FoodVisionRouter(ambigPrimary, fallback, new RecordingLogger());
        FoodAnalysisResult ambigResult = ambigRouter.analyze(null, null, catalog, false);
        assertEquals(1, ambigResult.resolvedItems.size());
        assertTrue("Expected at least 2 close alternatives for ambiguous dish",
                ambigResult.resolvedItems.get(0).alternatives.size() >= 2);
    }

    @Test
    public void fallsBackImmediatelyOnTimeoutQuotaBusyBackgroundAndLinkageError() throws Exception {
        FoodVisionEngine.FailureReason[] reasons = new FoodVisionEngine.FailureReason[]{
                FoodVisionEngine.FailureReason.TIMEOUT,
                FoodVisionEngine.FailureReason.QUOTA_EXCEEDED,
                FoodVisionEngine.FailureReason.BUSY,
                FoodVisionEngine.FailureReason.BACKGROUND_BLOCKED
        };
        for (FoodVisionEngine.FailureReason reason : reasons) {
            FakeEngine primary = new FakeEngine(FoodVisionEngine.EngineType.GEMINI_NANO,
                    FoodVisionEngine.Availability.AVAILABLE)
                    .addFailure(reason, "Simulated " + reason);
            FakeEngine fallback = new FakeEngine(FoodVisionEngine.EngineType.LABELING_HSV,
                    FoodVisionEngine.Availability.AVAILABLE)
                    .addDirectResult(buildSampleFallbackResult(true));
            RecordingLogger logger = new RecordingLogger();

            FoodVisionRouter router = new FoodVisionRouter(primary, fallback, logger);
            FoodAnalysisResult result = router.analyze(null, null, catalog, true);

            assertEquals(FoodVisionEngine.EngineType.LABELING_HSV, result.engineType);
            assertEquals(reason.name(), result.fallbackReason);
            assertEquals("Should not retry on " + reason, 1, primary.callCount.get());
            assertEquals(1, fallback.callCount.get());
            assertFalse("Fallback reason should be logged", logger.warnings.isEmpty());
        }

        // Explicit LinkageError (e.g. NoClassDefFoundError on older/custom ROM)
        FakeEngine linkagePrimary = new FakeEngine(FoodVisionEngine.EngineType.GEMINI_NANO,
                FoodVisionEngine.Availability.AVAILABLE)
                .addLinkageError(new NoClassDefFoundError("com.google.mlkit.genai.prompt.Generation"));
        FakeEngine fallback = new FakeEngine(FoodVisionEngine.EngineType.LABELING_HSV,
                FoodVisionEngine.Availability.AVAILABLE)
                .addDirectResult(buildSampleFallbackResult(true));
        RecordingLogger logger = new RecordingLogger();

        FoodVisionRouter router = new FoodVisionRouter(linkagePrimary, fallback, logger);
        FoodAnalysisResult result = router.analyze(null, null, catalog, true);

        assertEquals(FoodVisionEngine.EngineType.LABELING_HSV, result.engineType);
        assertEquals("LINKAGE_ERROR", result.fallbackReason);
        assertFalse(logger.errors.isEmpty());
    }

    @Test
    public void routesNonAvailableStatesDirectlyToFallbackAndReportsAvailability() throws Exception {
        FoodVisionEngine.Availability[] states = new FoodVisionEngine.Availability[]{
                FoodVisionEngine.Availability.UNAVAILABLE,
                FoodVisionEngine.Availability.DOWNLOADABLE,
                FoodVisionEngine.Availability.DOWNLOADING
        };
        for (FoodVisionEngine.Availability state : states) {
            FakeEngine primary = new FakeEngine(FoodVisionEngine.EngineType.GEMINI_NANO, state);
            FakeEngine fallback = new FakeEngine(FoodVisionEngine.EngineType.LABELING_HSV,
                    FoodVisionEngine.Availability.AVAILABLE)
                    .addDirectResult(buildSampleFallbackResult(false));

            FoodVisionRouter router = new FoodVisionRouter(primary, fallback, new RecordingLogger());
            FoodAnalysisResult result = router.analyze(null, null, catalog, false);

            assertEquals(FoodVisionEngine.EngineType.LABELING_HSV, result.engineType);
            assertEquals(state, result.nanoAvailability);
            assertEquals(0, primary.callCount.get());
            assertEquals(1, fallback.callCount.get());
        }

        // API 24-25 path where primaryEngine is null
        FakeEngine fallback = new FakeEngine(FoodVisionEngine.EngineType.LABELING_HSV,
                FoodVisionEngine.Availability.AVAILABLE)
                .addDirectResult(buildSampleFallbackResult(false));
        FoodVisionRouter api24Router = new FoodVisionRouter(null, fallback, new RecordingLogger());
        FoodAnalysisResult api24Result = api24Router.analyze(null, null, catalog, false);

        assertEquals(FoodVisionEngine.EngineType.LABELING_HSV, api24Result.engineType);
        assertEquals(FoodVisionEngine.Availability.UNAVAILABLE, api24Result.nanoAvailability);
        assertEquals("API_BELOW_26", api24Result.fallbackReason);
    }

    @Test
    public void rejectsConcurrentRequestsAndCancelsCleanlyWithoutRunningFallback() throws Exception {
        CountDownLatch enteredPrimary = new CountDownLatch(1);
        CountDownLatch releasePrimary = new CountDownLatch(1);

        FoodVisionEngine blockingPrimary = new FoodVisionEngine() {
            @NonNull
            @Override
            public EngineType getEngineType() {
                return EngineType.GEMINI_NANO;
            }

            @NonNull
            @Override
            public Availability checkAvailability() {
                return Availability.AVAILABLE;
            }

            @NonNull
            @Override
            public EngineOutput analyze(@Nullable Bitmap bitmap,
                                        @Nullable OfflineFoodMatcher.ImageColorProfile colorProfile,
                                        @NonNull List<FoodCatalogItem> catalog,
                                        boolean english,
                                        boolean isRetry) throws EngineFailureException {
                enteredPrimary.countDown();
                try {
                    releasePrimary.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                throw new EngineFailureException(FailureReason.CANCELLED, "Cancelled mid-flight");
            }

            @Override
            public void cancelActiveRequest() {
                releasePrimary.countDown();
            }

            @Override
            public void close() {
            }
        };

        FakeEngine fallback = new FakeEngine(FoodVisionEngine.EngineType.LABELING_HSV,
                FoodVisionEngine.Availability.AVAILABLE)
                .addDirectResult(buildSampleFallbackResult(false));
        FoodVisionRouter router = new FoodVisionRouter(blockingPrimary, fallback, new RecordingLogger());

        AtomicReference<FoodAnalysisResult.FoodAnalysisException> firstError = new AtomicReference<>();
        Thread worker = new Thread(() -> {
            try {
                router.analyze(null, null, catalog, false);
            } catch (FoodAnalysisResult.FoodAnalysisException e) {
                firstError.set(e);
            }
        });
        worker.start();

        assertTrue("Primary engine did not start in time", enteredPrimary.await(3, TimeUnit.SECONDS));
        assertTrue(router.isInFlight());

        // Second concurrent call must be rejected immediately
        try {
            router.analyze(null, null, catalog, false);
            fail("Expected CONCURRENT_REQUEST exception");
        } catch (FoodAnalysisResult.FoodAnalysisException concurrent) {
            assertEquals(FoodAnalysisResult.ErrorType.CONCURRENT_REQUEST, concurrent.errorType);
        }

        // Cancel active request -> must NOT fall back to LabelingEngine
        router.cancelActiveRequest();
        worker.join(3000);

        assertNotNull(firstError.get());
        assertEquals(FoodAnalysisResult.ErrorType.CANCELLED, firstError.get().errorType);
        assertEquals("Cancelled request must not invoke fallback", 0, fallback.callCount.get());
        assertFalse("inFlight flag must be released after cancellation", router.isInFlight());
    }
}
