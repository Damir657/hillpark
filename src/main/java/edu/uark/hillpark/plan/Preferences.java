package edu.uark.hillpark.plan;

import edu.uark.hillpark.drive.Origin;
import edu.uark.hillpark.traffic.TrafficModelChoice;

// Claude's assistance: record holding the user's search settings
public record Preferences(Priority priority, int arriveEarlyMin, Pace pace, Origin origin, boolean avoidFull,
                          TrafficModelChoice trafficModel) {

    // Claude's assistance: fills in defaults for missing choices
    public Preferences {
        if (origin == null) origin = Origin.NOT_SURE;
        if (trafficModel == null) trafficModel = TrafficModelChoice.BEST;
    }

    // Claude's assistance: the app's starting settings
    public static Preferences defaults() {
        return new Preferences(Priority.BALANCED, 10, Pace.AVERAGE, Origin.NOT_SURE, true, TrafficModelChoice.BEST);
    }

    // Claude's assistance: copies with one setting changed
    public Preferences withOrigin(Origin o) {
        return new Preferences(priority, arriveEarlyMin, pace, o, avoidFull, trafficModel);
    }

    public Preferences withAvoidFull(boolean on) {
        return new Preferences(priority, arriveEarlyMin, pace, origin, on, trafficModel);
    }

    public Preferences withPriority(Priority p) {
        return new Preferences(p, arriveEarlyMin, pace, origin, avoidFull, trafficModel);
    }

    public Preferences withTrafficModel(TrafficModelChoice m) {
        return new Preferences(priority, arriveEarlyMin, pace, origin, avoidFull, m);
    }

    // Claude's assistance: enum of priorities with traffic weights
    public enum Priority {
        SHORTEST_WALK("Shortest walk", 0.25),
        BALANCED("Balanced", 1.0),
        AVOID_TRAFFIC("Avoid traffic", 3.0);

        private final String label;
        private final double trafficWeight;

        Priority(String label, double trafficWeight) {
            this.label = label;
            this.trafficWeight = trafficWeight;
        }

        public double trafficWeight() { return trafficWeight; }

        @Override
        public String toString() { return label; }
    }

    // Claude's assistance: enum of walking speeds in meters per minute
    public enum Pace {
        RELAXED("Relaxed", 65),
        AVERAGE("Average", 80),
        BRISK("Brisk", 95);

        private final String label;
        private final double metersPerMinute;

        Pace(String label, double metersPerMinute) {
            this.label = label;
            this.metersPerMinute = metersPerMinute;
        }

        public double metersPerMinute() { return metersPerMinute; }

        @Override
        public String toString() { return label; }
    }
}
