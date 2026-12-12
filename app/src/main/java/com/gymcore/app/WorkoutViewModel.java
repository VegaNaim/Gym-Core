package com.gymcore.app;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;

import com.gymcore.app.data.local.SetLogEntity;
import com.gymcore.app.data.repository.GymRepository;
import com.gymcore.app.models.SetLog;

import java.util.List;
import java.util.function.Consumer;

public class WorkoutViewModel extends AndroidViewModel {
    private final GymRepository repository;

    public WorkoutViewModel(@NonNull Application application) {
        super(application);
        repository = new GymRepository(application);
    }

    public LiveData<List<SetLogEntity>> observeSessionSets(long sessionId) {
        return repository.observeSessionSets(sessionId);
    }

    public LiveData<List<SetLog>> observePreviousSessionSets(String exerciseName, long sessionId) {
        return repository.observePreviousSessionSets(exerciseName, sessionId);
    }

    public void startWorkoutSession(Long routineId, String sessionName, Consumer<Long> onStarted) {
        repository.startWorkoutSession(routineId, sessionName, onStarted);
    }

    public void finishWorkoutSession(long sessionId, long durationSeconds) {
        repository.finishWorkoutSession(sessionId, durationSeconds);
    }

    public void logSet(long sessionId, String exerciseName, int setNumber, double weightKg, int reps,
                       Consumer<Long> onLogged) {
        repository.logSet(sessionId, exerciseName, setNumber, weightKg, reps, onLogged);
    }

    public void updateSet(long setId, double weightKg, int reps, int setNumber) {
        repository.updateSet(setId, weightKg, reps, setNumber);
    }

    public void deleteSet(long setId) {
        repository.deleteSet(setId);
    }
}
