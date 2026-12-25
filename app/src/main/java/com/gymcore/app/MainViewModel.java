package com.gymcore.app;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;

import com.gymcore.app.data.local.RoutineEntity;
import com.gymcore.app.data.local.WorkoutSessionEntity;
import com.gymcore.app.data.repository.GymRepository;
import com.gymcore.app.models.RoutineExerciseConfig;

import java.util.List;
import java.util.function.Consumer;

public class MainViewModel extends AndroidViewModel {
    private final GymRepository repository;
    private final LiveData<List<RoutineEntity>> routines;
    private final LiveData<List<WorkoutSessionEntity>> finishedSessions;

    public MainViewModel(@NonNull Application application) {
        super(application);
        repository = new GymRepository(application);
        routines = repository.observeRoutines();
        finishedSessions = repository.observeFinishedSessions();
    }

    public LiveData<List<RoutineEntity>> getRoutines() {
        return routines;
    }

    public LiveData<List<WorkoutSessionEntity>> getFinishedSessions() {
        return finishedSessions;
    }

    public void createRoutine(String name, String notes, List<String> exercises, Consumer<Long> onCreated) {
        repository.createRoutine(name, notes, exercises, onCreated);
    }

    public void createRoutine(String name, String notes, List<String> exercises,
                              String category, long scheduledOrCreatedAt, Consumer<Long> onCreated) {
        repository.createRoutine(name, notes, exercises, category, scheduledOrCreatedAt, onCreated);
    }

    public void createRoutineWithConfigs(String name, String notes,
                                         List<RoutineExerciseConfig> configs,
                                         String category, long scheduledOrCreatedAt,
                                         Consumer<Long> onCreated) {
        repository.createRoutineWithConfigs(name, notes, configs, category, scheduledOrCreatedAt, onCreated);
    }

    public void loadFreshRoutineById(long routineId, Consumer<RoutineEntity> onLoaded) {
        repository.loadFreshRoutineById(routineId, onLoaded);
    }

    public void deleteRoutine(long routineId) {
        repository.deleteRoutine(routineId);
    }

    public void updateRoutineName(long routineId, String name) {
        repository.updateRoutineName(routineId, name);
    }

    public void updateRoutine(long routineId, String name, List<String> exercises) {
        repository.updateRoutine(routineId, name, exercises);
    }

    public void updateRoutine(long routineId, String name, List<String> exercises,
                              String category, long scheduledOrCreatedAt) {
        repository.updateRoutine(routineId, name, exercises, category, scheduledOrCreatedAt);
    }

    public void updateRoutineWithConfigs(long routineId, String name,
                                         List<RoutineExerciseConfig> configs,
                                         String category, long scheduledOrCreatedAt) {
        repository.updateRoutineWithConfigs(routineId, name, configs, category, scheduledOrCreatedAt);
    }

    public void renameRoutineExercise(long routineId, String oldName, String newName) {
        repository.renameRoutineExercise(routineId, oldName, newName);
    }

    public void updateWorkoutSessionMetadata(long sessionId, String sessionName,
                                             String category, long startTimestamp) {
        repository.updateWorkoutSessionMetadata(sessionId, sessionName, category, startTimestamp);
    }

    public void loadSessionForEdit(long sessionId,
                                   Consumer<com.gymcore.app.util.PastSessionEditorEngine.LoadedSession> onLoaded) {
        repository.loadSessionForEdit(sessionId, onLoaded);
    }

    public void saveEditedPastSession(com.gymcore.app.util.PastSessionEditorEngine.EditedSessionPayload payload,
                                      Consumer<com.gymcore.app.util.PastSessionEditorEngine.SaveSummary> onSaved) {
        repository.saveEditedPastSession(payload, onSaved);
    }

    public void discardWorkoutSession(long sessionId) {
        repository.discardWorkoutSession(sessionId);
    }
}
