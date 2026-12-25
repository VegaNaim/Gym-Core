package com.gymcore.app.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.gymcore.app.models.MuscleGroup;
import com.gymcore.app.ui.view.BodyMuscleMapView;
import com.gymcore.app.util.AnthropometricProfileStore.Gender;
import com.gymcore.app.util.BodyMapSilhouetteStore.BodySilhouette;

import org.junit.Test;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;

public class BodyMapAndPeriodTest {

    @Test
    public void silhouettePref_defaultsToAnthropometricGenderWhenNotChosenManually() {
        assertEquals(BodySilhouette.MALE, BodyMapSilhouetteStore.resolveInitial(null, Gender.MALE));
        assertEquals(BodySilhouette.FEMALE, BodyMapSilhouetteStore.resolveInitial(null, Gender.FEMALE));
        assertEquals(BodySilhouette.FEMALE, BodyMapSilhouetteStore.resolveInitial("  ", Gender.FEMALE));
        assertEquals(BodySilhouette.MALE, BodyMapSilhouetteStore.resolveInitial(null, null));
    }

    @Test
    public void silhouettePref_manualChoiceOverridesAnthropometricGender() {
        assertEquals(BodySilhouette.FEMALE, BodyMapSilhouetteStore.resolveInitial("FEMALE", Gender.MALE));
        assertEquals(BodySilhouette.MALE, BodyMapSilhouetteStore.resolveInitial("male", Gender.FEMALE));
        assertEquals(BodySilhouette.FEMALE, BodyMapSilhouetteStore.resolveInitial(" female ", Gender.MALE));
    }

    @Test
    public void bodyMuscleMap_supportsAllCanonicalMuscleGroupsForMaleAndFemale() {
        Set<MuscleGroup> allCanonical = EnumSet.allOf(MuscleGroup.class);
        Set<MuscleGroup> maleMapped = BodyMuscleMapView.getSupportedMuscleGroups(BodySilhouette.MALE);
        Set<MuscleGroup> femaleMapped = BodyMuscleMapView.getSupportedMuscleGroups(BodySilhouette.FEMALE);

        assertEquals(allCanonical, maleMapped);
        assertEquals(allCanonical, femaleMapped);
        assertTrue(maleMapped.containsAll(Arrays.asList(
                MuscleGroup.CHEST,
                MuscleGroup.UPPER_BACK_LATS,
                MuscleGroup.LOWER_BACK,
                MuscleGroup.NECK,
                MuscleGroup.FRONT_DELTS,
                MuscleGroup.SIDE_DELTS,
                MuscleGroup.REAR_DELTS,
                MuscleGroup.BICEPS,
                MuscleGroup.TRICEPS,
                MuscleGroup.FOREARMS,
                MuscleGroup.ABS_CORE,
                MuscleGroup.GLUTES,
                MuscleGroup.QUADS,
                MuscleGroup.HAMSTRINGS,
                MuscleGroup.ADDUCTORS,
                MuscleGroup.CALVES
        )));
    }

    @Test
    public void unifiedAnalyticsPeriod_syncsMuscleBodyAndRespectsProGating() {
        assertEquals(AnalyticsPeriodRange.DAYS_7, AnalyticsPeriodRange.fromKey(null));
        assertEquals(AnalyticsPeriodRange.MONTHS_3, AnalyticsPeriodRange.fromKey("MONTHS_3"));
        assertEquals(AnalyticsPeriodRange.YEAR_1, AnalyticsPeriodRange.fromKey("year_1"));
        assertEquals(AnalyticsPeriodRange.ALL, AnalyticsPeriodRange.fromKey("ALL"));

        // Free user: 7D unlocked, longer ranges Pro-gated
        assertTrue(AnalyticsPeriodRange.DAYS_7.isTrainingUnlocked(false));
        assertFalse(AnalyticsPeriodRange.DAYS_30.isTrainingUnlocked(false));
        assertFalse(AnalyticsPeriodRange.MONTHS_3.isTrainingUnlocked(false));
        assertFalse(AnalyticsPeriodRange.YEAR_1.isTrainingUnlocked(false));
        assertFalse(AnalyticsPeriodRange.ALL.isTrainingUnlocked(false));

        // Pro user: all unlocked and synced to matching Muscle + Body ranges
        for (AnalyticsPeriodRange range : AnalyticsPeriodRange.values()) {
            assertTrue(range.isTrainingUnlocked(true));
        }
        assertEquals(MuscleVolumeCalculator.TimeRange.YEAR_1, AnalyticsPeriodRange.YEAR_1.muscleRange);
        assertEquals(BodyMeasurementAnalytics.TimeRange.YEAR_1, AnalyticsPeriodRange.YEAR_1.bodyRange);
        assertEquals(365, MuscleVolumeCalculator.TimeRange.YEAR_1.days);
    }
}
