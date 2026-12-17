package edu.uark.hillpark.transit;

import edu.uark.hillpark.data.Csv;
import edu.uark.hillpark.data.GeoPoint;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

// Claude's assistance: Spring service for the bus schedule
@Service
public class TransitFeed {

    // Claude's assistance: sample week for which buses run
    public static final LocalDate REFERENCE_MONDAY = LocalDate.of(2026, 10, 5);
    private static final DateTimeFormatter GTFS_DATE = DateTimeFormatter.BASIC_ISO_DATE;

    private final List<Stop> stops;
    private final Map<String, Shape> shapes = new HashMap<>();
    // Claude's assistance: bus trips for each weekday
    private final Map<DayOfWeek, List<Trip>> byDay = new EnumMap<>(DayOfWeek.class);

    // Claude's assistance: record for a route's drawn path and distance along it
    private record Shape(double[] lat, double[] lng, double[] dist) { }
    private final String feedRange;

    // Claude's assistance: loads the bus schedule (GTFS) files
    public TransitFeed() {
        this("data/gtfs/");
    }

    TransitFeed(String folder) {
        try {
            // stops
            List<Stop> s = new ArrayList<>();
            Map<String, Integer> stopIndex = new HashMap<>();
            for (Map<String, String> r : Csv.read(folder + "stops.txt")) {
                if (r.get("stop_lat").isEmpty()) continue;
                stopIndex.put(r.get("stop_id"), s.size());
                s.add(new Stop(s.size(), r.get("stop_id"), r.get("stop_name"),
                        new GeoPoint(Double.parseDouble(r.get("stop_lat")), Double.parseDouble(r.get("stop_lon")))));
            }
            this.stops = List.copyOf(s);

            // routes
            Map<String, String[]> routes = new HashMap<>();
            for (Map<String, String> r : Csv.read(folder + "routes.txt")) {
                String name = r.getOrDefault("route_short_name", "").isEmpty() ? r.get("route_long_name") : r.get("route_short_name");
                routes.put(r.get("route_id"), new String[]{name.trim(), r.getOrDefault("route_color", "")});
            }

            // route lines (optional in GTFS; used only for drawing)
            loadShapes(folder + "shapes.txt");

            // service calendar → which services run on each day of the reference week
            Map<DayOfWeek, Set<String>> services = activeServices(Csv.read(folder + "calendar.txt"), Csv.read(folder + "calendar_dates.txt"));

            // stop times grouped by trip
            Map<String, List<Map<String, String>>> times = new HashMap<>();
            for (Map<String, String> r : Csv.read(folder + "stop_times.txt")) {
                times.computeIfAbsent(r.get("trip_id"), k -> new ArrayList<>()).add(r);
            }

            for (DayOfWeek d : DayOfWeek.values()) byDay.put(d, new ArrayList<>());
            for (Map<String, String> t : Csv.read(folder + "trips.txt")) {
                List<Map<String, String>> rows = times.get(t.get("trip_id"));
                String[] route = routes.get(t.get("route_id"));
                if (rows == null || rows.size() < 2 || route == null) continue;
                Trip trip = buildTrip(t, route, rows, stopIndex);
                if (trip == null) continue;
                for (DayOfWeek d : DayOfWeek.values()) {
                    if (services.get(d).contains(t.get("service_id"))) byDay.get(d).add(trip);
                }
            }
            // Claude's assistance: sorts each day's trips by start time
            byDay.replaceAll((d, list) -> {
                list.sort(Comparator.comparingInt(tr -> tr.time(0)));
                return List.copyOf(list);
            });

            List<Map<String, String>> info = Csv.read(folder + "feed_info.txt");
            this.feedRange = info.isEmpty() ? "" : pretty(info.get(0).get("feed_start_date")) + " to " + pretty(info.get(0).get("feed_end_date"));
        } catch (IOException e) {
            throw new UncheckedIOException("Couldn't load the transit feed", e);
        }
    }

    // Claude's assistance: getters for the stops and a day's trips
    public List<Stop> stops() {
        return stops;
    }

    public List<Trip> tripsOn(DayOfWeek day) {
        return byDay.get(day);
    }

    // Claude's assistance: the sample week's date for a weekday
    public static LocalDate referenceDate(DayOfWeek day) {
        return REFERENCE_MONDAY.plusDays(day.getValue() - 1L);
    }

    // Claude's assistance: stops within a distance, closest first
    public List<Stop> stopsNear(GeoPoint p, double meters) {
        return stops.stream().filter(s -> s.location().metersTo(p) <= meters)
                .sorted(Comparator.comparingDouble(s -> s.location().metersTo(p))).toList();
    }

    // Claude's assistance: bus path between two stops
    public List<GeoPoint> path(Trip t, int from, int to) {
        List<GeoPoint> out = new ArrayList<>();
        out.add(stops.get(t.stop(from)).location());
        Shape shape = shapes.get(t.shapeId());
        double a = t.dist(from), b = t.dist(to);
        if (shape != null && !Double.isNaN(a) && !Double.isNaN(b) && b > a) {
            for (int i = 0; i < shape.dist().length; i++) {
                if (shape.dist()[i] > a && shape.dist()[i] < b) out.add(new GeoPoint(shape.lat()[i], shape.lng()[i]));
            }
        } else {
            for (int i = from + 1; i < to; i++) out.add(stops.get(t.stop(i)).location());
        }
        out.add(stops.get(t.stop(to)).location());
        return out;
    }

    public String feedRange() {
        return feedRange;
    }

    // ---------------------------------------------------------------- loading

    // Claude's assistance: reads the bus route shapes
    private void loadShapes(String file) throws IOException {
        if (!new org.springframework.core.io.ClassPathResource(file).exists()) return;
        Map<String, List<double[]>> raw = new HashMap<>();
        for (Map<String, String> r : Csv.read(file)) {
            String d = r.getOrDefault("shape_dist_traveled", "");
            raw.computeIfAbsent(r.get("shape_id"), k -> new ArrayList<>()).add(new double[]{
                    Double.parseDouble(r.get("shape_pt_sequence")), Double.parseDouble(r.get("shape_pt_lat")),
                    Double.parseDouble(r.get("shape_pt_lon")), d.isEmpty() ? Double.NaN : Double.parseDouble(d)});
        }
        raw.forEach((id, pts) -> {
            pts.sort(Comparator.comparingDouble(p -> p[0]));
            int n = pts.size();
            double[] lat = new double[n], lng = new double[n], dist = new double[n];
            for (int i = 0; i < n; i++) {
                lat[i] = pts.get(i)[1];
                lng[i] = pts.get(i)[2];
                // fill missing distances by measuring along the line
                dist[i] = !Double.isNaN(pts.get(i)[3]) ? pts.get(i)[3]
                        : i == 0 ? 0 : dist[i - 1] + new GeoPoint(lat[i - 1], lng[i - 1]).metersTo(new GeoPoint(lat[i], lng[i]));
            }
            shapes.put(id, new Shape(lat, lng, dist));
        });
    }

    // Claude's assistance: which bus schedules run each weekday
    private static Map<DayOfWeek, Set<String>> activeServices(List<Map<String, String>> calendar, List<Map<String, String>> exceptions) {
        Map<DayOfWeek, Set<String>> out = new EnumMap<>(DayOfWeek.class);
        for (DayOfWeek d : DayOfWeek.values()) {
            LocalDate date = referenceDate(d);
            String ymd = date.format(GTFS_DATE);
            String dayColumn = d.name().toLowerCase(Locale.US);
            Set<String> on = new HashSet<>();
            for (Map<String, String> c : calendar) {
                boolean inRange = ymd.compareTo(c.get("start_date")) >= 0 && ymd.compareTo(c.get("end_date")) <= 0;
                if (inRange && "1".equals(c.get(dayColumn))) on.add(c.get("service_id"));
            }
            for (Map<String, String> x : exceptions) {
                if (!ymd.equals(x.get("date"))) continue;
                if ("1".equals(x.get("exception_type"))) on.add(x.get("service_id"));
                if ("2".equals(x.get("exception_type"))) on.remove(x.get("service_id"));
            }
            out.put(d, Collections.unmodifiableSet(on));
        }
        return out;
    }

    // Claude's assistance: builds one Trip from its stop-time rows
    private static Trip buildTrip(Map<String, String> t, String[] route, List<Map<String, String>> rows, Map<String, Integer> stopIndex) {
        rows.sort(Comparator.comparingInt(r -> Integer.parseInt(r.get("stop_sequence"))));
        int n = rows.size();
        int[] stopIdx = new int[n];
        int[] known = new int[n];
        double[] dist = new double[n];
        for (int i = 0; i < n; i++) {
            Map<String, String> r = rows.get(i);
            Integer idx = stopIndex.get(r.get("stop_id"));
            if (idx == null) return null;
            stopIdx[i] = idx;
            String time = r.get("departure_time").isEmpty() ? r.get("arrival_time") : r.get("departure_time");
            known[i] = time.isEmpty() ? -1 : seconds(time);
            String d = r.get("shape_dist_traveled");
            dist[i] = d.isEmpty() ? Double.NaN : Double.parseDouble(d);
        }
        int[] filled = fillTimes(known, dist);
        if (filled == null) return null;
        return new Trip(t.get("trip_id"), route[0], route[1], t.getOrDefault("trip_headsign", ""), stopIdx, filled,
                t.getOrDefault("shape_id", ""), dist);
    }

    // Claude's assistance: fills in missing stop times
    static int[] fillTimes(int[] known, double[] dist) {
        int n = known.length;
        int[] out = known.clone();
        int prev = -1;
        for (int i = 0; i < n; i++) {
            if (known[i] < 0) continue;
            if (prev < 0) {
                for (int k = 0; k < i; k++) out[k] = known[i];
            } else if (i - prev > 1) {
                boolean byDistance = !Double.isNaN(dist[prev]) && !Double.isNaN(dist[i]) && dist[i] > dist[prev];
                for (int k = prev + 1; k < i; k++) {
                    double share = byDistance && !Double.isNaN(dist[k])
                            ? (dist[k] - dist[prev]) / (dist[i] - dist[prev])
                            : (double) (k - prev) / (i - prev);
                    share = Math.max(0, Math.min(1, share));
                    out[k] = (int) Math.round(known[prev] + share * (known[i] - known[prev]));
                }
            }
            prev = i;
        }
        if (prev < 0) return null;
        for (int k = prev + 1; k < n; k++) out[k] = known[prev];
        return out;
    }

    // Claude's assistance: "HH:MM:SS" to seconds after midnight
    static int seconds(String hms) {
        String[] p = hms.trim().split(":");
        return Integer.parseInt(p[0]) * 3600 + Integer.parseInt(p[1]) * 60 + (p.length > 2 ? Integer.parseInt(p[2]) : 0);
    }

    // Claude's assistance: "20261005" to "Oct 5, 2026"
    private static String pretty(String ymd) {
        if (ymd == null || ymd.length() != 8) return "";
        return LocalDate.parse(ymd, GTFS_DATE).format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US));
    }
}
