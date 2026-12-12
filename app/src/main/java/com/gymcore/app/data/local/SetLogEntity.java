package com.gymcore.app.data.local;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "set_logs")
public class SetLogEntity {
    @PrimaryKey(autoGenerate = true)
    public long id;

    @ColumnInfo(name = "session_id")
    public long sessionId;

    @NonNull
    @ColumnInfo(name = "exercise_name")
    public String exerciseName = "";

    @ColumnInfo(name = "set_number")
    public int setNumber;

    @ColumnInfo(name = "weight_kg")
    public double weightKg;

    @ColumnInfo(name = "reps")
    public int reps;

    @ColumnInfo(name = "is_completed")
    public boolean isCompleted;

    @NonNull
    @ColumnInfo(name = "uuid")
    public String uuid = "";

    @ColumnInfo(name = "updatedAt")
    public long updatedAt;

    @ColumnInfo(name = "isSynced")
    public boolean isSynced;

    @ColumnInfo(name = "isDeleted")
    public boolean isDeleted;
}
