package com.gymcore.app.data.repository

import com.gymcore.app.data.local.BodyMeasurementEntity
import kotlin.math.max

/**
 * Pure (Android/Firebase-free) mapper between [BodyMeasurementEntity] and the
 * Firestore document stored at `users/{userId}/body_measurements/{uuid}`.
 * The server timestamp field ("serverUpdatedAt") is added by FirebaseSyncManager on upload.
 */
object BodyMeasurementFirestoreMapper {
    const val FIELD_UUID = "uuid"
    const val FIELD_DATE_EPOCH = "dateEpochMillis"
    const val FIELD_WEIGHT_KG = "weightKg"
    const val FIELD_NECK_CM = "neckCm"
    const val FIELD_WAIST_CM = "waistCm"
    const val FIELD_CHEST_CM = "chestCm"
    const val FIELD_HIP_CM = "hipCm"
    const val FIELD_ARM_CM = "armCm"
    const val FIELD_LEFT_ARM_CM = "leftArmCm"
    const val FIELD_RIGHT_ARM_CM = "rightArmCm"
    const val FIELD_LEFT_FOREARM_CM = "leftForearmCm"
    const val FIELD_RIGHT_FOREARM_CM = "rightForearmCm"
    const val FIELD_THIGH_CM = "thighCm"
    const val FIELD_LEFT_THIGH_CM = "leftThighCm"
    const val FIELD_RIGHT_THIGH_CM = "rightThighCm"
    const val FIELD_LEFT_CALF_CM = "leftCalfCm"
    const val FIELD_RIGHT_CALF_CM = "rightCalfCm"
    const val FIELD_BODY_FAT_PCT = "bodyFatPercent"
    const val FIELD_NAVY_BODY_FAT_PCT = "navyBodyFatPercent"
    const val FIELD_CLASSIC_BODY_FAT_PCT = "classicBodyFatPercent"
    const val FIELD_NOTES = "notes"
    const val FIELD_UPDATED_AT = "updatedAt"
    const val FIELD_IS_DELETED = "isDeleted"

    @JvmStatic
    fun toMap(entity: BodyMeasurementEntity): MutableMap<String, Any?> = hashMapOf(
        FIELD_UUID to entity.uuid,
        FIELD_DATE_EPOCH to entity.dateEpochMillis,
        FIELD_WEIGHT_KG to entity.weightKg,
        FIELD_NECK_CM to entity.neckCm,
        FIELD_WAIST_CM to entity.waistCm,
        FIELD_CHEST_CM to entity.chestCm,
        FIELD_HIP_CM to entity.hipCm,
        FIELD_ARM_CM to entity.armCm,
        FIELD_LEFT_ARM_CM to entity.leftArmCm,
        FIELD_RIGHT_ARM_CM to entity.rightArmCm,
        FIELD_LEFT_FOREARM_CM to entity.leftForearmCm,
        FIELD_RIGHT_FOREARM_CM to entity.rightForearmCm,
        FIELD_THIGH_CM to entity.thighCm,
        FIELD_LEFT_THIGH_CM to entity.leftThighCm,
        FIELD_RIGHT_THIGH_CM to entity.rightThighCm,
        FIELD_LEFT_CALF_CM to entity.leftCalfCm,
        FIELD_RIGHT_CALF_CM to entity.rightCalfCm,
        FIELD_BODY_FAT_PCT to entity.bodyFatPercent,
        FIELD_NAVY_BODY_FAT_PCT to entity.navyBodyFatPercent,
        FIELD_CLASSIC_BODY_FAT_PCT to entity.classicBodyFatPercent,
        FIELD_NOTES to (entity.notes ?: ""),
        FIELD_UPDATED_AT to entity.updatedAt,
        FIELD_IS_DELETED to entity.isDeleted
    )

    /** Returns null when the document is structurally invalid (missing id or date). */
    @JvmStatic
    fun fromMap(
        documentId: String?,
        data: Map<String, Any?>?,
        serverUpdatedAtMillis: Long
    ): BodyMeasurementEntity? {
        if (documentId.isNullOrBlank() || data == null) return null
        val dateEpoch = asLong(data[FIELD_DATE_EPOCH], 0L)
        if (dateEpoch <= 0L) return null

        val entity = BodyMeasurementEntity().apply {
            id = 0L
            uuid = documentId.trim()
            dateEpochMillis = dateEpoch
            weightKg = asNullablePositiveDouble(data[FIELD_WEIGHT_KG])
            neckCm = asNullablePositiveDouble(data[FIELD_NECK_CM])
            waistCm = asNullablePositiveDouble(data[FIELD_WAIST_CM])
            chestCm = asNullablePositiveDouble(data[FIELD_CHEST_CM])
            hipCm = asNullablePositiveDouble(data[FIELD_HIP_CM])
            armCm = asNullablePositiveDouble(data[FIELD_ARM_CM])
            leftArmCm = asNullablePositiveDouble(data[FIELD_LEFT_ARM_CM])
            rightArmCm = asNullablePositiveDouble(data[FIELD_RIGHT_ARM_CM])
            leftForearmCm = asNullablePositiveDouble(data[FIELD_LEFT_FOREARM_CM])
            rightForearmCm = asNullablePositiveDouble(data[FIELD_RIGHT_FOREARM_CM])
            thighCm = asNullablePositiveDouble(data[FIELD_THIGH_CM])
            leftThighCm = asNullablePositiveDouble(data[FIELD_LEFT_THIGH_CM])
            rightThighCm = asNullablePositiveDouble(data[FIELD_RIGHT_THIGH_CM])
            leftCalfCm = asNullablePositiveDouble(data[FIELD_LEFT_CALF_CM])
            rightCalfCm = asNullablePositiveDouble(data[FIELD_RIGHT_CALF_CM])
            bodyFatPercent = asNullablePercent(data[FIELD_BODY_FAT_PCT])
            navyBodyFatPercent = asNullablePercent(data[FIELD_NAVY_BODY_FAT_PCT])
            classicBodyFatPercent = asNullablePercent(data[FIELD_CLASSIC_BODY_FAT_PCT])

            val rawNotes = data[FIELD_NOTES]
            notes = rawNotes?.toString()?.trim() ?: ""
            updatedAt = asLong(data[FIELD_UPDATED_AT], dateEpoch)
            serverUpdatedAt = max(0L, serverUpdatedAtMillis)
            isDeleted = data[FIELD_IS_DELETED] == true
            isSynced = true
        }

        if (!entity.isDeleted && !entity.hasAnyMeasurement()) return null
        return entity
    }

    private fun asLong(value: Any?, fallback: Long): Long = when (value) {
        is Number -> value.toLong()
        is String -> value.trim().toLongOrNull() ?: fallback
        else -> fallback
    }

    private fun asNullablePositiveDouble(value: Any?): Double? {
        val parsed = asNullableDouble(value) ?: return null
        return if (!parsed.isFinite() || parsed <= 0.0 || parsed >= 1000.0) null else parsed
    }

    private fun asNullablePercent(value: Any?): Double? {
        val parsed = asNullableDouble(value) ?: return null
        return if (!parsed.isFinite() || parsed < 1.0 || parsed > 75.0) null else parsed
    }

    private fun asNullableDouble(value: Any?): Double? = when (value) {
        null -> null
        is Number -> value.toDouble()
        is String -> value.trim().takeIf { it.isNotEmpty() }?.toDoubleOrNull()
        else -> null
    }
}
