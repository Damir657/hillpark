package edu.uark.hillpark.occupancy;

import edu.uark.hillpark.data.GeoPoint;
import edu.uark.hillpark.occupancy.ParkingExcelReader.HourlyCount;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import tech.tablesaw.api.DateColumn;
import tech.tablesaw.api.DoubleColumn;
import tech.tablesaw.api.IntColumn;
import tech.tablesaw.api.Row;
import tech.tablesaw.api.StringColumn;
import tech.tablesaw.api.Table;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

import static tech.tablesaw.aggregate.AggregateFunctions.mean;

// Claude's assistance: Spring service for average lot occupancy
@Service
public class ObservedOccupancy {

    // Claude's assistance: logger for a startup message in the console
    private static final Logger log = LoggerFactory.getLogger(ObservedOccupancy.class);

    static final String RESOURCE = "data/Parking_Data_for_INEG_Optimization.xlsx";

    // Claude's assistance: days left out of the averages
    public static final Set<LocalDate> HOLIDAYS = Set.of(
            LocalDate.of(2026, 9, 7), LocalDate.of(2026, 10, 19), LocalDate.of(2026, 10, 20));

    // Claude's assistance: lots to skip and minimum lot size
    public static final Set<String> TRANSACTION_ONLY_LOTS = Set.of("215", "320", "500");

    public static final int MIN_MONITORED_SPACES = 8;

    private static final int HOURS = ParkingExcelReader.HOURS.size();

    // Claude's assistance: record for a counted lot
    public record CountedLot(String id, String workbookName, int inventory, GeoPoint location) { }

    // Claude's assistance: each lot's average use as a [weekday][hour] grid
    private final Map<String, double[][]> byLot = new HashMap<>();
    private final Map<String, CountedLot> lots = new LinkedHashMap<>();
    private final LocalDate firstDate, lastDate;
    private final int days;

    // Claude's assistance: loads the workbook, then builds everything
    public ObservedOccupancy() {
        this(load());
    }

    ObservedOccupancy(List<HourlyCount> counts) {
        // Claude's assistance: filters out holidays, weekends and tiny lots
        Table t = toTable(counts.stream()
                .filter(c -> !HOLIDAYS.contains(c.date()) && !TRANSACTION_ONLY_LOTS.contains(c.lot()))
                .filter(c -> c.inventory() >= MIN_MONITORED_SPACES)
                .filter(c -> c.date().getDayOfWeek().getValue() <= 5)
                .toList());

        // Claude's assistance: remembers each counted lot once, in workbook order
        counts.stream()
                .filter(c -> !TRANSACTION_ONLY_LOTS.contains(c.lot()) && c.inventory() >= MIN_MONITORED_SPACES)
                .forEach(c -> lots.putIfAbsent(lotId(c.lot()),
                        new CountedLot(lotId(c.lot()), c.lot(), c.inventory(), new GeoPoint(c.lat(), c.lng()))));

        // CD03 / AS07
        Table means = t.summarize("util", mean).by("lot_id", "dow", "hour");
        for (Row r : means) {
            double[][] grid = byLot.computeIfAbsent(r.getString("lot_id"), k -> emptyGrid());
            grid[r.getInt("dow")][r.getInt("hour")] = r.getDouble("Mean [util]");
        }

        // Claude's assistance: first and last date counted and how many days
        DateColumn dates = t.dateColumn("date");
        firstDate = dates.isEmpty() ? null : dates.min();
        lastDate = dates.isEmpty() ? null : dates.max();
        days = dates.isEmpty() ? 0 : dates.unique().size();
        log.info("Observed occupancy: {} lots, {} weekdays of counts ({} to {})", byLot.size(), days, firstDate, lastDate);
    }

    // Claude's assistance: reads the parking workbook from the resources folder
    private static List<HourlyCount> load() {
        try (InputStream in = new ClassPathResource(RESOURCE).getInputStream()) {
            return ParkingExcelReader.readHourly(in);
        } catch (IOException e) {
            throw new UncheckedIOException("Couldn't read " + RESOURCE, e);
        }
    }

    // Claude's assistance: puts the counts into a Tablesaw table
    static Table toTable(List<HourlyCount> counts) {
        StringColumn lot = StringColumn.create("lot_id");
        DateColumn date = DateColumn.create("date");
        IntColumn dow = IntColumn.create("dow");
        IntColumn hour = IntColumn.create("hour");
        DoubleColumn util = DoubleColumn.create("util");
        for (HourlyCount c : counts) {
            lot.append(lotId(c.lot()));
            date.append(c.date());
            dow.append(c.date().getDayOfWeek().getValue());
            hour.append(c.hourIndex());
            util.append(Math.min(1.0, (double) c.occupied() / c.inventory()));
        }
        return Table.create("hourly", lot, date, dow, hour, util);
    }

    // Claude's assistance: turns the workbook's lot name into HillPark's lot id
    public static String lotId(String workbookName) {
        String name = workbookName.trim().toUpperCase();
        if (name.startsWith("SDPG")) return "LSDPG";
        return "L" + name.replace(" ", "");
    }

    // Claude's assistance: share in use at a given time
    public Optional<Double> share(String lotId, DayOfWeek day, LocalTime time) {
        double[][] grid = byLot.get(lotId);
        if (grid == null || day.getValue() > 5) return Optional.empty();
        double h = time.getHour() + time.getMinute() / 60.0;
        if (h < ParkingExcelReader.FIRST_HOUR || h > ParkingExcelReader.FIRST_HOUR + HOURS) return Optional.empty();

        // hour i is centred on 7:30 + i; clamp to the first and last hour at the edges
        double x = Math.max(0, Math.min(HOURS - 1, h - ParkingExcelReader.FIRST_HOUR - 0.5));
        int lo = (int) Math.floor(x), hi = Math.min(HOURS - 1, lo + 1);
        double frac = x - lo;
        double a = valueAt(grid, day.getValue(), lo), b = valueAt(grid, day.getValue(), hi);
        if (Double.isNaN(a) && Double.isNaN(b)) return Optional.empty();
        if (Double.isNaN(a)) return Optional.of(b);
        if (Double.isNaN(b)) return Optional.of(a);
        return Optional.of(a * (1 - frac) + b * frac);
    }

    // Claude's assistance: average for one weekday or all weekdays
    public double meanShare(String lotId, DayOfWeek day, int hourIndex) {
        double[][] grid = byLot.get(lotId);
        if (grid == null) return Double.NaN;
        if (day != null) return valueAt(grid, day.getValue(), hourIndex);
        double sum = 0;
        int n = 0;
        for (int d = 1; d <= 5; d++) {
            double v = valueAt(grid, d, hourIndex);
            if (!Double.isNaN(v)) {
                sum += v;
                n++;
            }
        }
        return n == 0 ? Double.NaN : sum / n;
    }

    public Collection<CountedLot> countedLots() {
        return lots.values();
    }

    // Claude's assistance: falls back to the all-weekday average
    private static double valueAt(double[][] grid, int dow, int hour) {
        if (!Double.isNaN(grid[dow][hour])) return grid[dow][hour];
        double sum = 0;
        int n = 0;
        for (int d = 1; d <= 5; d++) {
            if (!Double.isNaN(grid[d][hour])) {
                sum += grid[d][hour];
                n++;
            }
        }
        return n == 0 ? Double.NaN : sum / n;
    }

    // Claude's assistance: a weekday-by-hour grid filled with NaN (no data)
    private static double[][] emptyGrid() {
        double[][] g = new double[6][HOURS];
        for (double[] row : g) java.util.Arrays.fill(row, Double.NaN);
        return g;
    }

    // Claude's assistance: getters for the counted lots and the date range
    public Set<String> lotIds() {
        return new TreeSet<>(byLot.keySet());
    }

    public Optional<LocalDate> firstDate() { return Optional.ofNullable(firstDate); }

    public Optional<LocalDate> lastDate() { return Optional.ofNullable(lastDate); }

    public int days() { return days; }
}
