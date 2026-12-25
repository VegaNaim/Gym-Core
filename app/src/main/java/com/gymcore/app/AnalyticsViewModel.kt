package com.gymcore.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.switchMap
import com.gymcore.app.data.local.BodyMeasurementEntity
import com.gymcore.app.data.local.MealLogEntity
import com.gymcore.app.data.local.SetLogEntity
import com.gymcore.app.data.local.WorkoutSessionEntity
import com.gymcore.app.data.repository.GymRepository
import com.gymcore.app.models.AnalyticsData
import com.gymcore.app.util.PastSessionEditorEngine
import java.util.function.Consumer

class AnalyticsViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = GymRepository(application)
    private val period = MutableLiveData("DAY")
    val analyticsData: LiveData<AnalyticsData> = period.switchMap { repository.observeAnalyticsData(it) }
    val bodyMeasurements: LiveData<List<BodyMeasurementEntity>> = repository.observeBodyMeasurements()
    val finishedSessions: LiveData<List<WorkoutSessionEntity>> = repository.observeFinishedSessions()
    val allSetLogs: LiveData<List<SetLogEntity>> = repository.observeAllSetLogs()
    val recentMeals: LiveData<List<MealLogEntity>> =
        repository.observeMealsSince(System.currentTimeMillis() - TWO_WEEKS_MILLIS)

    fun setPeriod(value: String) {
        period.value = value
    }

    fun updateSet(setId: Long, weightKg: Double, reps: Int, setNumber: Int) {
        repository.updateSet(setId, weightKg, reps, setNumber)
    }

    fun deleteSet(setId: Long) {
        repository.deleteSet(setId)
    }

    fun deleteExerciseRecords(exerciseName: String) {
        repository.deleteExerciseRecords(exerciseName)
    }

    fun addBodyMeasurement(input: GymRepository.BodyMeasurementInput) {
        repository.addBodyMeasurement(input)
    }

    fun updateBodyMeasurement(id: Long, input: GymRepository.BodyMeasurementInput) {
        repository.updateBodyMeasurement(id, input)
    }

    fun deleteBodyMeasurement(id: Long) {
        repository.deleteBodyMeasurement(id)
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

    companion object {
        private const val TWO_WEEKS_MILLIS = 15L * 24L * 60L * 60L * 1000L
    }
}
