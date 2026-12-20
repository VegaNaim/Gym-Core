package com.gymcore.app.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.gymcore.app.data.local.BodyMeasurementEntity;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.TreeMap;

/**
 * Pure JVM-testable analytics engine for {@link BodyMeasurementEntity}:
 * - Computes canonical daily series per metric (weight, waist, chest, hip, arm, thigh, body fat %).
 * - Computes a true calendar 7-day trailing moving average for body weight so water/glycogen
 *   noise is smoothed accurately even when weigh-ins are irregular or logged multiple times a day.
 * - Filters ranges (7D, 30D, 3M, 1Y, ALL) after computing the 7-day window so boundary points
 *   reflect their real trailing 7-day baseline.
 */
public final class BodyMeasurementAnalytics {

    public static final long DAY_MILLIS = 24L * 60L * 60L * 1000L;

    private BodyMeasurementAnalytics() {
    }

    public enum Metric {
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

        public boolean isBilateral() {
            return this == ARM || this == FOREARM || this == THIGH || this == CALF;
        }

        @Nullable
        public Double extractCanonicalValue(@NonNull BodyMeasurementEntity entity) {
            switch (this) {
                case WEIGHT:
                    return validPositive(entity.weightKg);
                case NECK:
                    return validPositive(entity.neckCm);
                case WAIST:
                    return validPositive(entity.waistCm);
                case CHEST:
                    return validPositive(entity.chestCm);
                case HIP:
                    return validPositive(entity.hipCm);
                case ARM:
                    return averagePairOrFallback(entity.leftArmCm, entity.rightArmCm, entity.armCm);
                case FOREARM:
                    return averagePairOrFallback(entity.leftForearmCm, entity.rightForearmCm, null);
                case THIGH:
                    return averagePairOrFallback(entity.leftThighCm, entity.rightThighCm, entity.thighCm);
                case CALF:
                    return averagePairOrFallback(entity.leftCalfCm, entity.rightCalfCm, null);
                case BODY_FAT:
                    return validPercent(entity.effectiveBodyFatPercent());
                default:
                    return null;
            }
        }

        @Nullable
        public Double extractLeftCm(@NonNull BodyMeasurementEntity entity) {
            switch (this) {
                case ARM:
                    return validPositive(entity.leftArmCm != null ? entity.leftArmCm : entity.armCm);
                case FOREARM:
                    return validPositive(entity.leftForearmCm);
                case THIGH:
                    return validPositive(entity.leftThighCm != null ? entity.leftThighCm : entity.thighCm);
                case CALF:
                    return validPositive(entity.leftCalfCm);
                default:
                    return null;
            }
        }

        @Nullable
        public Double extractRightCm(@NonNull BodyMeasurementEntity entity) {
            switch (this) {
                case ARM:
                    return validPositive(entity.rightArmCm != null ? entity.rightArmCm : entity.armCm);
                case FOREARM:
                    return validPositive(entity.rightForearmCm);
                case THIGH:
                    return validPositive(entity.rightThighCm != null ? entity.rightThighCm : entity.thighCm);
                case CALF:
                    return validPositive(entity.rightCalfCm);
                default:
                    return null;
            }
        }
    }

    public static final class BilateralPoint {
        public final long dateEpochMillis;
        @Nullable
        public final Double leftCm;
        @Nullable
        public final Double rightCm;

        public BilateralPoint(long dateEpochMillis, @Nullable Double leftCm, @Nullable Double rightCm) {
            this.dateEpochMillis = dateEpochMillis;
            this.leftCm = leftCm;
            this.rightCm = rightCm;
        }
    }

    public static final class BodyFatSeriesPoint {
        public final long dateEpochMillis;
        @Nullable
        public final Double manualPercent;
        @Nullable
        public final Double navyPercent;
        @Nullable
        public final Double classicPercent;

        public BodyFatSeriesPoint(long dateEpochMillis,
                                  @Nullable Double manualPercent,
                                  @Nullable Double navyPercent,
                                  @Nullable Double classicPercent) {
            this.dateEpochMillis = dateEpochMillis;
            this.manualPercent = manualPercent;
            this.navyPercent = navyPercent;
            this.classicPercent = classicPercent;
        }
    }

    public enum TimeRange {
        DAYS_7(7),
        DAYS_30(30),
        MONTHS_3(90),
        YEAR_1(365),
        ALL(0);

        public final int days;

        TimeRange(int days) {
            this.days = days;
        }

        public long cutoffEpochMillis(long nowEpochMillis) {
            if (days <= 0) {
                return Long.MIN_VALUE;
            }
            return nowEpochMillis - (days * DAY_MILLIS);
        }
    }

    public static final class SeriesPoint {
        public final long dateEpochMillis;
        public final double value;
        @Nullable
        public final Double movingAverage7d;

        public SeriesPoint(long dateEpochMillis, double value, @Nullable Double movingAverage7d) {
            this.dateEpochMillis = dateEpochMillis;
            this.value = value;
            this.movingAverage7d = movingAverage7d;
        }
    }

    public static final class Summary {
        public final int totalActiveEntries;
        public final long latestDateEpochMillis;
        @Nullable
        public final Double latestWeightKg;
        @Nullable
        public final Double movingAvg7dKg;
        @Nullable
        public final Double weightTrend7dKg;
        @Nullable
        public final Double latestWaistCm;
        @Nullable
        public final Double latestBodyFatPercent;

        public Summary(int totalActiveEntries,
                       long latestDateEpochMillis,
                       @Nullable Double latestWeightKg,
                       @Nullable Double movingAvg7dKg,
                       @Nullable Double weightTrend7dKg,
                       @Nullable Double latestWaistCm,
                       @Nullable Double latestBodyFatPercent) {
            this.totalActiveEntries = totalActiveEntries;
            this.latestDateEpochMillis = latestDateEpochMillis;
            this.latestWeightKg = latestWeightKg;
            this.movingAvg7dKg = movingAvg7dKg;
            this.weightTrend7dKg = weightTrend7dKg;
            this.latestWaistCm = latestWaistCm;
            this.latestBodyFatPercent = latestBodyFatPercent;
        }
    }

    private static final class DailyAggregate {
        final long dayNumber;
        long latestTimestamp;
        double sum;
        int count;

        DailyAggregate(long dayNumber, long timestamp, double firstValue) {
            this.dayNumber = dayNumber;
            this.latestTimestamp = timestamp;
            this.sum = firstValue;
            this.count = 1;
        }

        void add(long timestamp, double value) {
            this.sum += value;
            this.count++;
            if (timestamp > this.latestTimestamp) {
                this.latestTimestamp = timestamp;
            }
        }

        double average() {
            return sum / count;
        }
    }

    @NonNull
    public static List<SeriesPoint> computeSeries(@Nullable List<BodyMeasurementEntity> records,
                                                  @NonNull Metric metric,
                                                  @NonNull TimeRange range,
                                                  long nowEpochMillis) {
        return computeSeries(records, metric, range, nowEpochMillis, TimeZone.getDefault());
    }

    @NonNull
    public static List<SeriesPoint> computeSeries(@Nullable List<BodyMeasurementEntity> records,
                                                  @NonNull Metric metric,
                                                  @NonNull TimeRange range,
                                                  long nowEpochMillis,
                                                  @NonNull TimeZone timeZone) {
        if (records == null || records.isEmpty()) {
            return Collections.emptyList();
        }
        List<DailyAggregate> dailyPoints = aggregateByCalendarDay(records, metric, timeZone);
        if (dailyPoints.isEmpty()) {
            return Collections.emptyList();
        }

        long cutoff = range.cutoffEpochMillis(nowEpochMillis);
        boolean computeMa7 = (metric == Metric.WEIGHT);

        List<SeriesPoint> result = new ArrayList<>();
        for (int i = 0; i < dailyPoints.size(); i++) {
            DailyAggregate current = dailyPoints.get(i);
            Double ma7 = null;
            if (computeMa7) {
                double windowSum = 0.0;
                int windowCount = 0;
                long windowStartDay = current.dayNumber - 6L;
                for (int j = i; j >= 0; j--) {
                    DailyAggregate prev = dailyPoints.get(j);
                    if (prev.dayNumber < windowStartDay) {
                        break;
                    }
                    windowSum += prev.average();
                    windowCount++;
                }
                if (windowCount > 0) {
                    ma7 = windowSum / windowCount;
                }
            }
            if (current.latestTimestamp >= cutoff) {
                result.add(new SeriesPoint(current.latestTimestamp, current.average(), ma7));
            }
        }
        return result;
    }

    @NonNull
    public static Summary computeSummary(@Nullable List<BodyMeasurementEntity> records,
                                         long nowEpochMillis) {
        return computeSummary(records, nowEpochMillis, TimeZone.getDefault());
    }

    @NonNull
    public static Summary computeSummary(@Nullable List<BodyMeasurementEntity> records,
                                         long nowEpochMillis,
                                         @NonNull TimeZone timeZone) {
        if (records == null || records.isEmpty()) {
            return new Summary(0, 0L, null, null, null, null, null);
        }
        List<BodyMeasurementEntity> active = new ArrayList<>();
        for (BodyMeasurementEntity e : records) {
            if (e != null && !e.isDeleted && e.hasAnyMeasurement()) {
                active.add(e);
            }
        }
        if (active.isEmpty()) {
            return new Summary(0, 0L, null, null, null, null, null);
        }
        active.sort(Comparator.comparingLong((BodyMeasurementEntity e) -> e.dateEpochMillis).reversed());
        long latestTs = active.get(0).dateEpochMillis;

        Double latestWeight = findLatestMetric(active, Metric.WEIGHT);
        Double latestWaist = findLatestMetric(active, Metric.WAIST);
        Double latestBodyFat = findLatestMetric(active, Metric.BODY_FAT);

        List<SeriesPoint> allWeights = computeSeries(active, Metric.WEIGHT, TimeRange.ALL, nowEpochMillis, timeZone);
        Double latestMa7 = null;
        Double trend7d = null;
        if (!allWeights.isEmpty()) {
            SeriesPoint last = allWeights.get(allWeights.size() - 1);
            latestMa7 = last.movingAverage7d;
            if (allWeights.size() >= 2 && latestMa7 != null) {
                long targetBaselineTs = last.dateEpochMillis - (7L * DAY_MILLIS);
                SeriesPoint baseline = null;
                for (int i = allWeights.size() - 2; i >= 0; i--) {
                    SeriesPoint candidate = allWeights.get(i);
                    baseline = candidate;
                    if (candidate.dateEpochMillis <= targetBaselineTs) {
                        break;
                    }
                }
                if (baseline != null && baseline.movingAverage7d != null) {
                    trend7d = latestMa7 - baseline.movingAverage7d;
                }
            }
        }

        return new Summary(
                active.size(),
                latestTs,
                latestWeight,
                latestMa7,
                trend7d,
                latestWaist,
                latestBodyFat
        );
    }

    @Nullable
    private static Double findLatestMetric(@NonNull List<BodyMeasurementEntity> descendingRecords,
                                           @NonNull Metric metric) {
        for (BodyMeasurementEntity e : descendingRecords) {
            Double value = metric.extractCanonicalValue(e);
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    @NonNull
    private static List<DailyAggregate> aggregateByCalendarDay(@NonNull List<BodyMeasurementEntity> records,
                                                               @NonNull Metric metric,
                                                               @NonNull TimeZone timeZone) {
        TreeMap<Long, DailyAggregate> byDay = new TreeMap<>();
        Calendar cal = Calendar.getInstance(timeZone);
        for (BodyMeasurementEntity entity : records) {
            if (entity == null || entity.isDeleted) {
                continue;
            }
            Double value = metric.extractCanonicalValue(entity);
            if (value == null) {
                continue;
            }
            long dayNum = calendarDayNumber(cal, entity.dateEpochMillis);
            DailyAggregate agg = byDay.get(dayNum);
            if (agg == null) {
                byDay.put(dayNum, new DailyAggregate(dayNum, entity.dateEpochMillis, value));
            } else {
                agg.add(entity.dateEpochMillis, value);
            }
        }
        List<DailyAggregate> ordered = new ArrayList<>(byDay.size());
        for (Map.Entry<Long, DailyAggregate> entry : byDay.entrySet()) {
            ordered.add(entry.getValue());
        }
        return ordered;
    }

    /**
     * Converts an epoch timestamp to a monotonically increasing local calendar day number
     * independent of DST 23h/25h transitions.
     */
    static long calendarDayNumber(@NonNull Calendar cal, long epochMillis) {
        cal.setTimeInMillis(epochMillis);
        int year = cal.get(Calendar.YEAR);
        int month = cal.get(Calendar.MONTH) + 1;
        int day = cal.get(Calendar.DAY_OF_MONTH);
        // Howard Hinnant civil-to-days algorithm (exact Gregorian day count, zero DST skew)
        long y = year - (month <= 2 ? 1 : 0);
        long era = (y >= 0 ? y : y - 399) / 400;
        long yoe = y - era * 400;
        long doy = (153L * (month + (month > 2 ? -3 : 9)) + 2) / 5 + day - 1;
        long doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
        return era * 146097 + doe - 719468;
    }

    @Nullable
    private static Double validPositive(@Nullable Double value) {
        if (value == null || !Double.isFinite(value) || value <= 0.0) {
            return null;
        }
        return value;
    }

    @Nullable
    private static Double validPercent(@Nullable Double value) {
        if (value == null || !Double.isFinite(value) || value < 1.0 || value > 75.0) {
            return null;
        }
        return value;
    }

    @Nullable
    private static Double averagePairOrFallback(@Nullable Double left,
                                                @Nullable Double right,
                                                @Nullable Double legacyFallback) {
        Double l = validPositive(left);
        Double r = validPositive(right);
        if (l != null && r != null) {
            return (l + r) / 2.0;
        }
        if (l != null) return l;
        if (r != null) return r;
        return validPositive(legacyFallback);
    }

    @NonNull
    public static List<BilateralPoint> computeBilateralSeries(@Nullable List<BodyMeasurementEntity> records,
                                                              @NonNull Metric metric,
                                                              @NonNull TimeRange range,
                                                              long nowEpochMillis) {
        if (records == null || records.isEmpty() || !metric.isBilateral()) {
            return Collections.emptyList();
        }
        long cutoff = range.cutoffEpochMillis(nowEpochMillis);
        List<BodyMeasurementEntity> sorted = new ArrayList<>();
        for (BodyMeasurementEntity e : records) {
            if (e != null && !e.isDeleted && e.dateEpochMillis >= cutoff) {
                if (metric.extractLeftCm(e) != null || metric.extractRightCm(e) != null) {
                    sorted.add(e);
                }
            }
        }
        sorted.sort(Comparator.comparingLong(e -> e.dateEpochMillis));
        List<BilateralPoint> points = new ArrayList<>(sorted.size());
        for (BodyMeasurementEntity e : sorted) {
            points.add(new BilateralPoint(
                    e.dateEpochMillis, metric.extractLeftCm(e), metric.extractRightCm(e)));
        }
        return points;
    }

    @NonNull
    public static List<BodyFatSeriesPoint> computeBodyFatSeries(@Nullable List<BodyMeasurementEntity> records,
                                                                @NonNull TimeRange range,
                                                                long nowEpochMillis) {
        if (records == null || records.isEmpty()) {
            return Collections.emptyList();
        }
        long cutoff = range.cutoffEpochMillis(nowEpochMillis);
        List<BodyMeasurementEntity> sorted = new ArrayList<>();
        for (BodyMeasurementEntity e : records) {
            if (e == null || e.isDeleted || e.dateEpochMillis < cutoff) continue;
            if (validPercent(e.bodyFatPercent) != null
                    || validPercent(e.navyBodyFatPercent) != null
                    || validPercent(e.classicBodyFatPercent) != null) {
                sorted.add(e);
            }
        }
        sorted.sort(Comparator.comparingLong(e -> e.dateEpochMillis));
        List<BodyFatSeriesPoint> out = new ArrayList<>(sorted.size());
        for (BodyMeasurementEntity e : sorted) {
            out.add(new BodyFatSeriesPoint(
                    e.dateEpochMillis,
                    validPercent(e.bodyFatPercent),
                    validPercent(e.navyBodyFatPercent),
                    validPercent(e.classicBodyFatPercent)
            ));
        }
        return out;
    }

    /**
     * Computes bilateral asymmetry delta {@code leftCm - rightCm} when both sides are present
     * and positive; otherwise {@code null}.
     */
    @Nullable
    public static Double computeSymmetryDelta(@Nullable Double leftCm, @Nullable Double rightCm) {
        Double l = validPositive(leftCm);
        Double r = validPositive(rightCm);
        if (l == null || r == null) {
            return null;
        }
        return l - r;
    }
}
