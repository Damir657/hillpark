package edu.uark.hillpark.traffic;

import tech.tablesaw.aggregate.AggregateFunctions;
import tech.tablesaw.api.Row;
import tech.tablesaw.api.Table;

import java.time.DayOfWeek;
import java.util.HashMap;
import java.util.Map;

// Claude's assistance: traffic model using half-hour averages
public final class HalfHourAverages implements TrafficForecast {

    // Claude's assistance: records used as map keys
    private record Key(String label, boolean weekday, int slot) { }

    private record Overall(String label, boolean weekday) { }

    private final Map<Key, Double> bySlot = new HashMap<>();
    private final Map<Overall, Double> overall = new HashMap<>();

    // CD03 / AS07
    public HalfHourAverages(Table log) {
        for (Row r : log.summarize("speed_ratio", AggregateFunctions.mean).by("label", "is_weekday", "slot")) {
            bySlot.put(new Key(r.getString("label"), r.getInt("is_weekday") == 1, r.getInt("slot")), r.getDouble("Mean [speed_ratio]"));
        }
        for (Row r : log.summarize("speed_ratio", AggregateFunctions.mean).by("label", "is_weekday")) {
            overall.put(new Overall(r.getString("label"), r.getInt("is_weekday") == 1), r.getDouble("Mean [speed_ratio]"));
        }
    }

    // Claude's assistance: model name and speed ratio lookup
    @Override
    public String name() {
        return TrafficModelChoice.HALF_HOUR_AVERAGES.toString();
    }

    @Override
    public double speedRatio(TrafficPoint point, DayOfWeek day, int slot) {
        return ratio(point.label(), day.getValue() <= 5, slot);
    }

    // Claude's assistance: nearest half hour with data, else overall average
    double ratio(String label, boolean weekday, int slot) {
        for (int d = 0; d <= 2; d++) {
            for (int s : new int[]{slot - d, slot + d}) {
                Double v = bySlot.get(new Key(label, weekday, Math.floorMod(s, 48)));
                if (v != null) return v;
            }
        }
        return overall.getOrDefault(new Overall(label, weekday), 1.0);
    }
}
