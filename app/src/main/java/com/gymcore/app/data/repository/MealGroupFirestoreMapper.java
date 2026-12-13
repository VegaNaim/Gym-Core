package com.gymcore.app.data.repository;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.gymcore.app.data.local.MealGroupEntity;

import java.util.HashMap;
import java.util.Map;

/**
 * Pure (Android/Firebase-free) mapper between {@link MealGroupEntity} and the
 * Firestore document stored at users/{userId}/meal_groups/{uuid}.
 * The server timestamp field ("serverUpdatedAt") is added by FirebaseSyncManager.
 */
public final class MealGroupFirestoreMapper {
    public static final String FIELD_UUID = "uuid";
    public static final String FIELD_NAME = "name";
    public static final String FIELD_SORT_ORDER = "sortOrder";
    public static final String FIELD_UPDATED_AT = "updatedAt";
    public static final String FIELD_IS_DELETED = "isDeleted";

    private MealGroupFirestoreMapper() {
    }

    @NonNull
    public static Map<String, Object> toMap(@NonNull MealGroupEntity entity) {
        Map<String, Object> values = new HashMap<>();
        values.put(FIELD_UUID, entity.uuid);
        values.put(FIELD_NAME, entity.name);
        values.put(FIELD_SORT_ORDER, entity.sortOrder);
        values.put(FIELD_UPDATED_AT, entity.updatedAt);
        values.put(FIELD_IS_DELETED, entity.isDeleted);
        return values;
    }

    /** Returns null when the document is invalid (missing id or name). */
    @Nullable
    public static MealGroupEntity fromMap(@Nullable String documentId, @Nullable Map<String, Object> data) {
        if (documentId == null || documentId.trim().isEmpty() || data == null) {
            return null;
        }
        Object rawName = data.get(FIELD_NAME);
        String name = rawName == null ? "" : String.valueOf(rawName).trim();
        if (name.isEmpty()) {
            return null;
        }
        MealGroupEntity entity = new MealGroupEntity();
        entity.id = 0;
        entity.uuid = documentId;
        entity.name = name;
        entity.sortOrder = (int) asLong(data.get(FIELD_SORT_ORDER), 0L);
        entity.updatedAt = asLong(data.get(FIELD_UPDATED_AT), 0L);
        entity.isDeleted = Boolean.TRUE.equals(data.get(FIELD_IS_DELETED));
        entity.isSynced = true;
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
}
