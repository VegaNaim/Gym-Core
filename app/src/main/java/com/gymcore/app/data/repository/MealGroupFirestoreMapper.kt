package com.gymcore.app.data.repository

import com.gymcore.app.data.local.MealGroupEntity

/**
 * Pure (Android/Firebase-free) mapper between [MealGroupEntity] and the
 * Firestore document stored at `users/{userId}/meal_groups/{uuid}`.
 * The server timestamp field ("serverUpdatedAt") is added by FirebaseSyncManager.
 */
object MealGroupFirestoreMapper {
    const val FIELD_UUID = "uuid"
    const val FIELD_NAME = "name"
    const val FIELD_SORT_ORDER = "sortOrder"
    const val FIELD_UPDATED_AT = "updatedAt"
    const val FIELD_IS_DELETED = "isDeleted"

    @JvmStatic
    fun toMap(entity: MealGroupEntity): MutableMap<String, Any?> = hashMapOf(
        FIELD_UUID to entity.uuid,
        FIELD_NAME to entity.name,
        FIELD_SORT_ORDER to entity.sortOrder,
        FIELD_UPDATED_AT to entity.updatedAt,
        FIELD_IS_DELETED to entity.isDeleted
    )

    /** Returns null when the document is invalid (missing id or name). */
    @JvmStatic
    fun fromMap(documentId: String?, data: Map<String, Any?>?): MealGroupEntity? {
        if (documentId.isNullOrBlank() || data == null) return null
        val name = data[FIELD_NAME]?.toString()?.trim() ?: ""
        if (name.isEmpty()) return null
        return MealGroupEntity().apply {
            id = 0
            uuid = documentId
            this.name = name
            sortOrder = asLong(data[FIELD_SORT_ORDER], 0L).toInt()
            updatedAt = asLong(data[FIELD_UPDATED_AT], 0L)
            isDeleted = data[FIELD_IS_DELETED] == true
            isSynced = true
        }
    }

    private fun asLong(value: Any?, fallback: Long): Long = when (value) {
        is Number -> value.toLong()
        is String -> value.trim().toLongOrNull() ?: fallback
        else -> fallback
    }
}
