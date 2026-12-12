package com.gymcore.app;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;

import com.gymcore.app.data.local.RoutineEntity;
import com.gymcore.app.data.repository.GymRepository;

import java.util.List;
import java.util.function.Consumer;

public class MainViewModel extends AndroidViewModel {
    private final GymRepository repository;
    private final LiveData<List<RoutineEntity>> routines;

    public MainViewModel(@NonNull Application application) {
        super(application);
        repository = new GymRepository(application);
        routines = repository.observeRoutines();
    }

    public LiveData<List<RoutineEntity>> getRoutines() {
        return routines;
    }

    public void createRoutine(String name, String notes, List<String> exercises, Consumer<Long> onCreated) {
        repository.createRoutine(name, notes, exercises, onCreated);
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

    public void renameRoutineExercise(long routineId, String oldName, String newName) {
        repository.renameRoutineExercise(routineId, oldName, newName);
    }
}
