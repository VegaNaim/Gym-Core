package com.gymcore.app;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;

import com.gymcore.app.data.local.SetLogEntity;
import com.gymcore.app.data.repository.GymRepository;
import com.gymcore.app.data.repository.GymRepository.LoggedSetResult;
import com.gymcore.app.models.RoutineExerciseConfig;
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

    public void startWorkoutSession(Long routineId, String sessionName, String category,
                                    long startTimestamp, Consumer<Long> onStarted) {
        repository.startWorkoutSession(routineId, sessionName, category, startTimestamp, onStarted);
    }

    public void loadWorkoutSessionWithSets(long sessionId,
                                           Consumer<GymRepository.ActiveSessionSnapshot> callback) {
        repository.loadWorkoutSessionWithSets(sessionId, callback);
    }

    public void findActiveUnfinishedSession(Long expectedRoutineId, boolean allowAnyRoutine,
                                            Consumer<GymRepository.ActiveSessionSnapshot> callback) {
        repository.findActiveUnfinishedSession(expectedRoutineId, allowAnyRoutine, callback);
    }

    public void discardWorkoutSession(long sessionId) {
        repository.discardWorkoutSession(sessionId);
    }

    public void finishWorkoutSession(long sessionId, long durationSeconds) {
        repository.finishWorkoutSession(sessionId, durationSeconds);
    }

    public void logSet(long sessionId, String exerciseName, int setNumber, double weightKg, int reps,
                       String setType, Consumer<LoggedSetResult> onLogged) {
        repository.logSet(sessionId, exerciseName, setNumber, weightKg, reps, setType, onLogged);
    }

    public void updateSet(long setId, double weightKg, int reps, int setNumber) {
        repository.updateSet(setId, weightKg, reps, setNumber);
    }

    public void updateSetWithNotes(long setId, double weightKg, int reps, int setNumber, String notes) {
        repository.updateSetWithNotes(setId, weightKg, reps, setNumber, notes);
    }

    public void updateSetType(long setId, String setType) {
        repository.updateSetType(setId, setType);
    }

    public void deleteSet(long setId) {
        repository.deleteSet(setId);
    }

    public void updateRoutineName(long routineId, String name) {
        repository.updateRoutineName(routineId, name);
    }

    public void updateRoutineExercises(long routineId, List<String> exercises) {
        repository.updateRoutineExercises(routineId, exercises);
    }

    public void updateRoutineExerciseConfigs(long routineId, List<RoutineExerciseConfig> configs) {
        repository.updateRoutineExerciseConfigs(routineId, configs);
    }

    public void renameRoutineExercise(long routineId, String oldName, String newName) {
        repository.renameRoutineExercise(routineId, oldName, newName);
    }

    public void renameSessionExercise(long sessionId, String oldName, String newName) {
        repository.renameSessionExercise(sessionId, oldName, newName);
    }

    public void updateWorkoutSessionName(long sessionId, String name) {
        repository.updateWorkoutSessionName(sessionId, name);
    }

    public void updateWorkoutSessionMetadata(long sessionId, String sessionName,
                                             String category, long startTimestamp) {
        repository.updateWorkoutSessionMetadata(sessionId, sessionName, category, startTimestamp);
    }
}
