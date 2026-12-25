package com.gymcore.app.data.local;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

import java.util.UUID;

@Entity(tableName = "sessions", indices = {@Index(value = {"uuid"}, unique = true)})
public class WorkoutSessionEntity {
    @PrimaryKey(autoGenerate = true)
    public long id;

    @ColumnInfo(name = "routine_id")
    public Long routineId;

    @ColumnInfo(name = "routine_uuid")
    public String routineUuid;

    @ColumnInfo(name = "session_name")
    public String sessionName;

    @ColumnInfo(name = "start_timestamp")
    public Long startTimestamp;

    @ColumnInfo(name = "duration_seconds")
    public long durationSeconds;

    @ColumnInfo(name = "is_finished")
    public boolean isFinished;

    @NonNull
    @ColumnInfo(name = "uuid")
    public String uuid = UUID.randomUUID().toString();

    @ColumnInfo(name = "updatedAt")
    public long updatedAt = System.currentTimeMillis();

    @ColumnInfo(name = "isSynced")
    public boolean isSynced;

    @ColumnInfo(name = "isDeleted")
    public boolean isDeleted;

    @NonNull
    @ColumnInfo(name = "category", defaultValue = "''")
    public String category = "";
}
