package com.gymcore.app.data.local;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

import com.gymcore.app.R;

import java.util.UUID;

@Entity(tableName = "meal_groups", indices = {@Index(value = {"uuid"}, unique = true)})
public class MealGroupEntity {
    @PrimaryKey(autoGenerate = true)
    public long id;

    @NonNull
    public String uuid = UUID.randomUUID().toString();

    @NonNull
    public String name = "";

    public int sortOrder;

    public long updatedAt = System.currentTimeMillis();

    public boolean isDeleted;

    @ColumnInfo(name = "isSynced", defaultValue = "0")
    public boolean isSynced;

    @NonNull
    public String getLocalizedDisplayName(@NonNull Context context) {
        if (MealType.DESAYUNO.name().equals(uuid) && "Desayuno".equalsIgnoreCase(name.trim())) {
            return context.getString(R.string.meal_type_breakfast);
        }
        if (MealType.COMIDA.name().equals(uuid) && "Comida".equalsIgnoreCase(name.trim())) {
            return context.getString(R.string.meal_type_lunch);
        }
        if (MealType.CENA.name().equals(uuid) && "Cena".equalsIgnoreCase(name.trim())) {
            return context.getString(R.string.meal_type_dinner);
        }
        if (MealType.SNACK.name().equals(uuid) && "Snack".equalsIgnoreCase(name.trim())) {
            return context.getString(R.string.meal_type_snack);
        }
        return name;
    }
}
