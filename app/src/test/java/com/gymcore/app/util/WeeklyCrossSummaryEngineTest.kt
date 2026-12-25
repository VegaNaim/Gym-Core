package com.gymcore.app.util

import com.gymcore.app.data.local.BodyMeasurementEntity
import com.gymcore.app.data.local.MealLogEntity
import com.gymcore.app.data.local.SetLogEntity
import com.gymcore.app.data.local.SetType
import com.gymcore.app.data.local.WorkoutSessionEntity
import com.gymcore.app.util.WeeklyCrossSummaryEngine.InsightKind
import com.gymcore.app.util.WeeklyCrossSummaryEngine.MissingDomain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class WeeklyCrossSummaryEngineTest {

    companion object {
        private const val DAY = WeeklyCrossSummaryEngine.DAY_MILLIS
        private const val NOW = 1_760_000_000_000L
        private val UTC = TimeZone.getTimeZone("UTC")
    }

    @Test
    fun emitsRecompCrossInsightWhenWaistDropsAndEstimated1RmRises() {
        val prevSession = makeSession(1L, NOW - 10L * DAY)
        val currSession = makeSession(2L, NOW - 2L * DAY)

        val prevSet = makeSet(1L, "Press de banca plano", SetType.NORMAL, 80.0, 5)
        val currSet = makeSet(2L, "Press de banca plano", SetType.NORMAL, 85.0, 5)
        val warmupOutlier = makeSet(2L, "Press de banca plano", SetType.WARMUP, 200.0, 10)

        val prevBm = makeBm(NOW - 10L * DAY, 80.0, 86.0)
        val currBm = makeBm(NOW - 2L * DAY, 79.4, 84.5)

        val meal1 = makeMeal(NOW - 2L * DAY, 1200.0, 95.0)
        val meal2 = makeMeal(NOW - 2L * DAY + 3_600_000L, 1100.0, 85.0)

        val report = WeeklyCrossSummaryEngine.evaluate(
            listOf(prevSession, currSession),
            listOf(prevSet, currSet, warmupOutlier),
            listOf(prevBm, currBm),
            listOf(meal1, meal2),
            NOW, UTC
        )

        assertTrue("Expected zero missing domains when all signals are present", report.missingDomains.isEmpty())
        assertNotNull(report.topStrengthGain)
        assertEquals("Press de banca plano", report.topStrengthGain!!.exerciseName)
        assertTrue(report.topStrengthGain.deltaKg > 5.0)
        assertEquals(-1.5, report.waistDeltaCm!!, 0.001)
        assertEquals(2300.0, report.currentAvgDailyCalories!!, 0.01)
        assertEquals(180.0, report.currentAvgDailyProteinG!!, 0.01)

        assertTrue(
            "Expected RECOMP_WAIST_DOWN_STRENGTH_UP insight",
            report.insights.any { it.kind == InsightKind.RECOMP_WAIST_DOWN_STRENGTH_UP }
        )
        assertTrue(
            "Expected NUTRITION_SUMMARY insight",
            report.insights.any { it.kind == InsightKind.NUTRITION_SUMMARY }
        )
    }

    @Test
    fun reportsAllMissingDomainsHonestlyAndNeverInventsTrendsWhenEmpty() {
        val empty = WeeklyCrossSummaryEngine.evaluate(
            emptyList(), emptyList(), emptyList(), emptyList(), NOW, UTC
        )

        assertTrue("Must never invent insights with empty data", empty.insights.isEmpty())
        assertTrue(empty.missingDomains.contains(MissingDomain.TRAINING_CURRENT_WEEK))
        assertTrue(empty.missingDomains.contains(MissingDomain.BODY_WEIGHT))
        assertTrue(empty.missingDomains.contains(MissingDomain.WAIST))
        assertTrue(empty.missingDomains.contains(MissingDomain.NUTRITION))
    }

    @Test
    fun flagsMissingWaistAndNutritionExplicitlyWhenOnlyTrainingExists() {
        val prevSession = makeSession(1L, NOW - 11L * DAY)
        val currSession = makeSession(2L, NOW - 1L * DAY)
        val prevSet = makeSet(1L, "Sentadilla", SetType.NORMAL, 100.0, 5)
        val currSet = makeSet(2L, "Sentadilla", SetType.NORMAL, 105.0, 5)

        val report = WeeklyCrossSummaryEngine.evaluate(
            listOf(prevSession, currSession),
            listOf(prevSet, currSet),
            emptyList(), emptyList(), NOW, UTC
        )

        assertFalse(report.insights.isEmpty())
        assertEquals(InsightKind.STRENGTH_PROGRESSION, report.insights[0].kind)
        assertTrue(report.missingDomains.contains(MissingDomain.BODY_WEIGHT))
        assertTrue(report.missingDomains.contains(MissingDomain.WAIST))
        assertTrue(report.missingDomains.contains(MissingDomain.NUTRITION))
        assertFalse(report.missingDomains.contains(MissingDomain.TRAINING_CURRENT_WEEK))
    }

    private fun makeSession(id: Long, ts: Long): WorkoutSessionEntity =
        WorkoutSessionEntity().apply {
            this.id = id
            this.startTimestamp = ts
            this.updatedAt = ts
            this.isFinished = true
            this.isDeleted = false
        }

    private fun makeSet(
        sessionId: Long, name: String, type: SetType, weightKg: Double, reps: Int
    ): SetLogEntity = SetLogEntity().apply {
        this.sessionId = sessionId
        this.exerciseName = name
        this.setType = type.name
        this.weightKg = weightKg
        this.reps = reps
        this.isCompleted = true
        this.isDeleted = false
    }

    private fun makeBm(ts: Long, weightKg: Double?, waistCm: Double?): BodyMeasurementEntity =
        BodyMeasurementEntity().apply {
            this.dateEpochMillis = ts
            this.weightKg = weightKg
            this.waistCm = waistCm
            this.isDeleted = false
        }

    private fun makeMeal(ts: Long, cals: Double, protein: Double): MealLogEntity =
        MealLogEntity().apply {
            this.dateEpochMillis = ts
            this.calories = cals
            this.proteinGrams = protein
            this.isDeleted = false
        }
}
