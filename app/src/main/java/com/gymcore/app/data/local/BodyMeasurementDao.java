package com.gymcore.app.data.local;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface BodyMeasurementDao {
    @Query("SELECT * FROM body_measurements WHERE isDeleted = 0 ORDER BY dateEpochMillis DESC, id DESC")
    LiveData<List<BodyMeasurementEntity>> observeActiveAll();

    @Query("SELECT * FROM body_measurements WHERE isDeleted = 0 AND dateEpochMillis >= :sinceEpochMillis ORDER BY dateEpochMillis ASC, id ASC")
    LiveData<List<BodyMeasurementEntity>> observeActiveSince(long sinceEpochMillis);

    @Query("SELECT * FROM body_measurements ORDER BY dateEpochMillis DESC, id DESC")
    List<BodyMeasurementEntity> getAllForSync();

    @Query("SELECT * FROM body_measurements WHERE uuid = :uuid LIMIT 1")
    BodyMeasurementEntity getByUuid(String uuid);

    @Query("SELECT * FROM body_measurements WHERE id = :id LIMIT 1")
    BodyMeasurementEntity getById(long id);

    @Query("SELECT * FROM body_measurements WHERE id = :id AND isDeleted = 0 LIMIT 1")
    LiveData<BodyMeasurementEntity> observeById(long id);

    @Insert
    long insert(BodyMeasurementEntity entity);

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    long insertIgnore(BodyMeasurementEntity entity);

    @Query("UPDATE body_measurements SET " +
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
            "WHERE id = :id")
    void updateFields(long id,
                      long dateEpochMillis,
                      Double weightKg,
                      Double neckCm,
                      Double waistCm,
                      Double chestCm,
                      Double hipCm,
                      Double armCm,
                      Double leftArmCm,
                      Double rightArmCm,
                      Double leftForearmCm,
                      Double rightForearmCm,
                      Double thighCm,
                      Double leftThighCm,
                      Double rightThighCm,
                      Double leftCalfCm,
                      Double rightCalfCm,
                      Double bodyFatPercent,
                      Double navyBodyFatPercent,
                      Double classicBodyFatPercent,
                      String notes,
                      long updatedAt);

    @Query("UPDATE body_measurements SET isDeleted = 1, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    void markDeleted(long id, long updatedAt);

    @Query("UPDATE body_measurements SET isSynced = 1 WHERE uuid = :uuid AND updatedAt = :updatedAt")
    void markSynced(String uuid, long updatedAt);

    @Update
    void updateFromSync(BodyMeasurementEntity entity);
}
