package com.gymcore.app.models;

import java.util.ArrayList;
import java.util.List;

public class AnalyticsData {
    public final List<ExerciseProgress> exerciseProgress = new ArrayList<>();
    public final List<SessionVolume> sessionVolumes = new ArrayList<>();

    public static class ProgressPoint {
        public long sessionId;
        public long timestamp;
        public String date;
        public double maxWeightKg;
        public double estimated1RMKg;
    }

    public static class SessionVolume {
        public long sessionId;
        public long timestamp;
        public String date;
        public double volumeKg;
    }
}
