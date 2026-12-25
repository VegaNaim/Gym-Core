package com.gymcore.app.models;

public class SetLog {
    public long id;
    public long sessionId;
    public String exerciseName;
    public int setNumber;
    public double weightKg;
    public int reps;
    public boolean isCompleted;

    public SetLog(long id, long sessionId, String exerciseName, int setNumber,
                  double weightKg, int reps, boolean isCompleted) {
        this.id = id;
        this.sessionId = sessionId;
        this.exerciseName = exerciseName;
        this.setNumber = setNumber;
        this.weightKg = weightKg;
        this.reps = reps;
        this.isCompleted = isCompleted;
    }
}