package com.gymcore.app.models

class ExerciseProgress {
    @JvmField var exerciseName: String = ""
    @JvmField var latestDate: String = ""
    @JvmField var previousDate: String = ""

    @JvmField var latestSets: List<SetLog> = ArrayList()
    @JvmField var previousSets: List<SetLog> = ArrayList()
    @JvmField var history: MutableList<AnalyticsData.ProgressPoint> = ArrayList()

    @JvmField var latestVolumeKg: Double = 0.0
    @JvmField var previousVolumeKg: Double = 0.0

    @JvmField var latestMaxWeightKg: Double = 0.0
    @JvmField var previousMaxWeightKg: Double = 0.0

    @JvmField var latestTotalReps: Int = 0
    @JvmField var previousTotalReps: Int = 0

    @JvmField var latestSetCount: Int = 0
    @JvmField var previousSetCount: Int = 0

    fun hasPreviousSession(): Boolean = previousSets.isNotEmpty()
    fun beatWeight(): Boolean = hasPreviousSession() && latestMaxWeightKg > previousMaxWeightKg
    fun beatReps(): Boolean = hasPreviousSession() && latestTotalReps > previousTotalReps
    fun beatSets(): Boolean = hasPreviousSession() && latestSetCount > previousSetCount
    fun beatVolume(): Boolean = hasPreviousSession() && latestVolumeKg > previousVolumeKg
}
