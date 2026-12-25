package com.gymcore.app.models;

public class PeriodStats {
    public String periodLabel;
    public double totalVolumeKg;
    public int totalSets;
    public int totalSessions;
    public long totalDurationSec;
    public double maxEstimated1RMKg;

    public PeriodStats(String periodLabel, double totalVolumeKg, int totalSets,
                       int totalSessions, long totalDurationSec, double maxEstimated1RMKg) {
        this.periodLabel = periodLabel;
        this.totalVolumeKg = totalVolumeKg;
        this.totalSets = totalSets;
        this.totalSessions = totalSessions;
        this.totalDurationSec = totalDurationSec;
        this.maxEstimated1RMKg = maxEstimated1RMKg;
    }
}