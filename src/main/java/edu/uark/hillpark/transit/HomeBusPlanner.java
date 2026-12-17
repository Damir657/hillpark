package edu.uark.hillpark.transit;

import edu.uark.hillpark.data.CampusBuilding;
import edu.uark.hillpark.data.GeoPoint;
import edu.uark.hillpark.plan.ClassMeeting;
import edu.uark.hillpark.plan.Preferences;
import edu.uark.hillpark.walk.WalkRouter;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

// Claude's assistance: Spring service for the bus from home
@Service
public class HomeBusPlanner {

    // Claude's assistance: max distance to a stop from home
    public static final double HOME_STOP_MAX_M = 1200;
    private static final double STREET_FACTOR = 1.3;

    private final TransitFeed feed;
    private final WalkRouter walk;
    private final Map<String, Map<Integer, Double>> buildingStops = new ConcurrentHashMap<>();

    public HomeBusPlanner(TransitFeed feed, WalkRouter walk) {
        this.feed = feed;
        this.walk = walk;
    }

    // Claude's assistance: picks the bus to class and back home
    public Optional<HomeBus> plan(GeoPoint home, DayOfWeek day, ClassMeeting first, ClassMeeting last, Preferences prefs) {
        Map<Integer, Double> nearHome = new HashMap<>();
        for (Stop s : feed.stopsNear(home, HOME_STOP_MAX_M / STREET_FACTOR)) {
            nearHome.put(s.index(), home.metersTo(s.location()) * STREET_FACTOR);
        }
        if (nearHome.isEmpty()) return Optional.empty();
        double pace = prefs.pace().metersPerMinute();
        List<Trip> trips = feed.tripsOn(day);

        // ---- morning: the latest you can leave home and still be at the first class on time
        Map<Integer, Double> nearFirst = stopsNear(first.building());
        int deadline = first.start().toSecondOfDay() - prefs.arriveEarlyMin() * 60;
        Leg in = null;
        for (Trip t : trips) {
            for (int i = 0; i < t.size(); i++) {
                Double toStop = nearHome.get(t.stop(i));
                if (toStop == null) continue;
                for (int j = i + 1; j < t.size(); j++) {
                    Double toClass = nearFirst.get(t.stop(j));
                    if (toClass == null || nearHome.containsKey(t.stop(j))) continue;
                    int arrive = t.time(j) + walkSeconds(toClass, pace);
                    if (arrive > deadline) continue;
                    int leave = t.time(i) - walkSeconds(toStop, pace) - TransitPlanner.SLACK_MIN * 60;
                    Leg c = new Leg(t, i, j, toStop, toClass, leave, arrive);
                    if (in == null || c.leave > in.leave
                            || (c.leave == in.leave && c.walkBefore + c.walkAfter < in.walkBefore + in.walkAfter)) in = c;
                }
            }
        }
        if (in == null) return Optional.empty();

        // ---- afternoon: the earliest you can be back home after the last class
        Map<Integer, Double> nearLast = stopsNear(last.building());
        int ready = last.end().toSecondOfDay();
        Leg out = null;
        for (Trip t : trips) {
            for (int j = 0; j < t.size(); j++) {
                Double fromClass = nearLast.get(t.stop(j));
                if (fromClass == null || nearHome.containsKey(t.stop(j))) continue;
                if (t.time(j) < ready + walkSeconds(fromClass, pace) + TransitPlanner.SLACK_MIN * 60) continue;
                for (int k = j + 1; k < t.size(); k++) {
                    Double toHome = nearHome.get(t.stop(k));
                    if (toHome == null) continue;
                    int home2 = t.time(k) + walkSeconds(toHome, pace);
                    Leg c = new Leg(t, j, k, fromClass, toHome, t.time(j), home2);
                    if (out == null || c.arrive < out.arrive) out = c;
                    break; // the first stop near home is the one to get off at
                }
            }
        }

        Optional<Leg> back = Optional.ofNullable(out);
        return Optional.of(new HomeBus(ride(in), back.map(this::ride), clock(in.leave), clock(in.arrive),
                back.map(l -> clock(l.arrive))));
    }

    // Claude's assistance: bus stops within walking distance of a building, cached
    private Map<Integer, Double> stopsNear(CampusBuilding b) {
        return buildingStops.computeIfAbsent(b.name(), k -> {
            Map<Integer, Double> m = new HashMap<>();
            for (Stop s : feed.stopsNear(b.location(), TransitPlanner.BUILDING_STOP_MAX_M)) {
                double d = walk.meters(b, s.location());
                if (d <= TransitPlanner.BUILDING_STOP_MAX_M * 1.2) m.put(s.index(), d);
            }
            return m;
        });
    }

    // Claude's assistance: turns a trip into a Ride
    private ParkAndRide.Ride ride(Leg l) {
        Trip t = l.trip;
        return new ParkAndRide.Ride(t.route(), t.color(), feed.stops().get(t.stop(l.board)), feed.stops().get(t.stop(l.alight)),
                clock(t.time(l.board)), clock(t.time(l.alight)), l.walkBefore, l.walkAfter, List.copyOf(feed.path(t, l.board, l.alight)));
    }

    // Claude's assistance: record for a possible bus ride
    private record Leg(Trip trip, int board, int alight, double walkBefore, double walkAfter, int leave, int arrive) { }

    // Claude's assistance: walking seconds for a distance at the user's pace
    private static int walkSeconds(double meters, double metersPerMinute) {
        return (int) Math.round(meters / metersPerMinute * 60);
    }

    // Claude's assistance: seconds after midnight to a clock time
    private static LocalTime clock(int seconds) {
        return LocalTime.ofSecondOfDay(Math.floorMod(seconds, 86_400));
    }
}
