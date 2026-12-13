package com.gymcore.app;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Transformations;

import com.gymcore.app.data.local.MealGroupEntity;
import com.gymcore.app.data.local.MealLogEntity;
import com.gymcore.app.data.repository.GymRepository;
import com.gymcore.app.models.NutritionGoals;

import java.util.List;
import java.util.function.Consumer;

public class NutritionViewModel extends AndroidViewModel {
    private final GymRepository repository;
    private final MutableLiveData<Long> selectedDate = new MutableLiveData<>(System.currentTimeMillis());
    private final LiveData<List<MealLogEntity>> meals;
    private final LiveData<List<MealGroupEntity>> mealGroups;
    private final MutableLiveData<NutritionGoals> goals;

    public NutritionViewModel(@NonNull Application application) {
        super(application);
        repository = new GymRepository(application);
        meals = Transformations.switchMap(selectedDate, repository::observeMealsForDay);
        mealGroups = repository.observeMealGroups();
        goals = new MutableLiveData<>(repository.getNutritionGoals());
    }

    public LiveData<Long> getSelectedDate() {
        return selectedDate;
    }

    public LiveData<List<MealLogEntity>> getMeals() {
        return meals;
    }

    public LiveData<List<MealGroupEntity>> getMealGroups() {
        return mealGroups;
    }

    public LiveData<NutritionGoals> getGoals() {
        return goals;
    }

    public void setSelectedDate(long dateEpochMillis) {
        selectedDate.setValue(dateEpochMillis);
    }

    public void saveGoals(NutritionGoals newGoals) {
        repository.saveNutritionGoals(newGoals);
        goals.setValue(newGoals);
    }

    public void addMeal(String mealType, String foodName, double calories, double proteinGrams,
                        double carbsGrams, double fatGrams, long dateEpochMillis) {
        repository.addMeal(mealType, foodName, calories, proteinGrams, carbsGrams, fatGrams,
                dateEpochMillis);
    }

    public void addMeal(String mealType, String foodName, double calories, double proteinGrams,
                        double carbsGrams, double fatGrams, long dateEpochMillis, String mealTag) {
        repository.addMeal(mealType, foodName, calories, proteinGrams, carbsGrams, fatGrams,
                dateEpochMillis, mealTag);
    }

    public void addMealsBatch(List<MealLogEntity> entries, Runnable onCompleted) {
        repository.addMealsBatch(entries, onCompleted);
    }

    public void updateMeal(long id, String foodName, double calories, double proteinGrams,
                           double carbsGrams, double fatGrams) {
        repository.updateMeal(id, foodName, calories, proteinGrams, carbsGrams, fatGrams);
    }

    public void updateMeal(long id, String mealType, String foodName, double calories,
                           double proteinGrams, double carbsGrams, double fatGrams,
                           long dateEpochMillis, String mealTag) {
        repository.updateMeal(id, mealType, foodName, calories, proteinGrams, carbsGrams,
                fatGrams, dateEpochMillis, mealTag);
    }

    public void deleteMeal(long id) {
        repository.deleteMeal(id);
    }

    public void createMealGroup(String name, Consumer<Long> onCreated) {
        repository.createMealGroup(name, onCreated);
    }

    public void renameMealGroup(long groupId, String newName) {
        repository.renameMealGroup(groupId, newName);
    }

    public void countMealsInGroup(String groupUuid, Consumer<Integer> callback) {
        repository.countMealsInGroup(groupUuid, callback);
    }

    public void deleteMealGroup(long groupId) {
        repository.deleteMealGroup(groupId);
    }

    public void deleteMealGroupAndMoveMeals(long groupId, String oldGroupUuid, String targetGroupUuid) {
        repository.deleteMealGroupAndMoveMeals(groupId, oldGroupUuid, targetGroupUuid);
    }

    public void deleteMealGroupAndMeals(long groupId, String groupUuid) {
        repository.deleteMealGroupAndMeals(groupId, groupUuid);
    }
}
