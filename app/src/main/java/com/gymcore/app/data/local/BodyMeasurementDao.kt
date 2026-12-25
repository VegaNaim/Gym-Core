package com.gymcore.app.data.local

import androidx.lifecycle.LiveData
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update

@Dao
interface BodyMeasurementDao {
    @Query("SELECT * FROM body_measurements WHERE isDeleted = 0 ORDER BY dateEpochMillis DESC, id DESC")
    fun observeActiveAll(): LiveData<List<BodyMeasurementEntity>>

    @Query("SELECT * FROM body_measurements WHERE isDeleted = 0 AND dateEpochMillis >= :sinceEpochMillis ORDER BY dateEpochMillis ASC, id ASC")
    fun observeActiveSince(sinceEpochMillis: Long): LiveData<List<BodyMeasurementEntity>>

    @Query("SELECT * FROM body_measurements ORDER BY dateEpochMillis DESC, id DESC")
    fun getAllForSync(): List<BodyMeasurementEntity>

    @Query("SELECT * FROM body_measurements WHERE uuid = :uuid LIMIT 1")
    fun getByUuid(uuid: String): BodyMeasurementEntity?

    @Query("SELECT * FROM body_measurements WHERE id = :id LIMIT 1")
    fun getById(id: Long): BodyMeasurementEntity?

    @Query("SELECT * FROM body_measurements WHERE id = :id AND isDeleted = 0 LIMIT 1")
    fun observeById(id: Long): LiveData<BodyMeasurementEntity?>

    @Insert
    fun insert(entity: BodyMeasurementEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertIgnore(entity: BodyMeasurementEntity): Long

    @Query(
        "UPDATE body_measurements SET " +
            "dateEpochMillis = :dateEpochMillis, " +
            "weightKg = :weightKg, " +
            "neckCm = :neckCm, " +
            "waistCm = :waistCm, " +
            "chestCm = :chestCm, " +
            "hipCm = :hipCm, " +
            "armCm = :armCm, " +
            "leftArmCm = :leftArmCm, " +
            "rightArmCm = :rightArmCm, " +
            "leftForearmCm = :leftForearmCm, " +
            "rightForearmCm = :rightForearmCm, " +
            "thighCm = :thighCm, " +
            "leftThighCm = :leftThighCm, " +
            "rightThighCm = :rightThighCm, " +
            "leftCalfCm = :leftCalfCm, " +
            "rightCalfCm = :rightCalfCm, " +
            "bodyFatPercent = :bodyFatPercent, " +
            "navyBodyFatPercent = :navyBodyFatPercent, " +
            "classicBodyFatPercent = :classicBodyFatPercent, " +
            "notes = :notes, " +
            "updatedAt = :updatedAt, " +
            "isSynced = 0 " +
            "WHERE id = :id"
    )
    fun updateFields(
        id: Long,
        dateEpochMillis: Long,
        weightKg: Double?,
        neckCm: Double?,
        waistCm: Double?,
        chestCm: Double?,
        hipCm: Double?,
        armCm: Double?,
        leftArmCm: Double?,
        rightArmCm: Double?,
        leftForearmCm: Double?,
        rightForearmCm: Double?,
        thighCm: Double?,
        leftThighCm: Double?,
        rightThighCm: Double?,
        leftCalfCm: Double?,
        rightCalfCm: Double?,
        bodyFatPercent: Double?,
        navyBodyFatPercent: Double?,
        classicBodyFatPercent: Double?,
        notes: String,
        updatedAt: Long
    )

    @Query("UPDATE body_measurements SET isDeleted = 1, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    fun markDeleted(id: Long, updatedAt: Long)

    @Query("UPDATE body_measurements SET isSynced = 1 WHERE uuid = :uuid AND updatedAt = :updatedAt")
    fun markSynced(uuid: String, updatedAt: Long)

    @Update
    fun updateFromSync(entity: BodyMeasurementEntity)
}
