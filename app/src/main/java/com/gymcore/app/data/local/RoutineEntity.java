package com.gymcore.app.data.local;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

import java.util.UUID;

@Entity(tableName = "routines", indices = {@Index(value = {"uuid"}, unique = true)})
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

    @ColumnInfo(name = "scheduledOrCreatedAt", defaultValue = "0")
    public long scheduledOrCreatedAt = System.currentTimeMillis();

    @NonNull
    @ColumnInfo(name = "exercise_configs_json", defaultValue = "''")
    public String exerciseConfigsJson = "";
}
