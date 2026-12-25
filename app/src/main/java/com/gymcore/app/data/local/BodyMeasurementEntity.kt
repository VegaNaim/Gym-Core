package com.gymcore.app.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

/**
 * Canonical body measurement record stored always in metric units (kg and cm).
 * Individual measurement fields are nullable so users can log any subset of metrics.
 * Preserves v11 `armCm` / `thighCm` alongside v12 bilateral & neck columns
 * and computed U.S. Navy / Classic (Deurenberg) body fat estimates.
 */
@Entity(
    tableName = "body_measurements",
    indices = [
        Index(name = "index_body_measurements_uuid", value = ["uuid"], unique = true),
        Index(name = "index_body_measurements_date", value = ["dateEpochMillis"])
    ]
)
class BodyMeasurementEntity {
    @PrimaryKey(autoGenerate = true)
    @JvmField
    var id: Long = 0L

    @ColumnInfo(name = "uuid")
    @JvmField
    var uuid: String = UUID.randomUUID().toString()

    @ColumnInfo(name = "dateEpochMillis")
    @JvmField
    var dateEpochMillis: Long = System.currentTimeMillis()

    @ColumnInfo(name = "weightKg")
    @JvmField
    var weightKg: Double? = null

    @ColumnInfo(name = "waistCm")
    @JvmField
    var waistCm: Double? = null

    @ColumnInfo(name = "chestCm")
    @JvmField
    var chestCm: Double? = null

    @ColumnInfo(name = "hipCm")
    @JvmField
    var hipCm: Double? = null

    /** Legacy v11 arm average (kept synced when bilateral arms are recorded). */
    @ColumnInfo(name = "armCm")
    @JvmField
    var armCm: Double? = null

    /** Legacy v11 thigh average (kept synced when bilateral thighs are recorded). */
    @ColumnInfo(name = "thighCm")
    @JvmField
    var thighCm: Double? = null

    /** Optional user-entered manual body fat %. */
    @ColumnInfo(name = "bodyFatPercent")
    @JvmField
    var bodyFatPercent: Double? = null

    // --- Additive v12 bilateral, neck and computed body fat columns ---

    @ColumnInfo(name = "neckCm")
    @JvmField
    var neckCm: Double? = null

    @ColumnInfo(name = "leftArmCm")
    @JvmField
    var leftArmCm: Double? = null

    @ColumnInfo(name = "rightArmCm")
    @JvmField
    var rightArmCm: Double? = null

    @ColumnInfo(name = "leftForearmCm")
    @JvmField
    var leftForearmCm: Double? = null

    @ColumnInfo(name = "rightForearmCm")
    @JvmField
    var rightForearmCm: Double? = null

    @ColumnInfo(name = "leftThighCm")
    @JvmField
    var leftThighCm: Double? = null

    @ColumnInfo(name = "rightThighCm")
    @JvmField
    var rightThighCm: Double? = null

    @ColumnInfo(name = "leftCalfCm")
    @JvmField
    var leftCalfCm: Double? = null

    @ColumnInfo(name = "rightCalfCm")
    @JvmField
    var rightCalfCm: Double? = null

    @ColumnInfo(name = "navyBodyFatPercent")
    @JvmField
    var navyBodyFatPercent: Double? = null

    @ColumnInfo(name = "classicBodyFatPercent")
    @JvmField
    var classicBodyFatPercent: Double? = null

    @ColumnInfo(name = "notes", defaultValue = "''")
    @JvmField
    var notes: String = ""

    @ColumnInfo(name = "updatedAt")
    @JvmField
    var updatedAt: Long = System.currentTimeMillis()

    @ColumnInfo(name = "serverUpdatedAt", defaultValue = "0")
    @JvmField
    var serverUpdatedAt: Long = 0L

    @ColumnInfo(name = "isSynced", defaultValue = "0")
    @JvmField
    var isSynced: Boolean = false

    @ColumnInfo(name = "isDeleted", defaultValue = "0")
    @JvmField
    var isDeleted: Boolean = false

    fun hasAnyMeasurement(): Boolean =
        weightKg != null ||
            waistCm != null ||
            chestCm != null ||
            hipCm != null ||
            armCm != null ||
            thighCm != null ||
            neckCm != null ||
            leftArmCm != null ||
            rightArmCm != null ||
            leftForearmCm != null ||
            rightForearmCm != null ||
            leftThighCm != null ||
            rightThighCm != null ||
            leftCalfCm != null ||
            rightCalfCm != null ||
            bodyFatPercent != null ||
            navyBodyFatPercent != null ||
            classicBodyFatPercent != null

    fun effectiveBodyFatPercent(): Double? =
        bodyFatPercent ?: navyBodyFatPercent ?: classicBodyFatPercent
}
