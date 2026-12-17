package edu.uark.hillpark.traffic;

import java.time.DayOfWeek;

// Claude's assistance: interface all traffic models implement
public interface TrafficForecast {

    String name();

    double speedRatio(TrafficPoint point, DayOfWeek day, int slot);

    // Claude's assistance: speed ratio to seconds of delay
    default double delaySeconds(TrafficPoint point, DayOfWeek day, int slot) {
        double r = Math.max(0.2, Math.min(1.0, speedRatio(point, day, slot)));
        return point.freeFlowSeconds() * (1.0 / r - 1.0);
    }
}

