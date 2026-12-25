package com.gymcore.app.data.local;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

import java.util.UUID;

@Entity(tableName = "meal_logs", indices = {@Index(value = {"uuid"}, unique = true)})
public class MealLogEntity {
    @PrimaryKey(autoGenerate = true)
    public long id;

    @NonNull
    public String uuid = UUID.randomUUID().toString();

    public long dateEpochMillis;

    @NonNull
    public String mealType = MealType.DESAYUNO.name();

    @NonNull
    public String foodName = "";

    public double calories;
    public double proteinGrams;
    public double carbsGrams;
    public double fatGrams;
    public long updatedAt = System.currentTimeMillis();
    public boolean isSynced;
    public boolean isDeleted;

    @NonNull
    @ColumnInfo(name = "mealTag", defaultValue = "''")
    public String mealTag = "";
}
