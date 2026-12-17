package edu.uark.hillpark.traffic;

import edu.uark.hillpark.data.GeoPoint;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import tech.tablesaw.api.ColumnType;
import tech.tablesaw.api.DoubleColumn;
import tech.tablesaw.api.IntColumn;
import tech.tablesaw.api.Row;
import tech.tablesaw.api.StringColumn;
import tech.tablesaw.api.Table;
import tech.tablesaw.io.csv.CsvReadOptions;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// Claude's assistance: Spring service for traffic data and models
@Service
public class TrafficProfile {

    private static final List<String> DAYS = List.of("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun");

    private final List<TrafficPoint> points = new ArrayList<>();
    private final int rowsUsed;
    private final String firstReading;
    private final String lastReading;
    private final TrafficModels.Result models;

    // Claude's assistance: loads the traffic log and trains the models
    public TrafficProfile() {
        try (InputStream in = new ClassPathResource("data/tomtom_flow.csv").getInputStream()) {
            // AS03 / AS04 / AS07
            Table raw = Table.read().usingOptions(CsvReadOptions.builder(in).tableName("tomtom")
                    .columnTypes(this::columnType).missingValueIndicator("").build());

            // keep good readings only, oldest first
            // CE01 / AS03; Claude's assistance: sortAscendingOn keeps rows in time order
            Table t = raw.where(raw.stringColumn("error").isMissing()
                            .and(raw.stringColumn("road_closure").isEqualTo("False"))
                            .and(raw.doubleColumn("speed_ratio").isNotMissing()))
                    .sortAscendingOn("timestamp_local");

            // derive the model inputs
            // CD03; Claude's assistance: half hour, weekday and hour taken from each timestamp
            StringColumn local = t.stringColumn("timestamp_local");
            IntColumn slot = IntColumn.create("slot");
            IntColumn dow = IntColumn.create("dow");
            IntColumn weekday = IntColumn.create("is_weekday");
            DoubleColumn hour = DoubleColumn.create("hour");
            IntColumn frc = IntColumn.create("frc");
            for (int i = 0; i < t.rowCount(); i++) {
                String ts = local.get(i);
                int h = Integer.parseInt(ts.substring(11, 13));
                int m = Integer.parseInt(ts.substring(14, 16));
                slot.append(h * 2 + (m >= 30 ? 1 : 0));
                hour.append(h + m / 60.0);
                int d = DAYS.indexOf(t.stringColumn("weekday").get(i)) + 1;
                dow.append(d);
                weekday.append(d >= 1 && d <= 5 ? 1 : 0);
                frc.append(parseFrc(t.stringColumn("frc").get(i)));
            }
            t.removeColumns("frc");
            t.addColumns(slot, dow, weekday, hour, frc);
            rowsUsed = t.rowCount();
            firstReading = rowsUsed == 0 ? "" : local.get(0);
            lastReading = rowsUsed == 0 ? "" : local.get(rowsUsed - 1);

            // one entry per road point: where it is, its road class, and its typical free-flow speed and time
            // Claude's assistance: one TrafficPoint per road point
            Map<String, List<Row>> byLabel = new LinkedHashMap<>();
            for (int i = 0; i < t.rowCount(); i++) { Row r = t.row(i); byLabel.computeIfAbsent(r.getString("label"), k -> new ArrayList<>()).add(r); }
            byLabel.forEach((label, rows) -> {
                Row first = rows.get(0);
                points.add(new TrafficPoint(label, new GeoPoint(first.getDouble("lat"), first.getDouble("lng")), first.getInt("frc"),
                        median(rows, "free_flow_speed_kmh"), median(rows, "free_flow_travel_time_s")));
            });

            models = TrafficModels.train(t, points);
        } catch (IOException e) {
            throw new UncheckedIOException("Couldn't load the traffic log", e);
        }
    }

    // AS04; Claude's assistance: tells Tablesaw which columns are numbers
    private ColumnType columnType(String column) {
        return switch (column) {
            case "lat", "lng", "current_speed_kmh", "free_flow_speed_kmh", "current_travel_time_s",
                 "free_flow_travel_time_s", "speed_ratio", "confidence" -> ColumnType.DOUBLE;
            default -> ColumnType.STRING;
        };
    }

    // AS06; Claude's assistance: road class number, 6 if unreadable
    private static int parseFrc(String s) {
        try {
            return Integer.parseInt(s.replaceAll("\\D", ""));
        } catch (NumberFormatException e) {
            return 6;
        }
    }

    // Claude's assistance: median of a column for a list of rows
    private static double median(List<Row> rows, String column) {
        double[] v = rows.stream().mapToDouble(r -> r.getDouble(column)).filter(Double::isFinite).sorted().toArray();
        return v.length == 0 ? 0 : v[v.length / 2];
    }

    // Claude's assistance: getters for points and model results
    public List<TrafficPoint> points() {
        return List.copyOf(points);
    }

    public TrafficPoint nearest(GeoPoint p) {
        return points.stream().min(Comparator.comparingDouble(tp -> tp.location().metersTo(p))).orElseThrow();
    }

    // Claude's assistance: clock time to a half-hour slot (0-47)
    public static int slotOf(LocalTime time) {
        return time.getHour() * 2 + (time.getMinute() >= 30 ? 1 : 0);
    }

    public TrafficForecast forecast(TrafficModelChoice choice) {
        return models.forecasts().get(choice == null ? TrafficModelChoice.BEST : choice);
    }

    public TrafficModelChoice best() {
        return models.best();
    }

    public List<ModelCheck> checks() {
        return models.checks();
    }

    public int trainRows() {
        return models.trainRows();
    }

    public int testRows() {
        return models.testRows();
    }

    public String testFrom() {
        return models.testFrom();
    }

    public int rowsUsed() {
        return rowsUsed;
    }

    // Claude's assistance: the first and last reading as readable text
    public String coverage() {
        if (firstReading.isEmpty()) return "no readings";
        return firstReading.substring(0, 16).replace('T', ' ') + " to " + lastReading.substring(0, 16).replace('T', ' ');
    }

    // CD01
    @Override
    public String toString() {
        return "TrafficProfile" + Arrays.toString(models.checks().toArray());
    }
}
