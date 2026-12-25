package com.gymcore.app.util

import com.gymcore.app.data.local.BodyMeasurementEntity
import java.util.Calendar
import java.util.TimeZone
import java.util.TreeMap

/**
 * Pure JVM-testable analytics engine for [BodyMeasurementEntity]:
 * - Computes canonical daily series per metric (weight, waist, chest, hip, arm, thigh, body fat %).
 * - Computes a true calendar 7-day trailing moving average for body weight.
 * - Filters ranges (7D, 30D, 3M, 1Y, ALL) after computing the 7-day window.
 */
object BodyMeasurementAnalytics {

    const val DAY_MILLIS = 24L * 60L * 60L * 1000L

    enum class Metric {
        WEIGHT,
        NECK,
        WAIST,
        CHEST,
        HIP,
        ARM,
        FOREARM,
        THIGH,
        CALF,
        BODY_FAT;

        fun isBilateral(): Boolean =
            this == ARM || this == FOREARM || this == THIGH || this == CALF

        fun extractCanonicalValue(entity: BodyMeasurementEntity): Double? = when (this) {
            WEIGHT -> validPositive(entity.weightKg)
            NECK -> validPositive(entity.neckCm)
            WAIST -> validPositive(entity.waistCm)
            CHEST -> validPositive(entity.chestCm)
            HIP -> validPositive(entity.hipCm)
            ARM -> averagePairOrFallback(entity.leftArmCm, entity.rightArmCm, entity.armCm)
            FOREARM -> averagePairOrFallback(entity.leftForearmCm, entity.rightForearmCm, null)
            THIGH -> averagePairOrFallback(entity.leftThighCm, entity.rightThighCm, entity.thighCm)
            CALF -> averagePairOrFallback(entity.leftCalfCm, entity.rightCalfCm, null)
            BODY_FAT -> validPercent(entity.effectiveBodyFatPercent())
        }

        fun extractLeftCm(entity: BodyMeasurementEntity): Double? = when (this) {
            ARM -> validPositive(entity.leftArmCm ?: entity.armCm)
            FOREARM -> validPositive(entity.leftForearmCm)
            THIGH -> validPositive(entity.leftThighCm ?: entity.thighCm)
            CALF -> validPositive(entity.leftCalfCm)
            else -> null
        }

        fun extractRightCm(entity: BodyMeasurementEntity): Double? = when (this) {
            ARM -> validPositive(entity.rightArmCm ?: entity.armCm)
            FOREARM -> validPositive(entity.rightForearmCm)
            THIGH -> validPositive(entity.rightThighCm ?: entity.thighCm)
            CALF -> validPositive(entity.rightCalfCm)
            else -> null
        }
    }

    class BilateralPoint(
        @JvmField val dateEpochMillis: Long,
        @JvmField val leftCm: Double?,
        @JvmField val rightCm: Double?
    )

    class BodyFatSeriesPoint(
        @JvmField val dateEpochMillis: Long,
        @JvmField val manualPercent: Double?,
        @JvmField val navyPercent: Double?,
        @JvmField val classicPercent: Double?
    )

    enum class TimeRange(@JvmField val days: Int) {
        DAYS_7(7),
        DAYS_30(30),
        MONTHS_3(90),
        YEAR_1(365),
        ALL(0);

        fun cutoffEpochMillis(nowEpochMillis: Long): Long =
            if (days <= 0) Long.MIN_VALUE else nowEpochMillis - (days * DAY_MILLIS)
    }

    class SeriesPoint(
        @JvmField val dateEpochMillis: Long,
        @JvmField val value: Double,
        @JvmField val movingAverage7d: Double?
    )

    class Summary(
        @JvmField val totalActiveEntries: Int,
        @JvmField val latestDateEpochMillis: Long,
        @JvmField val latestWeightKg: Double?,
        @JvmField val movingAvg7dKg: Double?,
        @JvmField val weightTrend7dKg: Double?,
        @JvmField val latestWaistCm: Double?,
        @JvmField val latestBodyFatPercent: Double?
    )

    private class DailyAggregate(
        val dayNumber: Long,
        var latestTimestamp: Long,
        firstValue: Double
    ) {
        var sum: Double = firstValue
        var count: Int = 1

        fun add(timestamp: Long, value: Double) {
            sum += value
            count++
            if (timestamp > latestTimestamp) latestTimestamp = timestamp
        }

        fun average(): Double = sum / count
    }

    @JvmStatic
    @JvmOverloads
    fun computeSeries(
        records: List<BodyMeasurementEntity>?,
        metric: Metric,
        range: TimeRange,
        nowEpochMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): List<SeriesPoint> {
        if (records.isNullOrEmpty()) return emptyList()
        val dailyPoints = aggregateByCalendarDay(records, metric, timeZone)
        if (dailyPoints.isEmpty()) return emptyList()

        val cutoff = range.cutoffEpochMillis(nowEpochMillis)
        val computeMa7 = metric == Metric.WEIGHT

        val result = ArrayList<SeriesPoint>()
        for (i in dailyPoints.indices) {
            val current = dailyPoints[i]
            var ma7: Double? = null
            if (computeMa7) {
                var windowSum = 0.0
                var windowCount = 0
                val windowStartDay = current.dayNumber - 6L
                for (j in i downTo 0) {
                    val prev = dailyPoints[j]
                    if (prev.dayNumber < windowStartDay) break
                    windowSum += prev.average()
                    windowCount++
                }
                if (windowCount > 0) ma7 = windowSum / windowCount
            }
            if (current.latestTimestamp >= cutoff) {
                result.add(SeriesPoint(current.latestTimestamp, current.average(), ma7))
            }
        }
        return result
    }

    @JvmStatic
    @JvmOverloads
    fun computeSummary(
        records: List<BodyMeasurementEntity>?,
        nowEpochMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Summary {
        if (records.isNullOrEmpty()) return Summary(0, 0L, null, null, null, null, null)
        val active = records
            .filter { it != null && !it.isDeleted && it.hasAnyMeasurement() }
            .sortedByDescending { it.dateEpochMillis }
        if (active.isEmpty()) return Summary(0, 0L, null, null, null, null, null)

        val latestTs = active[0].dateEpochMillis
        val latestWeight = findLatestMetric(active, Metric.WEIGHT)
        val latestWaist = findLatestMetric(active, Metric.WAIST)
        val latestBodyFat = findLatestMetric(active, Metric.BODY_FAT)

        val allWeights = computeSeries(active, Metric.WEIGHT, TimeRange.ALL, nowEpochMillis, timeZone)
        var latestMa7: Double? = null
        var trend7d: Double? = null
        if (allWeights.isNotEmpty()) {
            val last = allWeights.last()
            latestMa7 = last.movingAverage7d
            if (allWeights.size >= 2 && latestMa7 != null) {
                val targetBaselineTs = last.dateEpochMillis - (7L * DAY_MILLIS)
                var baseline: SeriesPoint? = null
                for (i in allWeights.size - 2 downTo 0) {
                    val candidate = allWeights[i]
                    baseline = candidate
                    if (candidate.dateEpochMillis <= targetBaselineTs) break
                }
                if (baseline?.movingAverage7d != null) {
                    trend7d = latestMa7 - baseline.movingAverage7d
                }
            }
        }

        return Summary(
            active.size,
            latestTs,
            latestWeight,
            latestMa7,
            trend7d,
            latestWaist,
            latestBodyFat
        )
    }

    private fun findLatestMetric(
        descendingRecords: List<BodyMeasurementEntity>,
        metric: Metric
    ): Double? {
        for (e in descendingRecords) {
            metric.extractCanonicalValue(e)?.let { return it }
        }
        return null
    }

    private fun aggregateByCalendarDay(
        records: List<BodyMeasurementEntity>,
        metric: Metric,
        timeZone: TimeZone
    ): List<DailyAggregate> {
        val byDay = TreeMap<Long, DailyAggregate>()
        val cal = Calendar.getInstance(timeZone)
        for (entity in records) {
            if (entity == null || entity.isDeleted) continue
            val value = metric.extractCanonicalValue(entity) ?: continue
            val dayNum = calendarDayNumber(cal, entity.dateEpochMillis)
            val agg = byDay[dayNum]
            if (agg == null) {
                byDay[dayNum] = DailyAggregate(dayNum, entity.dateEpochMillis, value)
            } else {
                agg.add(entity.dateEpochMillis, value)
            }
        }
        return ArrayList(byDay.values)
    }

    /**
     * Converts an epoch timestamp to a monotonically increasing local calendar day number
     * independent of DST 23h/25h transitions (Howard Hinnant civil-to-days algorithm).
     */
    @JvmStatic
    internal fun calendarDayNumber(cal: Calendar, epochMillis: Long): Long {
        cal.timeInMillis = epochMillis
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) + 1
        val day = cal.get(Calendar.DAY_OF_MONTH)
        val y = (year - if (month <= 2) 1 else 0).toLong()
        val era = (if (y >= 0) y else y - 399) / 400
        val yoe = y - era * 400
        val doy = (153L * (month + if (month > 2) -3 else 9) + 2) / 5 + day - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146097 + doe - 719468
    }

    private fun validPositive(value: Double?): Double? =
        if (value == null || !value.isFinite() || value <= 0.0) null else value

    private fun validPercent(value: Double?): Double? =
        if (value == null || !value.isFinite() || value < 1.0 || value > 75.0) null else value

    private fun averagePairOrFallback(
        left: Double?,
        right: Double?,
        legacyFallback: Double?
    ): Double? {
        val l = validPositive(left)
        val r = validPositive(right)
        return when {
            l != null && r != null -> (l + r) / 2.0
            l != null -> l
            r != null -> r
            else -> validPositive(legacyFallback)
        }
    }

    @JvmStatic
    fun computeBilateralSeries(
        records: List<BodyMeasurementEntity>?,
        metric: Metric,
        range: TimeRange,
        nowEpochMillis: Long
    ): List<BilateralPoint> {
        if (records.isNullOrEmpty() || !metric.isBilateral()) return emptyList()
        val cutoff = range.cutoffEpochMillis(nowEpochMillis)
        return records
            .filter { e ->
                e != null && !e.isDeleted && e.dateEpochMillis >= cutoff &&
                    (metric.extractLeftCm(e) != null || metric.extractRightCm(e) != null)
            }
            .sortedBy { it.dateEpochMillis }
            .map { e -> BilateralPoint(e.dateEpochMillis, metric.extractLeftCm(e), metric.extractRightCm(e)) }
    }

    @JvmStatic
    fun computeBodyFatSeries(
        records: List<BodyMeasurementEntity>?,
        range: TimeRange,
        nowEpochMillis: Long
    ): List<BodyFatSeriesPoint> {
        if (records.isNullOrEmpty()) return emptyList()
        val cutoff = range.cutoffEpochMillis(nowEpochMillis)
        return records
            .filter { e ->
                e != null && !e.isDeleted && e.dateEpochMillis >= cutoff &&
                    (validPercent(e.bodyFatPercent) != null ||
                        validPercent(e.navyBodyFatPercent) != null ||
                        validPercent(e.classicBodyFatPercent) != null)
            }
            .sortedBy { it.dateEpochMillis }
            .map { e ->
                BodyFatSeriesPoint(
                    e.dateEpochMillis,
                    validPercent(e.bodyFatPercent),
                    validPercent(e.navyBodyFatPercent),
                    validPercent(e.classicBodyFatPercent)
                )
            }
    }

    @JvmStatic
    fun computeSymmetryDelta(leftCm: Double?, rightCm: Double?): Double? {
        val l = validPositive(leftCm) ?: return null
        val r = validPositive(rightCm) ?: return null
        return l - r
    }
}
