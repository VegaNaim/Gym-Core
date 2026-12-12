package com.gymcore.app;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Transformations;

import com.gymcore.app.data.repository.GymRepository;
import com.gymcore.app.models.AnalyticsData;

public class AnalyticsViewModel extends AndroidViewModel {
    private final GymRepository repository;
    private final MutableLiveData<String> period = new MutableLiveData<>("DAY");
    private final LiveData<AnalyticsData> analyticsData;

    public AnalyticsViewModel(@NonNull Application application) {
        super(application);
        repository = new GymRepository(application);
        analyticsData = Transformations.switchMap(period, repository::observeAnalyticsData);
    }

    public LiveData<AnalyticsData> getAnalyticsData() {
        return analyticsData;
    }

    public void setPeriod(String value) {
        period.setValue(value);
    }

    public void updateSet(long setId, double weightKg, int reps, int setNumber) {
        repository.updateSet(setId, weightKg, reps, setNumber);
    }

    public void deleteSet(long setId) {
        repository.deleteSet(setId);
    }

    public void deleteExerciseRecords(String exerciseName) {
        repository.deleteExerciseRecords(exerciseName);
    }
}
