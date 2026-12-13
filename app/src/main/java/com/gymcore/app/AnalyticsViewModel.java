package com.gymcore.app;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Transformations;

import com.gymcore.app.data.local.BodyMeasurementEntity;
import com.gymcore.app.data.local.WorkoutSessionEntity;
import com.gymcore.app.data.repository.GymRepository;
import com.gymcore.app.models.AnalyticsData;

import java.util.List;

public class AnalyticsViewModel extends AndroidViewModel {
    private final GymRepository repository;
    private final MutableLiveData<String> period = new MutableLiveData<>("DAY");
    private final LiveData<AnalyticsData> analyticsData;
    private final LiveData<List<BodyMeasurementEntity>> bodyMeasurements;
    private final LiveData<List<WorkoutSessionEntity>> finishedSessions;

    public AnalyticsViewModel(@NonNull Application application) {
        super(application);
        repository = new GymRepository(application);
        analyticsData = Transformations.switchMap(period, repository::observeAnalyticsData);
        bodyMeasurements = repository.observeBodyMeasurements();
        finishedSessions = repository.observeFinishedSessions();
    }

    public LiveData<AnalyticsData> getAnalyticsData() {
        return analyticsData;
    }

    public LiveData<List<BodyMeasurementEntity>> getBodyMeasurements() {
        return bodyMeasurements;
    }

    public LiveData<List<WorkoutSessionEntity>> getFinishedSessions() {
        return finishedSessions;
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

    public void addBodyMeasurement(long dateEpochMillis,
                                   Double weightKg,
                                   Double waistCm,
                                   Double chestCm,
                                   Double hipCm,
                                   Double armCm,
                                   Double thighCm,
                                   Double bodyFatPercent,
                                   String notes) {
        repository.addBodyMeasurement(dateEpochMillis, weightKg, waistCm, chestCm, hipCm,
                armCm, thighCm, bodyFatPercent, notes);
    }

    public void updateBodyMeasurement(long id,
                                      long dateEpochMillis,
                                      Double weightKg,
                                      Double waistCm,
                                      Double chestCm,
                                      Double hipCm,
                                      Double armCm,
                                      Double thighCm,
                                      Double bodyFatPercent,
                                      String notes) {
        repository.updateBodyMeasurement(id, dateEpochMillis, weightKg, waistCm, chestCm, hipCm,
                armCm, thighCm, bodyFatPercent, notes);
    }

    public void deleteBodyMeasurement(long id) {
        repository.deleteBodyMeasurement(id);
    }
}
