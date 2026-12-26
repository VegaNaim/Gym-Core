package com.gymcore.app.models

class Routine @JvmOverloads constructor(
    @JvmField var id: Long,
    @JvmField var name: String,
    @JvmField var notes: String,
    category: String? = "",
    @JvmField var scheduledOrCreatedAt: Long = 0L
) {
    @JvmField var category: String = category ?: ""
    @JvmField var exerciseNames: MutableList<String> = ArrayList()
    @JvmField var exerciseConfigs: List<RoutineExerciseConfig> = ArrayList()
}
