package edu.uark.hillpark.traffic;

import java.util.List;

// AS04
public record ModelCheck(TrafficModelChoice model, double mse, double r2, List<Feature> importance) {

    public record Feature(String name, double share) { }

    // Claude's assistance: root mean squared error from the MSE
    public double rmse() {
        return Math.sqrt(mse);
    }
}

