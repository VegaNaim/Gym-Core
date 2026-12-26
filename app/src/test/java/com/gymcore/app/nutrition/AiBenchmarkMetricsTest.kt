package com.gymcore.app.nutrition

import com.gymcore.app.ui.nutrition.FoodScanCatalogSource
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Paths

class AiBenchmarkMetricsTest {

    companion object {
        private lateinit var realCatalog: List<FoodCatalogItem>
        private lateinit var catalogSource: FoodScanCatalogSource

        @JvmStatic
        @BeforeClass
        fun loadCatalog() {
            var path = Paths.get("src", "main", "assets", "foods_nutrition_db.json")
            if (!Files.exists(path)) {
                path = Paths.get("app", "src", "main", "assets", "foods_nutrition_db.json")
            }
            val json = String(Files.readAllBytes(path), StandardCharsets.UTF_8)
            realCatalog = OfflineFoodMatcher.parseCatalog(json)
            assertTrue(realCatalog.size >= 350)

            catalogSource = object : FoodScanCatalogSource {
                override fun search(normalizedQuery: String, limit: Int): List<FoodCatalogItem> =
                    realCatalog.filter { item ->
                        OfflineFoodMatcher.normalize(item.nameEs).contains(normalizedQuery) ||
                            OfflineFoodMatcher.normalize(item.nameEn).contains(normalizedQuery) ||
                            item.labels.any { OfflineFoodMatcher.normalize(it).contains(normalizedQuery) }
                    }.sortedByDescending { item ->
                        if (OfflineFoodMatcher.normalize(item.nameEs) == normalizedQuery) 1 else 0
                    }.take(limit)

                override fun getRecent(limit: Int): List<FoodCatalogItem> = emptyList()
                override fun markUsed(foodId: String, timestamp: Long) = Unit
            }
        }
    }

    @Test
    fun computesLatencyPercentilesP50AndP95Accurately() {
        val samples = (1..20).map { it * 10.0 } // 10, 20, ..., 200 ms
        val stats = AiBenchmarkMetrics.computeLatencyStats(samples, warmupCount = 3)
        assertEquals(3, stats.warmupCount)
        assertEquals(20, stats.iterations)
        assertEquals(10.0, stats.minMs, 0.01)
        assertEquals(105.0, stats.meanMs, 0.01)
        assertEquals(100.0, stats.p50Ms, 0.01)
        assertEquals(190.0, stats.p95Ms, 0.01)
        assertEquals(200.0, stats.maxMs, 0.01)
    }

    @Test
    fun computesTop1AndTop3Accuracy() {
        val predictions = listOf(
            "tacos_al_pastor" to listOf("tacos_al_pastor", "tacos_carnitas", "molletes"),
            "molletes" to listOf("tacos_al_pastor", "molletes", "pozole_rojo_pollo"),
            "pozole_rojo_pollo" to listOf("chilaquiles_verdes_pollo", "tamal_pollo", "pozole_rojo_pollo"),
            "fish_ceviche" to listOf("molletes", "tamal_pollo", "tacos_barbacoa")
        )
        val (top1, top3) = AiBenchmarkMetrics.computeTopKAccuracy(predictions)
        assertEquals(0.25, top1, 0.0001)
        assertEquals(0.75, top3, 0.0001)
    }

    @Test
    fun mexican20PhraseDatasetResolves100PercentAgainstCatalogAndRejectsAllHallucinations() {
        assertEquals(20, MexicanMealBenchmarkDataset.CASES.size)
        val catalogIds = realCatalog.map { it.id }.toSet()
        for (case in MexicanMealBenchmarkDataset.CASES) {
            for (expectedId in case.expectedFoodIds) {
                assertTrue(
                    "Expected foodId '$expectedId' in ${case.id} must exist in foods_nutrition_db.json",
                    catalogIds.contains(expectedId)
                )
            }
        }

        val accuracy = AiBenchmarkMetrics.evaluateMexicanDataset(catalogSource)
        assertEquals(20, accuracy.evaluatedCases)
        assertEquals(1.0, accuracy.hallucinationRejectionRate, 0.0001)
        assertEquals(1.0, accuracy.roomResolutionRate, 0.0001)
        assertEquals(1.0, accuracy.top1Accuracy, 0.0001)
    }

    @Test
    fun exportsValidStructuredJsonAndCsvReports() {
        val report = FullAiBenchmarkReport(
            device = BenchmarkDeviceMetadata(
                manufacturer = "Google",
                model = "Pixel 10 Pro",
                socModel = "Tensor G5",
                androidApi = 36,
                totalRamGb = 12.0,
                recommendedBackend = "GPU",
                timestampIso8601 = "2026-12-26T21:30:00Z"
            ),
            llmModelInstalled = false,
            suites = listOf(
                SuiteBenchmarkResult(
                    suiteId = "room_nutrition_foods",
                    suiteName = "Room nutrition_foods",
                    backendUsed = "SQLite/Room",
                    notes = "5 warmup + 50 searches",
                    latency = LatencyStats(5, 50, 0.4, 1.2, 1.1, 2.3, 3.8),
                    memory = MemoryStats(120.0, 128.5, 121.0, 8.5, 24.2),
                    batteryThermal = BatteryThermalStats(85, 85, 1200L, 31.2, 31.4),
                    accuracy = AccuracyStats(1.0, 1.0, 1.0, 1.0, 20)
                )
            )
        )

        val jsonStr = AiBenchmarkMetrics.toJson(report)
        val parsed = JSONObject(jsonStr)
        assertEquals("Pixel 10 Pro", parsed.getJSONObject("device").getString("model"))
        assertEquals(false, parsed.getBoolean("llmModelInstalled"))
        assertEquals(1, parsed.getJSONArray("suites").length())

        val csvStr = AiBenchmarkMetrics.toCsv(report)
        val lines = csvStr.trim().lines()
        assertEquals(2, lines.size)
        assertTrue(lines[0].startsWith("timestamp_iso8601,manufacturer,model"))
        assertTrue(lines[1].contains("Pixel 10 Pro"))
        assertTrue(lines[1].contains("room_nutrition_foods"))
        assertTrue(lines[1].contains("1.0000"))
    }
}
