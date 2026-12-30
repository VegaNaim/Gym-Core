package com.gymcore.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import com.gymcore.app.data.local.SetLogEntity
import com.gymcore.app.data.repository.GymRepository
import com.gymcore.app.data.repository.GymRepository.LoggedSetResult
import com.gymcore.app.models.RoutineExerciseConfig
import com.gymcore.app.models.SetLog
import java.util.function.Consumer

class WorkoutViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = GymRepository(application)

    fun observeSessionSets(sessionId: Long): LiveData<List<SetLogEntity>> =
        repository.observeSessionSets(sessionId)

    fun observePreviousSessionSets(
        exerciseName: String,
        sessionId: Long,
        exerciseId: Long = 0L
    ): LiveData<List<SetLog>> =
        repository.observePreviousSessionSets(exerciseName, sessionId, exerciseId)

    fun startWorkoutSession(routineId: Long?, sessionName: String?, onStarted: Consumer<Long>) {
        repository.startWorkoutSession(routineId, sessionName, onStarted)
    }

    fun startWorkoutSession(
        routineId: Long?,
        sessionName: String?,
        category: String?,
        startTimestamp: Long,
        onStarted: Consumer<Long>
    ) {
        repository.startWorkoutSession(routineId, sessionName, category, startTimestamp, onStarted)
    }

    fun loadWorkoutSessionWithSets(
        sessionId: Long,
        callback: Consumer<GymRepository.ActiveSessionSnapshot?>
    ) {
        repository.loadWorkoutSessionWithSets(sessionId, callback)
    }

    fun findActiveUnfinishedSession(
        expectedRoutineId: Long?,
        allowAnyRoutine: Boolean,
        callback: Consumer<GymRepository.ActiveSessionSnapshot?>
    ) {
        repository.findActiveUnfinishedSession(expectedRoutineId, allowAnyRoutine, callback)
    }

    fun discardWorkoutSession(sessionId: Long) {
        repository.discardWorkoutSession(sessionId)
    }

    fun finishWorkoutSession(sessionId: Long, durationSeconds: Long) {
        repository.finishWorkoutSession(sessionId, durationSeconds)
    }

    fun logSet(
        sessionId: Long,
        exerciseName: String,
        setNumber: Int,
        weightKg: Double,
        reps: Int,
        setType: String?,
        exerciseId: Long = 0L,
        onLogged: Consumer<LoggedSetResult>
    ) {
        repository.logSet(sessionId, exerciseName, setNumber, weightKg, reps, setType, onLogged, exerciseId)
    }

    fun updateSet(setId: Long, weightKg: Double, reps: Int, setNumber: Int) {
        repository.updateSet(setId, weightKg, reps, setNumber)
    }

    fun updateSetWithNotes(setId: Long, weightKg: Double, reps: Int, setNumber: Int, notes: String?) {
        repository.updateSetWithNotes(setId, weightKg, reps, setNumber, notes)
    }

    fun updateSetType(setId: Long, setType: String?) {
        repository.updateSetType(setId, setType)
    }

    fun deleteSet(setId: Long) {
        repository.deleteSet(setId)
    }

    fun updateRoutineName(routineId: Long, name: String) {
        repository.updateRoutineName(routineId, name)
    }

    fun updateRoutineExercises(routineId: Long, exercises: List<String>?) {
        repository.updateRoutineExercises(routineId, exercises)
    }

    fun updateRoutineExerciseConfigs(routineId: Long, configs: List<RoutineExerciseConfig>) {
        repository.updateRoutineExerciseConfigs(routineId, configs)
    }

    fun renameRoutineExercise(routineId: Long, oldName: String, newName: String) {
        repository.renameRoutineExercise(routineId, oldName, newName)
    }

    fun renameSessionExercise(
        sessionId: Long,
        oldName: String,
        newName: String,
        newExerciseId: Long = 0L
    ) {
        repository.renameSessionExercise(sessionId, oldName, newName, newExerciseId)
    }

    fun updateWorkoutSessionName(sessionId: Long, name: String?) {
        repository.updateWorkoutSessionName(sessionId, name)
    }

    fun updateWorkoutSessionMetadata(
        sessionId: Long,
        sessionName: String?,
        category: String?,
        startTimestamp: Long
    ) {
        repository.updateWorkoutSessionMetadata(sessionId, sessionName, category, startTimestamp)
    }
}
