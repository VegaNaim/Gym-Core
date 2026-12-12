package com.gymcore.app.data.local;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "routines")
public class RoutineEntity {
    @PrimaryKey(autoGenerate = true)
    public long id;

    @NonNull
    @ColumnInfo(name = "name")
    public String name = "";

    @ColumnInfo(name = "notes")
    public String notes;

    @ColumnInfo(name = "exercise_names")
    public String exerciseNames;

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
