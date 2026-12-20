package com.gymcore.app.models;

import java.util.ArrayList;
import java.util.List;

public class Routine {
    public long id;
    public String name;
    public String notes;
    public String category;
    public long scheduledOrCreatedAt;
    public List<String> exerciseNames = new ArrayList<>();
    public List<RoutineExerciseConfig> exerciseConfigs = new ArrayList<>();

    public Routine(long id, String name, String notes) {
        this(id, name, notes, "", 0L);
    }

    public Routine(long id, String name, String notes, String category, long scheduledOrCreatedAt) {
        this.id = id;
        this.name = name;
        this.notes = notes;
        this.category = category == null ? "" : category;
        this.scheduledOrCreatedAt = scheduledOrCreatedAt;
    }
}