package com.gymcore.app.models

class SetLog(
    @JvmField var id: Long,
    @JvmField var sessionId: Long,
    @JvmField var exerciseName: String,
    @JvmField var setNumber: Int,
    @JvmField var weightKg: Double,
    @JvmField var reps: Int,
    @JvmField var isCompleted: Boolean
)
