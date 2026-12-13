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
 * Individual measurement fields are nullable so users can log any subset of metrics.
 * Preserves v11 {@code armCm} / {@code thighCm} alongside v12 bilateral &amp; neck columns
 * and computed U.S. Navy / Classic (Deurenberg) body fat estimates.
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

    /** Legacy v11 arm average (kept synced when bilateral arms are recorded). */
    @Nullable
    @ColumnInfo(name = "armCm")
    public Double armCm;

    /** Legacy v11 thigh average (kept synced when bilateral thighs are recorded). */
    @Nullable
    @ColumnInfo(name = "thighCm")
    public Double thighCm;

    /** Optional user-entered manual body fat %. */
    @Nullable
    @ColumnInfo(name = "bodyFatPercent")
    public Double bodyFatPercent;

    // --- Additive v12 bilateral, neck and computed body fat columns ---

    @Nullable
    @ColumnInfo(name = "neckCm")
    public Double neckCm;

    @Nullable
    @ColumnInfo(name = "leftArmCm")
    public Double leftArmCm;

    @Nullable
    @ColumnInfo(name = "rightArmCm")
    public Double rightArmCm;

    @Nullable
    @ColumnInfo(name = "leftForearmCm")
    public Double leftForearmCm;

    @Nullable
    @ColumnInfo(name = "rightForearmCm")
    public Double rightForearmCm;

    @Nullable
    @ColumnInfo(name = "leftThighCm")
    public Double leftThighCm;

    @Nullable
    @ColumnInfo(name = "rightThighCm")
    public Double rightThighCm;

    @Nullable
    @ColumnInfo(name = "leftCalfCm")
    public Double leftCalfCm;

    @Nullable
    @ColumnInfo(name = "rightCalfCm")
    public Double rightCalfCm;

    @Nullable
    @ColumnInfo(name = "navyBodyFatPercent")
    public Double navyBodyFatPercent;

    @Nullable
    @ColumnInfo(name = "classicBodyFatPercent")
    public Double classicBodyFatPercent;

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
                || neckCm != null
                || leftArmCm != null
                || rightArmCm != null
                || leftForearmCm != null
                || rightForearmCm != null
                || leftThighCm != null
                || rightThighCm != null
                || leftCalfCm != null
                || rightCalfCm != null
                || bodyFatPercent != null
                || navyBodyFatPercent != null
                || classicBodyFatPercent != null;
    }

    @Nullable
    public Double effectiveBodyFatPercent() {
        if (bodyFatPercent != null) return bodyFatPercent;
        if (navyBodyFatPercent != null) return navyBodyFatPercent;
        return classicBodyFatPercent;
    }
}
