package com.gymcore.app.util

import com.gymcore.app.models.MuscleGroup
import com.gymcore.app.ui.view.BodyMuscleMapView
import com.gymcore.app.util.AnthropometricProfileStore.Gender
import com.gymcore.app.util.BodyMapSilhouetteStore.BodySilhouette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.EnumSet

class BodyMapAndPeriodTest {

    @Test
    fun silhouettePref_defaultsToAnthropometricGenderWhenNotChosenManually() {
        assertEquals(BodySilhouette.MALE, BodyMapSilhouetteStore.resolveInitial(null, Gender.MALE))
        assertEquals(BodySilhouette.FEMALE, BodyMapSilhouetteStore.resolveInitial(null, Gender.FEMALE))
        assertEquals(BodySilhouette.FEMALE, BodyMapSilhouetteStore.resolveInitial("  ", Gender.FEMALE))
        assertEquals(BodySilhouette.MALE, BodyMapSilhouetteStore.resolveInitial(null, null))
    }

    @Test
    fun silhouettePref_manualChoiceOverridesAnthropometricGender() {
        assertEquals(BodySilhouette.FEMALE, BodyMapSilhouetteStore.resolveInitial("FEMALE", Gender.MALE))
        assertEquals(BodySilhouette.MALE, BodyMapSilhouetteStore.resolveInitial("male", Gender.FEMALE))
        assertEquals(BodySilhouette.FEMALE, BodyMapSilhouetteStore.resolveInitial(" female ", Gender.MALE))
    }

    @Test
    fun bodyMuscleMap_supportsAllCanonicalMuscleGroupsForMaleAndFemale() {
        val allCanonical = EnumSet.allOf(MuscleGroup::class.java)
        val maleMapped = BodyMuscleMapView.getSupportedMuscleGroups(BodySilhouette.MALE)
        val femaleMapped = BodyMuscleMapView.getSupportedMuscleGroups(BodySilhouette.FEMALE)

        assertEquals(allCanonical, maleMapped)
        assertEquals(allCanonical, femaleMapped)
        assertTrue(
            maleMapped.containsAll(
                listOf(
                    MuscleGroup.CHEST, MuscleGroup.LATS, MuscleGroup.UPPER_BACK, MuscleGroup.TRAPS,
                    MuscleGroup.LOWER_BACK, MuscleGroup.NECK, MuscleGroup.FRONT_DELTS,
                    MuscleGroup.SIDE_DELTS, MuscleGroup.REAR_DELTS, MuscleGroup.BICEPS,
                    MuscleGroup.TRICEPS, MuscleGroup.FOREARMS, MuscleGroup.ABS_CORE,
                    MuscleGroup.OBLIQUES, MuscleGroup.GLUTES, MuscleGroup.QUADS,
                    MuscleGroup.HAMSTRINGS, MuscleGroup.ADDUCTORS, MuscleGroup.ABDUCTORS,
                    MuscleGroup.CALVES
                )
            )
        )
        assertEquals(20, allCanonical.size)
    }

    @Test
    fun unifiedAnalyticsPeriod_syncsMuscleBodyAndRespectsProGating() {
        assertEquals(AnalyticsPeriodRange.DAYS_7, AnalyticsPeriodRange.fromKey(null))
        assertEquals(AnalyticsPeriodRange.MONTHS_3, AnalyticsPeriodRange.fromKey("MONTHS_3"))
        assertEquals(AnalyticsPeriodRange.YEAR_1, AnalyticsPeriodRange.fromKey("year_1"))
        assertEquals(AnalyticsPeriodRange.ALL, AnalyticsPeriodRange.fromKey("ALL"))

        assertTrue(AnalyticsPeriodRange.DAYS_7.isTrainingUnlocked(false))
        assertFalse(AnalyticsPeriodRange.DAYS_30.isTrainingUnlocked(false))
        assertFalse(AnalyticsPeriodRange.MONTHS_3.isTrainingUnlocked(false))
        assertFalse(AnalyticsPeriodRange.YEAR_1.isTrainingUnlocked(false))
        assertFalse(AnalyticsPeriodRange.ALL.isTrainingUnlocked(false))

        for (range in AnalyticsPeriodRange.values()) {
            assertTrue(range.isTrainingUnlocked(true))
        }
        assertEquals(MuscleVolumeCalculator.TimeRange.YEAR_1, AnalyticsPeriodRange.YEAR_1.muscleRange)
        assertEquals(BodyMeasurementAnalytics.TimeRange.YEAR_1, AnalyticsPeriodRange.YEAR_1.bodyRange)
        assertEquals(365, MuscleVolumeCalculator.TimeRange.YEAR_1.days)
    }
}
