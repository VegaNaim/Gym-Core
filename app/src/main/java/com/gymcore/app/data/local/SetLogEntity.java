package com.gymcore.app.data.local;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

import java.util.UUID;

@Entity(tableName = "set_logs", indices = {@Index(value = {"uuid"}, unique = true)})
public class SetLogEntity {
    @PrimaryKey(autoGenerate = true)
    public long id;

    @ColumnInfo(name = "session_id")
    public long sessionId;

    @NonNull
    @ColumnInfo(name = "session_uuid", defaultValue = "''")
    public String sessionUuid = "";

    @NonNull
    @ColumnInfo(name = "exercise_name")
    public String exerciseName = "";

    @ColumnInfo(name = "set_number")
    public int setNumber;

    @ColumnInfo(name = "weight_kg")
    public double weightKg;

    @ColumnInfo(name = "reps")
    public int reps;

    @NonNull
    @ColumnInfo(name = "set_type", defaultValue = "'NORMAL'")
    public String setType = SetType.NORMAL.name();

    @NonNull
    @ColumnInfo(name = "notes", defaultValue = "''")
    public String notes = "";

    @ColumnInfo(name = "is_completed")
    public boolean isCompleted;

    @NonNull
    @ColumnInfo(name = "uuid")
    public String uuid = UUID.randomUUID().toString();

    @ColumnInfo(name = "updatedAt")
    public long updatedAt = System.currentTimeMillis();

    @ColumnInfo(name = "isSynced")
    public boolean isSynced;

    @ColumnInfo(name = "isDeleted")
    public boolean isDeleted;
}
