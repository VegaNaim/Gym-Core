package com.gymcore.app.util

import com.gymcore.app.data.local.BodyMeasurementEntity
import com.gymcore.app.utils.UnitConverter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class BodyMeasurementAnalyticsTest {

    companion object {
        private val UTC = TimeZone.getTimeZone("UTC")
    }

    @Test
    fun computesCalendar7DayMovingAverageAccuratelyAcrossGapsAndSameDayWeighIns() {
        val day1Morning = utcMillis(2026, 11, 1, 7, 0)
        val day1Evening = utcMillis(2026, 11, 1, 20, 0)
        val day2 = utcMillis(2026, 11, 2, 8, 0)
        val day4 = utcMillis(2026, 11, 4, 8, 0)
        val day8 = utcMillis(2026, 11, 8, 8, 0)

        val records = listOf(
            weightEntry(day1Morning, 80.4),
            weightEntry(day1Evening, 80.0),
            weightEntry(day2, 80.0),
            weightEntry(day4, 79.6),
            weightEntry(day8, 79.0)
        )

        val series = BodyMeasurementAnalytics.computeSeries(
            records, BodyMeasurementAnalytics.Metric.WEIGHT,
            BodyMeasurementAnalytics.TimeRange.ALL, day8, UTC
        )

        assertEquals(4, series.size)
        assertEquals(80.2, series[0].value, 0.001)
        assertNotNull(series[0].movingAverage7d)
        assertEquals(80.2, series[0].movingAverage7d!!, 0.001)

        assertEquals(80.0, series[1].value, 0.001)
        assertEquals((80.2 + 80.0) / 2.0, series[1].movingAverage7d!!, 0.001)

        assertEquals(79.6, series[2].value, 0.001)
        assertEquals((80.2 + 80.0 + 79.6) / 3.0, series[2].movingAverage7d!!, 0.001)

        assertEquals(79.0, series[3].value, 0.001)
        assertEquals((80.0 + 79.6 + 79.0) / 3.0, series[3].movingAverage7d!!, 0.001)
    }

    @Test
    fun rangeFilterPreservesTrailing7DayMovingAverageBaselineAtBoundary() {
        val records = listOf(
            weightEntry(utcMillis(2026, 11, 1, 8, 0), 82.0),
            weightEntry(utcMillis(2026, 11, 2, 8, 0), 81.0),
            weightEntry(utcMillis(2026, 11, 3, 8, 0), 80.0),
            weightEntry(utcMillis(2026, 11, 4, 8, 0), 79.0),
            weightEntry(utcMillis(2026, 11, 10, 8, 0), 78.0)
        )

        val now = utcMillis(2026, 11, 10, 8, 0)
        val last7d = BodyMeasurementAnalytics.computeSeries(
            records, BodyMeasurementAnalytics.Metric.WEIGHT,
            BodyMeasurementAnalytics.TimeRange.DAYS_7, now, UTC
        )

        assertEquals(3, last7d.size)
        assertEquals(80.0, last7d[0].value, 0.001)
        assertEquals(81.0, last7d[0].movingAverage7d!!, 0.001)
        assertEquals(80.5, last7d[1].movingAverage7d!!, 0.001)
        assertEquals(78.5, last7d[2].movingAverage7d!!, 0.001)
    }

    @Test
    fun computesNonWeightMetricsSummaryAndIgnoresDeletedEntries() {
        val first = BodyMeasurementEntity().apply {
            dateEpochMillis = utcMillis(2026, 11, 1, 8, 0)
            weightKg = 80.0
            waistCm = 86.0
            bodyFatPercent = 18.5
        }
        val deleted = BodyMeasurementEntity().apply {
            dateEpochMillis = utcMillis(2026, 11, 5, 8, 0)
            weightKg = 60.0
            waistCm = 70.0
            isDeleted = true
        }
        val latest = BodyMeasurementEntity().apply {
            dateEpochMillis = utcMillis(2026, 11, 10, 8, 0)
            weightKg = 78.5
            waistCm = 84.2
            armCm = 39.0
        }

        val list = listOf(first, deleted, latest)
        val waistSeries = BodyMeasurementAnalytics.computeSeries(
            list, BodyMeasurementAnalytics.Metric.WAIST,
            BodyMeasurementAnalytics.TimeRange.ALL, latest.dateEpochMillis, UTC
        )

        assertEquals(2, waistSeries.size)
        assertEquals(86.0, waistSeries[0].value, 0.001)
        assertEquals(84.2, waistSeries[1].value, 0.001)
        assertNull(waistSeries[0].movingAverage7d)

        val summary = BodyMeasurementAnalytics.computeSummary(list, latest.dateEpochMillis, UTC)
        assertEquals(2, summary.totalActiveEntries)
        assertEquals(78.5, summary.latestWeightKg!!, 0.001)
        assertEquals(84.2, summary.latestWaistCm!!, 0.001)
        assertEquals(18.5, summary.latestBodyFatPercent!!, 0.001)
        assertNotNull(summary.movingAvg7dKg)
        assertNotNull(summary.weightTrend7dKg)
        assertEquals(-1.5, summary.weightTrend7dKg!!, 0.001)
    }

    @Test
    fun convertsWeightKgLbAndLengthCmInRoundTripAccurately() {
        val weightKg = 80.0
        val weightLb = UnitConverter.fromStorageKg(weightKg, UnitConverter.UNIT_LB)
        assertEquals(176.37, weightLb, 0.02)
        assertEquals(weightKg, UnitConverter.toStorageKg(weightLb, UnitConverter.UNIT_LB), 0.01)
        assertEquals(weightKg, UnitConverter.fromStorageKg(weightKg, UnitConverter.UNIT_KG), 0.0001)

        val waistCm = 85.0
        val waistIn = UnitConverter.fromStorageCm(waistCm, UnitConverter.UNIT_IN)
        assertEquals(33.46, waistIn, 0.02)
        assertEquals(waistCm, UnitConverter.toStorageCm(waistIn, UnitConverter.UNIT_IN), 0.01)
        assertEquals(waistCm, UnitConverter.fromStorageCm(waistCm, UnitConverter.UNIT_CM), 0.0001)

        assertEquals("85.0 cm", UnitConverter.formatLength(waistCm, UnitConverter.UNIT_CM))
        assertEquals("33.5 in", UnitConverter.formatLength(waistCm, UnitConverter.UNIT_IN))
    }

    @Test
    fun computesBilateralSymmetryDeltaAccurately() {
        assertEquals(-0.5, BodyMeasurementAnalytics.computeSymmetryDelta(38.0, 38.5)!!, 0.001)
        assertEquals(0.0, BodyMeasurementAnalytics.computeSymmetryDelta(60.0, 60.0)!!, 0.001)
        assertNull(BodyMeasurementAnalytics.computeSymmetryDelta(38.0, null))
        assertNull(BodyMeasurementAnalytics.computeSymmetryDelta(null, 38.5))
    }

    private fun weightEntry(ts: Long, weightKg: Double): BodyMeasurementEntity =
        BodyMeasurementEntity().apply {
            dateEpochMillis = ts
            this.weightKg = weightKg
        }

    private fun utcMillis(year: Int, month1Based: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance(UTC).apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month1Based - 1)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
}
