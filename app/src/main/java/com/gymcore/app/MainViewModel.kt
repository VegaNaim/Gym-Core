package com.gymcore.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import com.gymcore.app.data.local.RoutineEntity
import com.gymcore.app.data.local.WorkoutSessionEntity
import com.gymcore.app.data.repository.GymRepository
import com.gymcore.app.models.RoutineExerciseConfig
import com.gymcore.app.util.PastSessionEditorEngine
import java.util.function.Consumer

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = GymRepository(application)
    val routines: LiveData<List<RoutineEntity>> = repository.observeRoutines()
    val finishedSessions: LiveData<List<WorkoutSessionEntity>> = repository.observeFinishedSessions()

    fun createRoutine(name: String, notes: String?, exercises: List<String>, onCreated: Consumer<Long>) {
        repository.createRoutine(name, notes, exercises, onCreated)
    }

    fun createRoutine(
        name: String,
        notes: String?,
        exercises: List<String>,
        category: String?,
        scheduledOrCreatedAt: Long,
        onCreated: Consumer<Long>
    ) {
        repository.createRoutine(name, notes, exercises, category, scheduledOrCreatedAt, onCreated)
    }

    fun createRoutineWithConfigs(
        name: String?,
        notes: String?,
        configs: List<RoutineExerciseConfig>,
        category: String?,
        scheduledOrCreatedAt: Long,
        onCreated: Consumer<Long>?
    ) {
        repository.createRoutineWithConfigs(name, notes, configs, category, scheduledOrCreatedAt, onCreated)
    }

    fun loadFreshRoutineById(routineId: Long, onLoaded: Consumer<RoutineEntity?>?) {
        repository.loadFreshRoutineById(routineId, onLoaded)
    }

    fun deleteRoutine(routineId: Long) {
        repository.deleteRoutine(routineId)
    }

    fun updateRoutineName(routineId: Long, name: String) {
        repository.updateRoutineName(routineId, name)
    }

    fun updateRoutine(routineId: Long, name: String?, exercises: List<String>?) {
        repository.updateRoutine(routineId, name, exercises)
    }

    fun updateRoutine(
        routineId: Long,
        name: String?,
        exercises: List<String>?,
        category: String?,
        scheduledOrCreatedAt: Long
    ) {
        repository.updateRoutine(routineId, name, exercises, category, scheduledOrCreatedAt)
    }

    fun updateRoutineWithConfigs(
        routineId: Long,
        name: String?,
        configs: List<RoutineExerciseConfig>,
        category: String?,
        scheduledOrCreatedAt: Long
    ) {
        repository.updateRoutineWithConfigs(routineId, name, configs, category, scheduledOrCreatedAt)
    }

    fun renameRoutineExercise(routineId: Long, oldName: String, newName: String) {
        repository.renameRoutineExercise(routineId, oldName, newName)
    }

    fun updateWorkoutSessionMetadata(
        sessionId: Long,
        sessionName: String?,
        category: String?,
        startTimestamp: Long
    ) {
        repository.updateWorkoutSessionMetadata(sessionId, sessionName, category, startTimestamp)
    }

    fun loadSessionForEdit(
        sessionId: Long,
        onLoaded: Consumer<PastSessionEditorEngine.LoadedSession?>?
    ) {
        repository.loadSessionForEdit(sessionId, onLoaded)
    }

    fun saveEditedPastSession(
        payload: PastSessionEditorEngine.EditedSessionPayload?,
        onSaved: Consumer<PastSessionEditorEngine.SaveSummary?>?
    ) {
        repository.saveEditedPastSession(payload, onSaved)
    }

    fun discardWorkoutSession(sessionId: Long) {
        repository.discardWorkoutSession(sessionId)
    }
}
