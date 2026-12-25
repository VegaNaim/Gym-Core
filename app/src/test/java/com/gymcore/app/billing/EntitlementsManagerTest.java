package com.gymcore.app.billing;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class EntitlementsManagerTest {
    @Test
    public void freePlanKeepsDailyFeaturesAndShortTermAnalyticsUnlimited() {
        assertTrue(hasAccess(EntitlementsManager.Feature.ROUTINE_CREATION));
        assertTrue(hasAccess(EntitlementsManager.Feature.WORKOUT_LOGGING));
        assertTrue(hasAccess(EntitlementsManager.Feature.REST_TIMER));
        assertTrue(hasAccess(EntitlementsManager.Feature.PLATE_CALCULATOR));
        assertTrue(hasAccess(EntitlementsManager.Feature.NUTRITION_LOGGING));
        assertTrue(hasAccess(EntitlementsManager.Feature.DAY_ANALYTICS));
        assertTrue(hasAccess(EntitlementsManager.Feature.WEEK_ANALYTICS));
    }

    @Test
    public void onlyProUnlocksLongTermAnalyticsAndContinuousCloudSync() {
        assertFalse(hasAccess(EntitlementsManager.Feature.MONTH_ANALYTICS));
        assertFalse(hasAccess(EntitlementsManager.Feature.YEAR_ANALYTICS));
        assertFalse(hasAccess(EntitlementsManager.Feature.CONTINUOUS_CLOUD_SYNC));
        assertTrue(EntitlementsManager.hasAccess(
                EntitlementsManager.Feature.MONTH_ANALYTICS, true, true));
        assertTrue(EntitlementsManager.hasAccess(
                EntitlementsManager.Feature.YEAR_ANALYTICS, true, true));
        assertTrue(EntitlementsManager.hasAccess(
                EntitlementsManager.Feature.CONTINUOUS_CLOUD_SYNC, true, true));
    }

    @Test
    public void freePlanCanBackUpOnceButNotContinueSyncingAfterward() {
        assertTrue(EntitlementsManager.hasAccess(
                EntitlementsManager.Feature.INITIAL_CLOUD_BACKUP, false, false));
        assertFalse(EntitlementsManager.hasAccess(
                EntitlementsManager.Feature.INITIAL_CLOUD_BACKUP, false, true));
        assertTrue(EntitlementsManager.hasAccess(
                EntitlementsManager.Feature.INITIAL_CLOUD_BACKUP, true, true));
    }

    private static boolean hasAccess(EntitlementsManager.Feature feature) {
        return EntitlementsManager.hasAccess(feature, false, false);
    }
}
