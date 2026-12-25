package com.gymcore.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.switchMap
import com.gymcore.app.data.local.MealGroupEntity
import com.gymcore.app.data.local.MealLogEntity
import com.gymcore.app.data.repository.GymRepository
import com.gymcore.app.models.NutritionGoals
import java.util.function.Consumer

class NutritionViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = GymRepository(application)
    private val _selectedDate = MutableLiveData(System.currentTimeMillis())
    val selectedDate: LiveData<Long> = _selectedDate
    val meals: LiveData<List<MealLogEntity>> = _selectedDate.switchMap { repository.observeMealsForDay(it) }
    val mealGroups: LiveData<List<MealGroupEntity>> = repository.observeMealGroups()
    private val _goals = MutableLiveData(repository.getNutritionGoals())
    val goals: LiveData<NutritionGoals> = _goals

    fun setSelectedDate(dateEpochMillis: Long) {
        _selectedDate.value = dateEpochMillis
    }

    fun saveGoals(newGoals: NutritionGoals) {
        repository.saveNutritionGoals(newGoals)
        _goals.value = newGoals
    }

    @JvmOverloads
    fun addMeal(
        mealType: String?,
        foodName: String?,
        calories: Double,
        proteinGrams: Double,
        carbsGrams: Double,
        fatGrams: Double,
        dateEpochMillis: Long,
        mealTag: String? = ""
    ) {
        repository.addMeal(
            mealType, foodName, calories, proteinGrams, carbsGrams, fatGrams,
            dateEpochMillis, mealTag
        )
    }

    fun addMealsBatch(entries: List<MealLogEntity>?, onCompleted: Runnable?) {
        repository.addMealsBatch(entries, onCompleted)
    }

    fun updateMeal(
        id: Long,
        foodName: String?,
        calories: Double,
        proteinGrams: Double,
        carbsGrams: Double,
        fatGrams: Double
    ) {
        repository.updateMeal(id, foodName, calories, proteinGrams, carbsGrams, fatGrams)
    }

    fun updateMeal(
        id: Long,
        mealType: String?,
        foodName: String?,
        calories: Double,
        proteinGrams: Double,
        carbsGrams: Double,
        fatGrams: Double,
        dateEpochMillis: Long,
        mealTag: String?
    ) {
        repository.updateMeal(
            id, mealType, foodName, calories, proteinGrams, carbsGrams,
            fatGrams, dateEpochMillis, mealTag
        )
    }

    fun deleteMeal(id: Long) {
        repository.deleteMeal(id)
    }

    fun createMealGroup(name: String?, onCreated: Consumer<Long>?) {
        repository.createMealGroup(name, onCreated)
    }

    fun renameMealGroup(groupId: Long, newName: String?) {
        repository.renameMealGroup(groupId, newName)
    }

    fun countMealsInGroup(groupUuid: String, callback: Consumer<Int>) {
        repository.countMealsInGroup(groupUuid, callback)
    }

    fun deleteMealGroup(groupId: Long) {
        repository.deleteMealGroup(groupId)
    }

    fun deleteMealGroupAndMoveMeals(groupId: Long, oldGroupUuid: String, targetGroupUuid: String) {
        repository.deleteMealGroupAndMoveMeals(groupId, oldGroupUuid, targetGroupUuid)
    }

    fun deleteMealGroupAndMeals(groupId: Long, groupUuid: String) {
        repository.deleteMealGroupAndMeals(groupId, groupUuid)
    }
}
