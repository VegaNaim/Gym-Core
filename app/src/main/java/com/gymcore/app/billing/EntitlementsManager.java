package com.gymcore.app.billing;

public final class EntitlementsManager {
    public enum Feature {
        ROUTINE_CREATION,
        WORKOUT_LOGGING,
        REST_TIMER,
        PLATE_CALCULATOR,
        NUTRITION_LOGGING,
        DAY_ANALYTICS,
        WEEK_ANALYTICS,
        MONTH_ANALYTICS,
        YEAR_ANALYTICS,
        INITIAL_CLOUD_BACKUP,
        CONTINUOUS_CLOUD_SYNC
    }

    private EntitlementsManager() {
    }

    public static boolean hasAccess(Feature feature, boolean isPro,
                                    boolean hasCompletedInitialBackup) {
        switch (feature) {
            case ROUTINE_CREATION:
            case WORKOUT_LOGGING:
            case REST_TIMER:
            case PLATE_CALCULATOR:
            case NUTRITION_LOGGING:
            case DAY_ANALYTICS:
            case WEEK_ANALYTICS:
                return true;
            case MONTH_ANALYTICS:
            case YEAR_ANALYTICS:
            case CONTINUOUS_CLOUD_SYNC:
                return isPro;
            case INITIAL_CLOUD_BACKUP:
                return isPro || !hasCompletedInitialBackup;
            default:
                throw new IllegalArgumentException("Unknown feature: " + feature);
        }
    }
}
