package com.gymcore.app.data.repository;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.gymcore.app.data.local.BodyMeasurementEntity;

import java.util.HashMap;
import java.util.Map;

/**
 * Pure (Android/Firebase-free) mapper between {@link BodyMeasurementEntity} and the
 * Firestore document stored at users/{userId}/body_measurements/{uuid}.
 * The server timestamp field ("serverUpdatedAt") is added by FirebaseSyncManager on upload.
 */
public final class BodyMeasurementFirestoreMapper {
    public static final String FIELD_UUID = "uuid";
    public static final String FIELD_DATE_EPOCH = "dateEpochMillis";
    public static final String FIELD_WEIGHT_KG = "weightKg";
    public static final String FIELD_NECK_CM = "neckCm";
    public static final String FIELD_WAIST_CM = "waistCm";
    public static final String FIELD_CHEST_CM = "chestCm";
    public static final String FIELD_HIP_CM = "hipCm";
    public static final String FIELD_ARM_CM = "armCm";
    public static final String FIELD_LEFT_ARM_CM = "leftArmCm";
    public static final String FIELD_RIGHT_ARM_CM = "rightArmCm";
    public static final String FIELD_LEFT_FOREARM_CM = "leftForearmCm";
    public static final String FIELD_RIGHT_FOREARM_CM = "rightForearmCm";
    public static final String FIELD_THIGH_CM = "thighCm";
    public static final String FIELD_LEFT_THIGH_CM = "leftThighCm";
    public static final String FIELD_RIGHT_THIGH_CM = "rightThighCm";
    public static final String FIELD_LEFT_CALF_CM = "leftCalfCm";
    public static final String FIELD_RIGHT_CALF_CM = "rightCalfCm";
    public static final String FIELD_BODY_FAT_PCT = "bodyFatPercent";
    public static final String FIELD_NAVY_BODY_FAT_PCT = "navyBodyFatPercent";
    public static final String FIELD_CLASSIC_BODY_FAT_PCT = "classicBodyFatPercent";
    public static final String FIELD_NOTES = "notes";
    public static final String FIELD_UPDATED_AT = "updatedAt";
    public static final String FIELD_IS_DELETED = "isDeleted";

    private BodyMeasurementFirestoreMapper() {
    }

    @NonNull
    public static Map<String, Object> toMap(@NonNull BodyMeasurementEntity entity) {
        Map<String, Object> values = new HashMap<>();
        values.put(FIELD_UUID, entity.uuid);
        values.put(FIELD_DATE_EPOCH, entity.dateEpochMillis);
        values.put(FIELD_WEIGHT_KG, entity.weightKg);
        values.put(FIELD_NECK_CM, entity.neckCm);
        values.put(FIELD_WAIST_CM, entity.waistCm);
        values.put(FIELD_CHEST_CM, entity.chestCm);
        values.put(FIELD_HIP_CM, entity.hipCm);
        values.put(FIELD_ARM_CM, entity.armCm);
        values.put(FIELD_LEFT_ARM_CM, entity.leftArmCm);
        values.put(FIELD_RIGHT_ARM_CM, entity.rightArmCm);
        values.put(FIELD_LEFT_FOREARM_CM, entity.leftForearmCm);
        values.put(FIELD_RIGHT_FOREARM_CM, entity.rightForearmCm);
        values.put(FIELD_THIGH_CM, entity.thighCm);
        values.put(FIELD_LEFT_THIGH_CM, entity.leftThighCm);
        values.put(FIELD_RIGHT_THIGH_CM, entity.rightThighCm);
        values.put(FIELD_LEFT_CALF_CM, entity.leftCalfCm);
        values.put(FIELD_RIGHT_CALF_CM, entity.rightCalfCm);
        values.put(FIELD_BODY_FAT_PCT, entity.bodyFatPercent);
        values.put(FIELD_NAVY_BODY_FAT_PCT, entity.navyBodyFatPercent);
        values.put(FIELD_CLASSIC_BODY_FAT_PCT, entity.classicBodyFatPercent);
        values.put(FIELD_NOTES, entity.notes == null ? "" : entity.notes);
        values.put(FIELD_UPDATED_AT, entity.updatedAt);
        values.put(FIELD_IS_DELETED, entity.isDeleted);
        return values;
    }

    /** Returns null when the document is structurally invalid (missing id or date). */
    @Nullable
    public static BodyMeasurementEntity fromMap(@Nullable String documentId,
                                                @Nullable Map<String, Object> data,
                                                long serverUpdatedAtMillis) {
        if (documentId == null || documentId.trim().isEmpty() || data == null) {
            return null;
        }
        long dateEpoch = asLong(data.get(FIELD_DATE_EPOCH), 0L);
        if (dateEpoch <= 0L) {
            return null;
        }

        BodyMeasurementEntity entity = new BodyMeasurementEntity();
        entity.id = 0L;
        entity.uuid = documentId.trim();
        entity.dateEpochMillis = dateEpoch;
        entity.weightKg = asNullablePositiveDouble(data.get(FIELD_WEIGHT_KG));
        entity.neckCm = asNullablePositiveDouble(data.get(FIELD_NECK_CM));
        entity.waistCm = asNullablePositiveDouble(data.get(FIELD_WAIST_CM));
        entity.chestCm = asNullablePositiveDouble(data.get(FIELD_CHEST_CM));
        entity.hipCm = asNullablePositiveDouble(data.get(FIELD_HIP_CM));
        entity.armCm = asNullablePositiveDouble(data.get(FIELD_ARM_CM));
        entity.leftArmCm = asNullablePositiveDouble(data.get(FIELD_LEFT_ARM_CM));
        entity.rightArmCm = asNullablePositiveDouble(data.get(FIELD_RIGHT_ARM_CM));
        entity.leftForearmCm = asNullablePositiveDouble(data.get(FIELD_LEFT_FOREARM_CM));
        entity.rightForearmCm = asNullablePositiveDouble(data.get(FIELD_RIGHT_FOREARM_CM));
        entity.thighCm = asNullablePositiveDouble(data.get(FIELD_THIGH_CM));
        entity.leftThighCm = asNullablePositiveDouble(data.get(FIELD_LEFT_THIGH_CM));
        entity.rightThighCm = asNullablePositiveDouble(data.get(FIELD_RIGHT_THIGH_CM));
        entity.leftCalfCm = asNullablePositiveDouble(data.get(FIELD_LEFT_CALF_CM));
        entity.rightCalfCm = asNullablePositiveDouble(data.get(FIELD_RIGHT_CALF_CM));
        entity.bodyFatPercent = asNullablePercent(data.get(FIELD_BODY_FAT_PCT));
        entity.navyBodyFatPercent = asNullablePercent(data.get(FIELD_NAVY_BODY_FAT_PCT));
        entity.classicBodyFatPercent = asNullablePercent(data.get(FIELD_CLASSIC_BODY_FAT_PCT));

        Object rawNotes = data.get(FIELD_NOTES);
        entity.notes = rawNotes == null ? "" : String.valueOf(rawNotes).trim();
        entity.updatedAt = asLong(data.get(FIELD_UPDATED_AT), dateEpoch);
        entity.serverUpdatedAt = Math.max(0L, serverUpdatedAtMillis);
        entity.isDeleted = Boolean.TRUE.equals(data.get(FIELD_IS_DELETED));
        entity.isSynced = true;

        if (!entity.isDeleted && !entity.hasAnyMeasurement()) {
            return null;
        }
        return entity;
    }

    private static long asLong(@Nullable Object value, long fallback) {
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        if (value instanceof String) {
            try {
                return Long.parseLong(((String) value).trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    @Nullable
    private static Double asNullablePositiveDouble(@Nullable Object value) {
        Double parsed = asNullableDouble(value);
        if (parsed == null || !Double.isFinite(parsed) || parsed <= 0.0 || parsed >= 1000.0) {
            return null;
        }
        return parsed;
    }

    @Nullable
    private static Double asNullablePercent(@Nullable Object value) {
        Double parsed = asNullableDouble(value);
        if (parsed == null || !Double.isFinite(parsed) || parsed < 1.0 || parsed > 75.0) {
            return null;
        }
        return parsed;
    }

    @Nullable
    private static Double asNullableDouble(@Nullable Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return ((Number) value).doubleValue();
        }
        if (value instanceof String) {
            String trimmed = ((String) value).trim();
            if (trimmed.isEmpty()) {
                return null;
            }
            try {
                return Double.parseDouble(trimmed);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }
}
