package edu.uark.hillpark.traffic;

// Claude's assistance: enum of the traffic model choices
public enum TrafficModelChoice {
    BEST("Best tested"),
    GRADIENT_BOOSTING("Gradient boosting (Smile)"),
    RANDOM_FOREST("Random forest (Smile)"),
    HALF_HOUR_AVERAGES("Half-hour averages (Tablesaw)");

    private final String label;

    TrafficModelChoice(String label) {
        this.label = label;
    }

    // CD01
    @Override
    public String toString() {
        return label;
    }
}
