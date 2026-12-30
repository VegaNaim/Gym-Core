package com.gymcore.app.data.local

import androidx.lifecycle.LiveData
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update

@Dao
interface ExerciseCatalogDao {
    @Query("SELECT * FROM exercise_catalog ORDER BY name COLLATE NOCASE ASC")
    fun observeAll(): LiveData<List<ExerciseCatalogEntity>>

    @Query("SELECT * FROM exercise_catalog ORDER BY name COLLATE NOCASE ASC")
    fun getAllSync(): List<ExerciseCatalogEntity>

    @Query("SELECT * FROM exercise_catalog WHERE id = :id LIMIT 1")
    fun getByIdSync(id: Long): ExerciseCatalogEntity?

    @Query("SELECT * FROM exercise_catalog WHERE normalized_name = :normalizedName LIMIT 1")
    fun getByNormalizedNameSync(normalizedName: String): ExerciseCatalogEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(entity: ExerciseCatalogEntity): Long

    @Update
    fun update(entity: ExerciseCatalogEntity)

    @Query(
        "UPDATE exercise_catalog SET name = :name, primary_muscle = :primaryMuscle, " +
            "secondary_muscles = :secondaryMuscles, equipment = :equipment, updated_at = :updatedAt " +
            "WHERE normalized_name = :normalizedName"
    )
    fun updateByNormalizedName(
        normalizedName: String,
        name: String,
        primaryMuscle: String,
        secondaryMuscles: String,
        equipment: String,
        updatedAt: Long
    )
}
