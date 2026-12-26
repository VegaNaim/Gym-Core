package com.gymcore.app.models

class AnalyticsData {
    @JvmField
    val exerciseProgress: MutableList<ExerciseProgress> = ArrayList()

    @JvmField
    val sessionVolumes: MutableList<SessionVolume> = ArrayList()

    class ProgressPoint {
        @JvmField var sessionId: Long = 0L
        @JvmField var timestamp: Long = 0L
        @JvmField var date: String = ""
        @JvmField var maxWeightKg: Double = 0.0
        @JvmField var estimated1RMKg: Double = 0.0
    }

    class SessionVolume {
        @JvmField var sessionId: Long = 0L
        @JvmField var timestamp: Long = 0L
        @JvmField var date: String = ""
        @JvmField var volumeKg: Double = 0.0
    }
}
