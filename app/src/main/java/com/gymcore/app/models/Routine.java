package com.gymcore.app.models;

import java.util.ArrayList;
import java.util.List;

public class Routine {
    public long id;
    public String name;
    public String notes;
    public List<String> exerciseNames = new ArrayList<>();

    public Routine(long id, String name, String notes) {
        this.id = id;
        this.name = name;
        this.notes = notes;
    }
}