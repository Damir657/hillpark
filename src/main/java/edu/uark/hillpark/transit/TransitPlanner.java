package edu.uark.hillpark.transit;

import edu.uark.hillpark.data.CampusBuilding;
import edu.uark.hillpark.data.CampusData;
import edu.uark.hillpark.data.GeoPoint;
import edu.uark.hillpark.data.ParkingLot;
import edu.uark.hillpark.plan.ClassMeeting;
import edu.uark.hillpark.plan.Preferences;
import edu.uark.hillpark.walk.WalkRouter;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

// Claude's assistance: Spring service that plans park & ride from Lot 500
@Service
public class TransitPlanner {

    // Claude's assistance: park & ride lot and stop distance limits
    public static final String LOT_ID = "L500";
    public static final double LOT_STOP_MAX_M = 500;
    public static final double BUILDING_STOP_MAX_M = 1000;
    // Claude's assistance: minutes of slack before the bus leaves
    public static final int SLACK_MIN = 2;

    private final TransitFeed feed;
    private final WalkRouter walk;
    private final ParkingLot lot;
    private final Map<Integer, Double> lotStops;
    private final Map<String, Map<Integer, Double>> buildingStops = new ConcurrentHashMap<>();

    // Claude's assistance: bus stops near the park & ride lot
    public TransitPlanner(TransitFeed feed, WalkRouter walk, CampusData data) {
        this.feed = feed;
        this.walk = walk;
        this.lot = data.lot(LOT_ID).orElse(null);
        Map<Integer, Double> near = new LinkedHashMap<>();
        if (lot != null) {
            for (Stop s : feed.stopsNear(lot.center(), LOT_STOP_MAX_M)) {
                double m = walk.meters(lot.center(), s.location());
                if (m <= LOT_STOP_MAX_M * 1.5) near.put(s.index(), m);
            }
        }
        this.lotStops = Collections.unmodifiableMap(near);
    }

    // Claude's assistance: the park-and-ride lot, if it's in the data
    public Optional<ParkingLot> lot() {
        return Optional.ofNullable(lot);
    }

    // Claude's assistance: picks the bus there and back
    public Optional<ParkAndRide> plan(DayOfWeek day, ClassMeeting first, ClassMeeting last, Preferences prefs) {
        if (lot == null || lotStops.isEmpty()) return Optional.empty();
        double pace = prefs.pace().metersPerMinute();
        List<Trip> trips = feed.tripsOn(day);

        // ---- morning: latest time you can be parked and still make it
        Map<Integer, Double> nearFirst = stopsNear(first.building());
        int deadline = seconds(first.start()) - prefs.arriveEarlyMin() * 60;
        List<Candidate> inbound = new ArrayList<>();
        for (Trip t : trips) {
            Candidate bestOnTrip = null;
            for (int i = 0; i < t.size(); i++) {
                Double toStop = lotStops.get(t.stop(i));
                if (toStop == null) continue;
                for (int j = i + 1; j < t.size(); j++) {
                    Double toClass = nearFirst.get(t.stop(j));
                    if (toClass == null || lotStops.containsKey(t.stop(j))) continue;
                    if (t.time(j) + walkSeconds(toClass, pace) > deadline) continue;
                    int park = t.time(i) - walkSeconds(toStop, pace) - SLACK_MIN * 60;
                    Candidate c = new Candidate(t, i, j, toStop, toClass, park, t.time(j) + walkSeconds(toClass, pace));
                    if (bestOnTrip == null || c.key > bestOnTrip.key || (c.key == bestOnTrip.key && c.walkAfter < bestOnTrip.walkAfter)) bestOnTrip = c;
                }
            }
            if (bestOnTrip != null) inbound.add(bestOnTrip);
        }
        if (inbound.isEmpty()) return Optional.empty();
        inbound.sort((a, b) -> a.key != b.key ? Integer.compare(b.key, a.key) : Double.compare(a.walkAfter, b.walkAfter));
        Candidate in = inbound.get(0);
        // the bus before it from the same stop, as a fallback
        // Claude's assistance: an earlier bus from the same stop, as a backup
        Optional<LocalTime> earlier = inbound.stream()
                .filter(c -> c.trip.stop(c.board) == in.trip.stop(in.board) && c.trip.time(c.board) < in.trip.time(in.board))
                .map(c -> clock(c.trip.time(c.board))).findFirst();

        // ---- afternoon: earliest time you can be back at the car
        Map<Integer, Double> nearLast = stopsNear(last.building());
        int ready = seconds(last.end());
        Candidate out = null;
        for (Trip t : trips) {
            for (int j = 0; j < t.size(); j++) {
                Double fromClass = nearLast.get(t.stop(j));
                if (fromClass == null || lotStops.containsKey(t.stop(j))) continue;
                if (t.time(j) < ready + walkSeconds(fromClass, pace) + SLACK_MIN * 60) continue;
                for (int k = j + 1; k < t.size(); k++) {
                    Double toCar = lotStops.get(t.stop(k));
                    if (toCar == null) continue;
                    int back = t.time(k) + walkSeconds(toCar, pace);
                    Candidate c = new Candidate(t, j, k, fromClass, toCar, back, back);
                    if (out == null || c.key < out.key || (c.key == out.key && c.walkBefore < out.walkBefore)) out = c;
                    break; // the first lot stop after boarding is the one to get off at
                }
            }
        }
        if (out == null) return Optional.empty();

        return Optional.of(new ParkAndRide(lot, ride(in), ride(out), clock(in.key), clock(in.arrival), clock(out.key), earlier));
    }

    // Claude's assistance: bus stops within walking distance of a building, cached
    private Map<Integer, Double> stopsNear(CampusBuilding b) {
        return buildingStops.computeIfAbsent(b.name(), k -> {
            Map<Integer, Double> m = new HashMap<>();
            for (Stop s : feed.stopsNear(b.location(), BUILDING_STOP_MAX_M)) {
                double d = walk.meters(b, s.location());
                if (d <= BUILDING_STOP_MAX_M * 1.2) m.put(s.index(), d);
            }
            return m;
        });
    }

    // Claude's assistance: turns a trip into a Ride
    private ParkAndRide.Ride ride(Candidate c) {
        Trip t = c.trip;
        List<GeoPoint> path = feed.path(t, c.board, c.alight);
        return new ParkAndRide.Ride(t.route(), t.color(), feed.stops().get(t.stop(c.board)), feed.stops().get(t.stop(c.alight)),
                clock(t.time(c.board)), clock(t.time(c.alight)), c.walkBefore, c.walkAfter, List.copyOf(path));
    }

    // Claude's assistance: record for a possible bus ride
    private record Candidate(Trip trip, int board, int alight, double walkBefore, double walkAfter, int key, int arrival) { }

    // Claude's assistance: time conversion helpers
    private static int walkSeconds(double meters, double metersPerMinute) {
        return (int) Math.round(meters / metersPerMinute * 60);
    }

    private static int seconds(LocalTime t) {
        return t.toSecondOfDay();
    }

    private static LocalTime clock(int seconds) {
        return LocalTime.ofSecondOfDay(Math.floorMod(seconds, 86_400));
    }
}

