package com.gymcore.app.nutrition

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToLong

@Immutable
data class LatencyStats(
    val warmupCount: Int,
    val iterations: Int,
    val minMs: Double,
    val meanMs: Double,
    val p50Ms: Double,
    val p95Ms: Double,
    val maxMs: Double
) {
    companion object {
        val EMPTY = LatencyStats(0, 0, 0.0, 0.0, 0.0, 0.0, 0.0)
    }
}

@Immutable
data class AccuracyStats(
    val top1Accuracy: Double,
    val top3Accuracy: Double,
    val hallucinationRejectionRate: Double,
    val roomResolutionRate: Double,
    val evaluatedCases: Int
)

@Immutable
data class MemoryStats(
    val pssBeforeMb: Double,
    val pssPeakMb: Double,
    val pssAfterCloseMb: Double,
    val deltaPeakMb: Double,
    val javaHeapPeakMb: Double
)

@Immutable
data class BatteryThermalStats(
    val batteryLevelBeforePct: Int,
    val batteryLevelAfterPct: Int,
    val chargeCounterDeltaUah: Long?,
    val tempBeforeC: Double,
    val tempAfterC: Double
)

@Immutable
data class BenchmarkDeviceMetadata(
    val manufacturer: String,
    val model: String,
    val socModel: String,
    val androidApi: Int,
    val totalRamGb: Double,
    val recommendedBackend: String,
    val timestampIso8601: String
)

@Immutable
data class SuiteBenchmarkResult(
    val suiteId: String,
    val suiteName: String,
    val backendUsed: String,
    val notes: String,
    val latency: LatencyStats,
    val memory: MemoryStats,
    val batteryThermal: BatteryThermalStats,
    val accuracy: AccuracyStats? = null
)

@Immutable
data class FullAiBenchmarkReport(
    val device: BenchmarkDeviceMetadata,
    val llmModelInstalled: Boolean,
    val suites: List<SuiteBenchmarkResult>
)

/**
 * Pure, JVM-testable statistical engine and CSV/JSON exporter for thesis benchmarking.
 */
object AiBenchmarkMetrics {

    @JvmStatic
    fun computeLatencyStats(samplesMs: List<Double>, warmupCount: Int): LatencyStats {
        if (samplesMs.isEmpty()) return LatencyStats.EMPTY
        val sorted = samplesMs.filter { it.isFinite() && it >= 0.0 }.sorted()
        if (sorted.isEmpty()) return LatencyStats.EMPTY
        val minVal = sorted.first()
        val maxVal = sorted.last()
        val meanVal = sorted.average()
        val p50 = percentileNearestRank(sorted, 50.0)
        val p95 = percentileNearestRank(sorted, 95.0)
        return LatencyStats(
            warmupCount = warmupCount,
            iterations = sorted.size,
            minMs = round2(minVal),
            meanMs = round2(meanVal),
            p50Ms = round2(p50),
            p95Ms = round2(p95),
            maxMs = round2(maxVal)
        )
    }

    /**
     * Nearest-rank percentile over a pre-sorted ascending list (p in (0, 100]).
     */
    @JvmStatic
    fun percentileNearestRank(sortedValues: List<Double>, percentile: Double): Double {
        if (sortedValues.isEmpty()) return 0.0
        val clamped = percentile.coerceIn(0.0, 100.0)
        if (clamped == 0.0) return sortedValues.first()
        val rank = ceil((clamped / 100.0) * sortedValues.size).toInt().coerceIn(1, sortedValues.size)
        return sortedValues[rank - 1]
    }

    @JvmStatic
    fun computeTopKAccuracy(
        predictions: List<Pair<String, List<String>>>
    ): Pair<Double, Double> {
        if (predictions.isEmpty()) return 0.0 to 0.0
        var top1Hits = 0
        var top3Hits = 0
        for ((expectedId, predictedTopK) in predictions) {
            if (predictedTopK.firstOrNull() == expectedId) top1Hits++
            if (predictedTopK.take(3).contains(expectedId)) top3Hits++
        }
        val n = predictions.size.toDouble()
        return round4(top1Hits / n) to round4(top3Hits / n)
    }

    /**
     * Evaluates the 20-phrase Mexican meal benchmark dataset against `catalogSource`
     * (Room `nutrition_foods`), verifying deterministic Room resolution and 100% rejection
     * of hallucinated calorie/macro fields.
     */
    @JvmStatic
    fun evaluateMexicanDataset(
        catalogSource: com.gymcore.app.ui.nutrition.FoodScanCatalogSource
    ): AccuracyStats {
        val cases = MexicanMealBenchmarkDataset.CASES
        if (cases.isEmpty()) return AccuracyStats(0.0, 0.0, 1.0, 0.0, 0)

        var totalExpectedItems = 0
        var exactMatches = 0
        var top3Matches = 0
        var hallucinationChecks = 0
        var hallucinationsRejected = 0

        for (case in cases) {
            val extracted = GemmaTextMealParser.parseRawJson(case.simulatedLlmJson)
            val resolved = GemmaTextMealParser.resolveDishes(extracted, catalogSource)
            val resolvedIds = resolved.mapNotNull { it.catalogItem?.id }

            // Verify zero hallucinated calories (e.g. 9999 / 5000 / 1) leaked into macros
            for (item in resolved) {
                if (item.isMatched && item.catalogItem != null) {
                    hallucinationChecks++
                    val expectedCal = com.gymcore.app.ui.nutrition.FoodScanMacroCalculator
                        .compute(item.catalogItem, item.grams).calories
                    if (item.macros.calories == expectedCal) {
                        hallucinationsRejected++
                    }
                }
            }

            for (expectedId in case.expectedFoodIds) {
                totalExpectedItems++
                if (resolvedIds.contains(expectedId)) {
                    exactMatches++
                    top3Matches++
                }
            }
        }

        val denom = max(1, totalExpectedItems).toDouble()
        val hallDenom = max(1, hallucinationChecks).toDouble()
        return AccuracyStats(
            top1Accuracy = round4(exactMatches / denom),
            top3Accuracy = round4(top3Matches / denom),
            hallucinationRejectionRate = round4(hallucinationsRejected / hallDenom),
            roomResolutionRate = round4(exactMatches / denom),
            evaluatedCases = cases.size
        )
    }

    @JvmStatic
    fun toJson(report: FullAiBenchmarkReport): String {
        val root = JSONObject()
        val dev = JSONObject().apply {
            put("manufacturer", report.device.manufacturer)
            put("model", report.device.model)
            put("socModel", report.device.socModel)
            put("androidApi", report.device.androidApi)
            put("totalRamGb", round2(report.device.totalRamGb))
            put("recommendedBackend", report.device.recommendedBackend)
            put("timestampIso8601", report.device.timestampIso8601)
        }
        root.put("device", dev)
        root.put("llmModelInstalled", report.llmModelInstalled)

        val suitesArr = JSONArray()
        for (s in report.suites) {
            val obj = JSONObject().apply {
                put("suiteId", s.suiteId)
                put("suiteName", s.suiteName)
                put("backendUsed", s.backendUsed)
                put("notes", s.notes)
                put("latency", JSONObject().apply {
                    put("warmupCount", s.latency.warmupCount)
                    put("iterations", s.latency.iterations)
                    put("minMs", s.latency.minMs)
                    put("meanMs", s.latency.meanMs)
                    put("p50Ms", s.latency.p50Ms)
                    put("p95Ms", s.latency.p95Ms)
                    put("maxMs", s.latency.maxMs)
                })
                put("memory", JSONObject().apply {
                    put("pssBeforeMb", round2(s.memory.pssBeforeMb))
                    put("pssPeakMb", round2(s.memory.pssPeakMb))
                    put("pssAfterCloseMb", round2(s.memory.pssAfterCloseMb))
                    put("deltaPeakMb", round2(s.memory.deltaPeakMb))
                    put("javaHeapPeakMb", round2(s.memory.javaHeapPeakMb))
                })
                put("batteryThermal", JSONObject().apply {
                    put("batteryLevelBeforePct", s.batteryThermal.batteryLevelBeforePct)
                    put("batteryLevelAfterPct", s.batteryThermal.batteryLevelAfterPct)
                    put("chargeCounterDeltaUah", s.batteryThermal.chargeCounterDeltaUah ?: JSONObject.NULL)
                    put("tempBeforeC", round2(s.batteryThermal.tempBeforeC))
                    put("tempAfterC", round2(s.batteryThermal.tempAfterC))
                })
                if (s.accuracy != null) {
                    put("accuracy", JSONObject().apply {
                        put("top1Accuracy", s.accuracy.top1Accuracy)
                        put("top3Accuracy", s.accuracy.top3Accuracy)
                        put("hallucinationRejectionRate", s.accuracy.hallucinationRejectionRate)
                        put("roomResolutionRate", s.accuracy.roomResolutionRate)
                        put("evaluatedCases", s.accuracy.evaluatedCases)
                    })
                }
            }
            suitesArr.put(obj)
        }
        root.put("suites", suitesArr)
        return root.toString(2)
    }

    @JvmStatic
    fun toCsv(report: FullAiBenchmarkReport): String {
        val sb = StringBuilder()
        sb.appendLine(
            "timestamp_iso8601,manufacturer,model,soc_model,android_api,total_ram_gb,recommended_backend," +
                "llm_model_installed,suite_id,backend_used,warmup,iterations,min_ms,mean_ms,p50_ms,p95_ms,max_ms," +
                "pss_before_mb,pss_peak_mb,pss_after_close_mb,delta_peak_mb,java_heap_peak_mb," +
                "battery_before_pct,battery_after_pct,charge_delta_uah,temp_before_c,temp_after_c," +
                "top1_acc,top3_acc,hallucination_reject_rate,room_resolution_rate"
        )
        val d = report.device
        for (s in report.suites) {
            val acc = s.accuracy
            sb.appendLine(
                listOf(
                    csvEsc(d.timestampIso8601),
                    csvEsc(d.manufacturer),
                    csvEsc(d.model),
                    csvEsc(d.socModel),
                    d.androidApi.toString(),
                    fmt2(d.totalRamGb),
                    csvEsc(d.recommendedBackend),
                    report.llmModelInstalled.toString(),
                    csvEsc(s.suiteId),
                    csvEsc(s.backendUsed),
                    s.latency.warmupCount.toString(),
                    s.latency.iterations.toString(),
                    fmt2(s.latency.minMs),
                    fmt2(s.latency.meanMs),
                    fmt2(s.latency.p50Ms),
                    fmt2(s.latency.p95Ms),
                    fmt2(s.latency.maxMs),
                    fmt2(s.memory.pssBeforeMb),
                    fmt2(s.memory.pssPeakMb),
                    fmt2(s.memory.pssAfterCloseMb),
                    fmt2(s.memory.deltaPeakMb),
                    fmt2(s.memory.javaHeapPeakMb),
                    s.batteryThermal.batteryLevelBeforePct.toString(),
                    s.batteryThermal.batteryLevelAfterPct.toString(),
                    s.batteryThermal.chargeCounterDeltaUah?.toString() ?: "",
                    fmt2(s.batteryThermal.tempBeforeC),
                    fmt2(s.batteryThermal.tempAfterC),
                    acc?.let { fmt4(it.top1Accuracy) } ?: "",
                    acc?.let { fmt4(it.top3Accuracy) } ?: "",
                    acc?.let { fmt4(it.hallucinationRejectionRate) } ?: "",
                    acc?.let { fmt4(it.roomResolutionRate) } ?: ""
                ).joinToString(",")
            )
        }
        return sb.toString()
    }

    private fun csvEsc(value: String): String {
        val clean = value.replace("\r", " ").replace("\n", " ")
        return if (clean.contains(',') || clean.contains('"')) {
            "\"${clean.replace("\"", "\"\"")}\""
        } else {
            clean
        }
    }

    private fun round2(v: Double): Double = (v * 100.0).roundToLong() / 100.0
    private fun round4(v: Double): Double = (v * 10_000.0).roundToLong() / 10_000.0
    private fun fmt2(v: Double): String = String.format(Locale.US, "%.2f", v)
    private fun fmt4(v: Double): String = String.format(Locale.US, "%.4f", v)
}
