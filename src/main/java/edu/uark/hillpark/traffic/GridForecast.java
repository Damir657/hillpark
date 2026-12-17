package edu.uark.hillpark.traffic;

import java.time.DayOfWeek;
import java.util.Map;

// Claude's assistance: stores a model's predictions for fast lookup
public final class GridForecast implements TrafficForecast {

    private final String name;
    private final Map<String, Integer> pointIndex;
    private final double[][][] ratio; // [point][day 0–6, Monday first][slot 0–47]

    GridForecast(String name, Map<String, Integer> pointIndex, double[][][] ratio) {
        this.name = name;
        this.pointIndex = Map.copyOf(pointIndex);
        this.ratio = ratio;
    }

    @Override
    public String name() {
        return name;
    }

    // Claude's assistance: looks up the stored speed ratio
    @Override
    public double speedRatio(TrafficPoint point, DayOfWeek day, int slot) {
        Integer p = pointIndex.get(point.label());
        if (p == null) return 1.0;
        return ratio[p][day.getValue() - 1][Math.floorMod(slot, 48)];
    }
}
