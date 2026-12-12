package com.gymcore.app.util;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class PlateCalculator {

    private PlateCalculator() {
    }

    public enum Unit {
        KG("kg", 20.0, 1.25, new double[]{25.0, 20.0, 15.0, 10.0, 5.0, 2.5, 1.25}),
        LB("lb", 45.0, 2.5, new double[]{45.0, 35.0, 25.0, 10.0, 5.0, 2.5});

        private final String label;
        private final double defaultBarWeight;
        private final double smallestPlate;
        private final double[] plates;

        Unit(String label, double defaultBarWeight, double smallestPlate, double[] plates) {
            this.label = label;
            this.defaultBarWeight = defaultBarWeight;
            this.smallestPlate = smallestPlate;
            this.plates = plates;
        }

        public String getLabel() {
            return label;
        }

        public double getDefaultBarWeight() {
            return defaultBarWeight;
        }
    }

    public static final class PlateCount {
        private final double weight;
        private final long count;

        private PlateCount(double weight, long count) {
            this.weight = weight;
            this.count = count;
        }

        public double getWeight() {
            return weight;
        }

        public long getCount() {
            return count;
        }
    }

    public static final class Result {
        private final double targetWeight;
        private final double barWeight;
        private final double achievedWeight;
        private final double residualWeight;
        private final List<PlateCount> platesPerSide;

        private Result(double targetWeight, double barWeight, double achievedWeight,
                       double residualWeight, List<PlateCount> platesPerSide) {
            this.targetWeight = targetWeight;
            this.barWeight = barWeight;
            this.achievedWeight = achievedWeight;
            this.residualWeight = residualWeight;
            this.platesPerSide = Collections.unmodifiableList(platesPerSide);
        }

        public double getTargetWeight() {
            return targetWeight;
        }

        public double getBarWeight() {
            return barWeight;
        }

        public double getAchievedWeight() {
            return achievedWeight;
        }

        /** Positive values are unfillable weight; negative values mean the bar exceeds the target. */
        public double getResidualWeight() {
            return residualWeight;
        }

        public boolean hasResidual() {
            return Math.abs(residualWeight) > 0.000001;
        }

        public List<PlateCount> getPlatesPerSide() {
            return platesPerSide;
        }
    }

    public static Result calculate(double targetWeight, Unit unit) {
        if (unit == null) {
            throw new IllegalArgumentException("Unit is required");
        }
        return calculate(targetWeight, unit.getDefaultBarWeight(), unit);
    }

    public static Result calculate(double targetWeight, double barWeight, Unit unit) {
        if (unit == null) {
            throw new IllegalArgumentException("Unit is required");
        }
        if (!Double.isFinite(targetWeight) || targetWeight < 0.0) {
            throw new IllegalArgumentException("Target weight must be finite and non-negative");
        }
        if (!Double.isFinite(barWeight) || barWeight <= 0.0) {
            throw new IllegalArgumentException("Bar weight must be finite and positive");
        }

        double perSideAvailable = Math.max(0.0, (targetWeight - barWeight) / 2.0);
        long remainingTicks = (long) Math.floor(perSideAvailable / unit.smallestPlate + 0.0000001);
        long loadedTicks = remainingTicks;
        List<PlateCount> platesPerSide = new ArrayList<>();

        for (double plateWeight : unit.plates) {
            long plateTicks = Math.round(plateWeight / unit.smallestPlate);
            long count = remainingTicks / plateTicks;
            if (count > 0) {
                platesPerSide.add(new PlateCount(plateWeight, count));
                remainingTicks %= plateTicks;
            }
        }

        double achievedWeight = barWeight + 2.0 * loadedTicks * unit.smallestPlate;
        double residualWeight = targetWeight - achievedWeight;
        if (Math.abs(residualWeight) <= 0.000001) {
            residualWeight = 0.0;
        }
        return new Result(targetWeight, barWeight, achievedWeight, residualWeight, platesPerSide);
    }
}
