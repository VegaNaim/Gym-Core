package com.gymcore.app.models

class PeriodStats(
    @JvmField var periodLabel: String,
    @JvmField var totalVolumeKg: Double,
    @JvmField var totalSets: Int,
    @JvmField var totalSessions: Int,
    @JvmField var totalDurationSec: Long,
    @JvmField var maxEstimated1RMKg: Double
)
