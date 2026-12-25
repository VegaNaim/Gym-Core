package com.gymcore.app;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Transformations;

import com.gymcore.app.data.local.BodyMeasurementEntity;
import com.gymcore.app.data.local.MealLogEntity;
import com.gymcore.app.data.local.SetLogEntity;
import com.gymcore.app.data.local.WorkoutSessionEntity;
import com.gymcore.app.data.repository.GymRepository;
import com.gymcore.app.models.AnalyticsData;

import java.util.List;

public class AnalyticsViewModel extends AndroidViewModel {
    private static final long TWO_WEEKS_MILLIS = 15L * 24L * 60L * 60L * 1000L;

    private final GymRepository repository;
    private final MutableLiveData<String> period = new MutableLiveData<>("DAY");
    private final LiveData<AnalyticsData> analyticsData;
    private final LiveData<List<BodyMeasurementEntity>> bodyMeasurements;
    private final LiveData<List<WorkoutSessionEntity>> finishedSessions;
    private final LiveData<List<SetLogEntity>> allSetLogs;
    private final LiveData<List<MealLogEntity>> recentMeals;

    public AnalyticsViewModel(@NonNull Application application) {
        super(application);
        repository = new GymRepository(application);
        analyticsData = Transformations.switchMap(period, repository::observeAnalyticsData);
        bodyMeasurements = repository.observeBodyMeasurements();
        finishedSessions = repository.observeFinishedSessions();
        allSetLogs = repository.observeAllSetLogs();
        recentMeals = repository.observeMealsSince(System.currentTimeMillis() - TWO_WEEKS_MILLIS);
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

    public LiveData<List<SetLogEntity>> getAllSetLogs() {
        return allSetLogs;
    }

    public LiveData<List<MealLogEntity>> getRecentMeals() {
        return recentMeals;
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

    public void addBodyMeasurement(@NonNull GymRepository.BodyMeasurementInput input) {
        repository.addBodyMeasurement(input);
    }

    public void updateBodyMeasurement(long id, @NonNull GymRepository.BodyMeasurementInput input) {
        repository.updateBodyMeasurement(id, input);
    }

    public void deleteBodyMeasurement(long id) {
        repository.deleteBodyMeasurement(id);
    }

    public void loadSessionForEdit(
            long sessionId,
            java.util.function.Consumer<com.gymcore.app.util.PastSessionEditorEngine.LoadedSession> onLoaded) {
        repository.loadSessionForEdit(sessionId, onLoaded);
    }

    public void saveEditedPastSession(
            com.gymcore.app.util.PastSessionEditorEngine.EditedSessionPayload payload,
            java.util.function.Consumer<com.gymcore.app.util.PastSessionEditorEngine.SaveSummary> onSaved) {
        repository.saveEditedPastSession(payload, onSaved);
    }

    public void discardWorkoutSession(long sessionId) {
        repository.discardWorkoutSession(sessionId);
    }
}
