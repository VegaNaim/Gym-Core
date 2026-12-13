package com.gymcore.app.data.local;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

import java.util.UUID;

/**
 * Canonical body measurement record stored always in metric units (kg and cm).
 * Individual measurement fields are nullable so users can log only weight, only waist,
 * or a full set of measurements at any timestamp.
 */
@Entity(
        tableName = "body_measurements",
        indices = {
                @Index(name = "index_body_measurements_uuid", value = {"uuid"}, unique = true),
                @Index(name = "index_body_measurements_date", value = {"dateEpochMillis"})
        }
)
public class BodyMeasurementEntity {
    @PrimaryKey(autoGenerate = true)
    public long id;

    @NonNull
    @ColumnInfo(name = "uuid")
    public String uuid = UUID.randomUUID().toString();

    @ColumnInfo(name = "dateEpochMillis")
    public long dateEpochMillis = System.currentTimeMillis();

    @Nullable
    @ColumnInfo(name = "weightKg")
    public Double weightKg;

    @Nullable
    @ColumnInfo(name = "waistCm")
    public Double waistCm;

    @Nullable
    @ColumnInfo(name = "chestCm")
    public Double chestCm;

    @Nullable
    @ColumnInfo(name = "hipCm")
    public Double hipCm;

    @Nullable
    @ColumnInfo(name = "armCm")
    public Double armCm;

    @Nullable
    @ColumnInfo(name = "thighCm")
    public Double thighCm;

    @Nullable
    @ColumnInfo(name = "bodyFatPercent")
    public Double bodyFatPercent;

    @NonNull
    @ColumnInfo(name = "notes", defaultValue = "''")
    public String notes = "";

    @ColumnInfo(name = "updatedAt")
    public long updatedAt = System.currentTimeMillis();

    @ColumnInfo(name = "serverUpdatedAt", defaultValue = "0")
    public long serverUpdatedAt;

    @ColumnInfo(name = "isSynced", defaultValue = "0")
    public boolean isSynced;

    @ColumnInfo(name = "isDeleted", defaultValue = "0")
    public boolean isDeleted;

    public boolean hasAnyMeasurement() {
        return weightKg != null
                || waistCm != null
                || chestCm != null
                || hipCm != null
                || armCm != null
                || thighCm != null
                || bodyFatPercent != null;
    }
}
