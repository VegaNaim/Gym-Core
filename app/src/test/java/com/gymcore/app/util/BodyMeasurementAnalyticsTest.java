package com.gymcore.app.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import com.gymcore.app.data.local.BodyMeasurementEntity;
import com.gymcore.app.utils.UnitConverter;

import org.junit.Test;

import java.util.Arrays;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

public class BodyMeasurementAnalyticsTest {

    private static final TimeZone UTC = TimeZone.getTimeZone("UTC");

    @Test
    public void computesCalendar7DayMovingAverageAccuratelyAcrossGapsAndSameDayWeighIns() {
        long day1Morning = utcMillis(2026, 11, 1, 7, 0);
        long day1Evening = utcMillis(2026, 11, 1, 20, 0);
        long day2 = utcMillis(2026, 11, 2, 8, 0);
        long day4 = utcMillis(2026, 11, 4, 8, 0);
        long day8 = utcMillis(2026, 11, 8, 8, 0); // 7-day window is [Nov 2..Nov 8], excludes Nov 1

        List<BodyMeasurementEntity> records = Arrays.asList(
                weightEntry(day1Morning, 80.4),
                weightEntry(day1Evening, 80.0), // same-day avg = 80.2
                weightEntry(day2, 80.0),
                weightEntry(day4, 79.6),
                weightEntry(day8, 79.0)
        );

        List<BodyMeasurementAnalytics.SeriesPoint> series = BodyMeasurementAnalytics.computeSeries(
                records, BodyMeasurementAnalytics.Metric.WEIGHT,
                BodyMeasurementAnalytics.TimeRange.ALL, day8, UTC);

        assertEquals(4, series.size());
        assertEquals(80.2, series.get(0).value, 0.001);
        assertNotNull(series.get(0).movingAverage7d);
        assertEquals(80.2, series.get(0).movingAverage7d, 0.001);

        assertEquals(80.0, series.get(1).value, 0.001);
        assertEquals((80.2 + 80.0) / 2.0, series.get(1).movingAverage7d, 0.001);

        assertEquals(79.6, series.get(2).value, 0.001);
        assertEquals((80.2 + 80.0 + 79.6) / 3.0, series.get(2).movingAverage7d, 0.001);

        // On Nov 8, window [Nov 2..Nov 8] includes Nov 2 (80.0), Nov 4 (79.6), Nov 8 (79.0) only
        assertEquals(79.0, series.get(3).value, 0.001);
        assertEquals((80.0 + 79.6 + 79.0) / 3.0, series.get(3).movingAverage7d, 0.001);
    }

    @Test
    public void rangeFilterPreservesTrailing7DayMovingAverageBaselineAtBoundary() {
        List<BodyMeasurementEntity> records = Arrays.asList(
                weightEntry(utcMillis(2026, 11, 1, 8, 0), 82.0),
                weightEntry(utcMillis(2026, 11, 2, 8, 0), 81.0),
                weightEntry(utcMillis(2026, 11, 3, 8, 0), 80.0),
                weightEntry(utcMillis(2026, 11, 4, 8, 0), 79.0),
                weightEntry(utcMillis(2026, 11, 10, 8, 0), 78.0)
        );

        long now = utcMillis(2026, 11, 10, 8, 0);
        List<BodyMeasurementAnalytics.SeriesPoint> last7d = BodyMeasurementAnalytics.computeSeries(
                records, BodyMeasurementAnalytics.Metric.WEIGHT,
                BodyMeasurementAnalytics.TimeRange.DAYS_7, now, UTC);

        // Cutoff is Nov 3 08:00 -> Nov 3, Nov 4, Nov 10 included
        assertEquals(3, last7d.size());
        // Nov 3 boundary point MUST still average Nov 1, Nov 2, Nov 3 = (82+81+80)/3 = 81.0
        assertEquals(80.0, last7d.get(0).value, 0.001);
        assertEquals(81.0, last7d.get(0).movingAverage7d, 0.001);
        // Nov 4 averages Nov 1..Nov 4 = 80.5
        assertEquals(80.5, last7d.get(1).movingAverage7d, 0.001);
        // Nov 10 window is [Nov 4..Nov 10] -> averages Nov 4 (79.0) + Nov 10 (78.0) = 78.5
        assertEquals(78.5, last7d.get(2).movingAverage7d, 0.001);
    }

    @Test
    public void computesNonWeightMetricsSummaryAndIgnoresDeletedEntries() {
        BodyMeasurementEntity first = new BodyMeasurementEntity();
        first.dateEpochMillis = utcMillis(2026, 11, 1, 8, 0);
        first.weightKg = 80.0;
        first.waistCm = 86.0;
        first.bodyFatPercent = 18.5;

        BodyMeasurementEntity deleted = new BodyMeasurementEntity();
        deleted.dateEpochMillis = utcMillis(2026, 11, 5, 8, 0);
        deleted.weightKg = 60.0;
        deleted.waistCm = 70.0;
        deleted.isDeleted = true;

        BodyMeasurementEntity latest = new BodyMeasurementEntity();
        latest.dateEpochMillis = utcMillis(2026, 11, 10, 8, 0);
        latest.weightKg = 78.5;
        latest.waistCm = 84.2;
        latest.armCm = 39.0;

        List<BodyMeasurementEntity> list = Arrays.asList(first, deleted, latest);
        List<BodyMeasurementAnalytics.SeriesPoint> waistSeries = BodyMeasurementAnalytics.computeSeries(
                list, BodyMeasurementAnalytics.Metric.WAIST,
                BodyMeasurementAnalytics.TimeRange.ALL, latest.dateEpochMillis, UTC);

        assertEquals(2, waistSeries.size());
        assertEquals(86.0, waistSeries.get(0).value, 0.001);
        assertEquals(84.2, waistSeries.get(1).value, 0.001);
        assertNull(waistSeries.get(0).movingAverage7d);

        BodyMeasurementAnalytics.Summary summary =
                BodyMeasurementAnalytics.computeSummary(list, latest.dateEpochMillis, UTC);
        assertEquals(2, summary.totalActiveEntries);
        assertEquals(78.5, summary.latestWeightKg, 0.001);
        assertEquals(84.2, summary.latestWaistCm, 0.001);
        assertEquals(18.5, summary.latestBodyFatPercent, 0.001);
        assertNotNull(summary.movingAvg7dKg);
        assertNotNull(summary.weightTrend7dKg);
        assertEquals(-1.5, summary.weightTrend7dKg, 0.001);
    }

    @Test
    public void convertsWeightKgLbAndLengthCmInRoundTripAccurately() {
        double weightKg = 80.0;
        double weightLb = UnitConverter.fromStorageKg(weightKg, UnitConverter.UNIT_LB);
        assertEquals(176.37, weightLb, 0.02);
        assertEquals(weightKg, UnitConverter.toStorageKg(weightLb, UnitConverter.UNIT_LB), 0.01);
        assertEquals(weightKg, UnitConverter.fromStorageKg(weightKg, UnitConverter.UNIT_KG), 0.0001);

        double waistCm = 85.0;
        double waistIn = UnitConverter.fromStorageCm(waistCm, UnitConverter.UNIT_IN);
        assertEquals(33.46, waistIn, 0.02);
        assertEquals(waistCm, UnitConverter.toStorageCm(waistIn, UnitConverter.UNIT_IN), 0.01);
        assertEquals(waistCm, UnitConverter.fromStorageCm(waistCm, UnitConverter.UNIT_CM), 0.0001);

        assertEquals("85.0 cm", UnitConverter.formatLength(waistCm, UnitConverter.UNIT_CM));
        assertEquals("33.5 in", UnitConverter.formatLength(waistCm, UnitConverter.UNIT_IN));
    }

    @Test
    public void computesBilateralSymmetryDeltaAccurately() {
        assertEquals(-0.5, BodyMeasurementAnalytics.computeSymmetryDelta(38.0, 38.5), 0.001);
        assertEquals(0.0, BodyMeasurementAnalytics.computeSymmetryDelta(60.0, 60.0), 0.001);
        assertNull(BodyMeasurementAnalytics.computeSymmetryDelta(38.0, null));
        assertNull(BodyMeasurementAnalytics.computeSymmetryDelta(null, 38.5));
    }

    private static BodyMeasurementEntity weightEntry(long ts, double weightKg) {
        BodyMeasurementEntity e = new BodyMeasurementEntity();
        e.dateEpochMillis = ts;
        e.weightKg = weightKg;
        return e;
    }

    private static long utcMillis(int year, int month1Based, int day, int hour, int minute) {
        Calendar cal = Calendar.getInstance(UTC);
        cal.set(Calendar.YEAR, year);
        cal.set(Calendar.MONTH, month1Based - 1);
        cal.set(Calendar.DAY_OF_MONTH, day);
        cal.set(Calendar.HOUR_OF_DAY, hour);
        cal.set(Calendar.MINUTE, minute);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }
}
