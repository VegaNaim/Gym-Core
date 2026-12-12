package com.gymcore.app.models;

import java.util.ArrayList;
import java.util.List;

public class ExerciseProgress {
    public String exerciseName;
    public String latestDate;
    public String previousDate;

    public List<SetLog> latestSets = new ArrayList<>();
    public List<SetLog> previousSets = new ArrayList<>();
    public List<AnalyticsData.ProgressPoint> history = new ArrayList<>();

    public double latestVolumeKg;
    public double previousVolumeKg;

    public double latestMaxWeightKg;
    public double previousMaxWeightKg;

    public int latestTotalReps;
    public int previousTotalReps;

    public int latestSetCount;
    public int previousSetCount;

    public boolean hasPreviousSession() {
        return !previousSets.isEmpty();
    }

    public boolean beatWeight() {
        return hasPreviousSession() && latestMaxWeightKg > previousMaxWeightKg;
    }

    public boolean beatReps() {
        return hasPreviousSession() && latestTotalReps > previousTotalReps;
    }

    public boolean beatSets() {
        return hasPreviousSession() && latestSetCount > previousSetCount;
    }

    public boolean beatVolume() {
        return hasPreviousSession() && latestVolumeKg > previousVolumeKg;
    }
}