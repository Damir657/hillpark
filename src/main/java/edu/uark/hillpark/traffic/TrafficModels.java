package edu.uark.hillpark.traffic;

import smile.base.cart.Loss;
import smile.data.DataFrame;
import smile.data.formula.Formula;
import smile.math.MathEx;
import smile.regression.GradientTreeBoost;
import smile.regression.RandomForest;
import smile.validation.metric.MSE;
import smile.validation.metric.R2;
import tech.tablesaw.api.DoubleColumn;
import tech.tablesaw.api.IntColumn;
import tech.tablesaw.api.Table;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// Claude's assistance: trains and compares the three traffic models
final class TrafficModels {

    // AS04
    static final String TARGET = "speed_ratio";
    static final String[] FEATURES = {"lat", "lng", "frc", "free_flow_speed_kmh", "dow", "is_weekday", "hour"};
    // Claude's assistance: 20% test split and a fixed random seed
    static final double TEST_SHARE = 0.2;
    private static final long SEED = 22203;

    // Random forest settings (INEG 22203 style: many deep trees, about p/3 features tried per split)
    // CD05 / AS04
    static final int RF_TREES = 300;
    static final int RF_MAX_DEPTH = 20;
    static final int RF_MAX_NODES = 1000;
    static final int RF_NODE_SIZE = 5;

    // Gradient boosting settings (small trees, each fixing the last one's errors)
    // AS04
    static final int GB_TREES = 300;
    static final int GB_MAX_DEPTH = 20;
    static final int GB_MAX_NODES = 6;
    static final int GB_NODE_SIZE = 5;
    static final double GB_SHRINKAGE = 0.05;
    static final double GB_SUBSAMPLE = 0.7;

    // Claude's assistance: record holding the model results
    record Result(Map<TrafficModelChoice, TrafficForecast> forecasts, List<ModelCheck> checks, TrafficModelChoice best,
                  int trainRows, int testRows, String testFrom) { }

    private TrafficModels() { }

    static Result train(Table log, List<TrafficPoint> points) {
        MathEx.setSeed(SEED);
        int n = log.rowCount();
        int cut = (int) Math.round(n * (1 - TEST_SHARE));
        // Claude's assistance: splits by time, not randomly
        Table train = log.inRange(0, cut);
        Table test = log.inRange(cut, n);
        double[] truth = test.doubleColumn(TARGET).asDoubleArray();

        // ---- 1. held-out check
        List<ModelCheck> checks = new ArrayList<>();
        // Claude's assistance: scores the simple averages model on the test rows
        HalfHourAverages avgTrain = new HalfHourAverages(train);
        double[] avgPred = new double[test.rowCount()];
        for (int i = 0; i < avgPred.length; i++) {
            avgPred[i] = avgTrain.ratio(test.stringColumn("label").get(i), test.intColumn("is_weekday").get(i) == 1, test.intColumn("slot").get(i));
        }
        checks.add(new ModelCheck(TrafficModelChoice.HALF_HOUR_AVERAGES, MSE.of(truth, avgPred), R2.of(truth, avgPred), List.of()));

        // AS04
        DataFrame trainDf = frame(train);
        DataFrame testDf = frame(test);
        RandomForest rf = randomForest(trainDf);
        double[] rfPred = rf.predict(testDf);
        checks.add(new ModelCheck(TrafficModelChoice.RANDOM_FOREST, MSE.of(truth, rfPred), R2.of(truth, rfPred), importance(rf.importance())));
        GradientTreeBoost gb = gradientBoosting(trainDf);
        double[] gbPred = gb.predict(testDf);
        checks.add(new ModelCheck(TrafficModelChoice.GRADIENT_BOOSTING, MSE.of(truth, gbPred), R2.of(truth, gbPred), importance(gb.importance())));

        // Claude's assistance: the model with the lowest test MSE wins
        TrafficModelChoice best = checks.stream().min(Comparator.comparingDouble(ModelCheck::mse)).orElseThrow().model();

        // ---- 2. final forecasts, trained on the whole log
        // Claude's assistance: retrains on all data and precomputes predictions
        Map<String, Integer> index = new HashMap<>();
        for (int i = 0; i < points.size(); i++) index.put(points.get(i).label(), i);
        Table grid = grid(points);
        DataFrame gridDf = grid.smile().toDataFrame();
        DataFrame allDf = frame(log);

        Map<TrafficModelChoice, TrafficForecast> forecasts = new EnumMap<>(TrafficModelChoice.class);
        forecasts.put(TrafficModelChoice.HALF_HOUR_AVERAGES, new HalfHourAverages(log));
        forecasts.put(TrafficModelChoice.RANDOM_FOREST, new GridForecast(TrafficModelChoice.RANDOM_FOREST.toString(), index,
                reshape(randomForest(allDf).predict(gridDf), points.size())));
        forecasts.put(TrafficModelChoice.GRADIENT_BOOSTING, new GridForecast(TrafficModelChoice.GRADIENT_BOOSTING.toString(), index,
                reshape(gradientBoosting(allDf).predict(gridDf), points.size())));
        forecasts.put(TrafficModelChoice.BEST, forecasts.get(best));

        // Claude's assistance: when the test period starts, for display
        String testFrom = test.rowCount() == 0 ? "" : test.stringColumn("timestamp_local").get(0).substring(0, 16).replace('T', ' ');
        return new Result(forecasts, List.copyOf(checks), best, train.rowCount(), test.rowCount(), testFrom);
    }

    // CD05 / AS04
    static RandomForest randomForest(DataFrame df) {
        int mtry = Math.max(1, FEATURES.length / 3);
        return RandomForest.fit(Formula.lhs(TARGET), df, RF_TREES, mtry, RF_MAX_DEPTH, RF_MAX_NODES, RF_NODE_SIZE, 1.0);
    }

    // AS04
    static GradientTreeBoost gradientBoosting(DataFrame df) {
        return GradientTreeBoost.fit(Formula.lhs(TARGET), df, Loss.ls(), GB_TREES, GB_MAX_DEPTH, GB_MAX_NODES, GB_NODE_SIZE,
                GB_SHRINKAGE, GB_SUBSAMPLE);
    }

    // CD05 / AS04
    static DataFrame frame(Table t) {
        String[] cols = new String[FEATURES.length + 1];
        System.arraycopy(FEATURES, 0, cols, 0, FEATURES.length);
        cols[FEATURES.length] = TARGET;
        return t.selectColumns(cols).smile().toDataFrame();
    }

    // Claude's assistance: table of every point, day and half hour
    static Table grid(List<TrafficPoint> points) {
        DoubleColumn lat = DoubleColumn.create("lat"), lng = DoubleColumn.create("lng");
        IntColumn frc = IntColumn.create("frc");
        DoubleColumn freeFlow = DoubleColumn.create("free_flow_speed_kmh");
        IntColumn dow = IntColumn.create("dow"), weekday = IntColumn.create("is_weekday");
        DoubleColumn hour = DoubleColumn.create("hour");
        for (TrafficPoint p : points) {
            for (int d = 1; d <= 7; d++) {
                for (int s = 0; s < 48; s++) {
                    lat.append(p.location().lat());
                    lng.append(p.location().lng());
                    frc.append(p.frc());
                    freeFlow.append(p.freeFlowKmh());
                    dow.append(d);
                    weekday.append(d <= 5 ? 1 : 0);
                    hour.append(s / 2.0 + 0.25); // the middle of the half hour
                }
            }
        }
        // Smile binds the whole formula, response included, so the grid carries a placeholder target
        // Claude's assistance: zero column so Smile's formula finds the target name
        DoubleColumn placeholder = DoubleColumn.create(TARGET, new double[lat.size()]);
        return Table.create("grid", lat, lng, frc, freeFlow, dow, weekday, hour, placeholder);
    }

    // Claude's assistance: reshapes predictions into a 3D array
    private static double[][][] reshape(double[] flat, int nPoints) {
        double[][][] out = new double[nPoints][7][48];
        int i = 0;
        for (int p = 0; p < nPoints; p++) {
            for (int d = 0; d < 7; d++) {
                for (int s = 0; s < 48; s++) out[p][d][s] = Math.max(0.05, Math.min(1.0, flat[i++]));
            }
        }
        return out;
    }

    // CD05 / AS04; Claude's assistance: scales to shares of 1 and sorts high to low
    private static List<ModelCheck.Feature> importance(double[] raw) {
        double total = 0;
        for (double v : raw) total += Math.max(0, v);
        List<ModelCheck.Feature> out = new ArrayList<>();
        for (int i = 0; i < raw.length && i < FEATURES.length; i++) {
            out.add(new ModelCheck.Feature(FEATURES[i], total > 0 ? Math.max(0, raw[i]) / total : 0));
        }
        out.sort(Comparator.comparingDouble(ModelCheck.Feature::share).reversed());
        return List.copyOf(out);
    }
}
