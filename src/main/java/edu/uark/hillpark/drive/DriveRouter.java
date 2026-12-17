package edu.uark.hillpark.drive;

import edu.uark.hillpark.data.CampusData;
import edu.uark.hillpark.data.GeoPoint;
import edu.uark.hillpark.data.ParkingLot;
import edu.uark.hillpark.traffic.TrafficForecast;
import edu.uark.hillpark.traffic.TrafficPoint;
import edu.uark.hillpark.traffic.TrafficProfile;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// Claude's assistance: Spring service that works out drive times with traffic
@Service
public class DriveRouter {

    // Claude's assistance: max distance to match a traffic point
    private static final double MATCH_M = 150;

    private final DriveGraph graph;
    private final int[] edgePoint;              // traffic point index per edge, or -1
    private final List<TrafficPoint> points;
    // Claude's assistance: cache of recent drive-time trees
    private final Map<String, double[]> trees = java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, double[]> eldest) {
            return size() > 300;
        }
    });
    // Claude's assistance: caches of nearest road points
    private final Map<String, Integer> lotNodes = new ConcurrentHashMap<>();
    private final Map<Origin, Integer> entryNodes = new ConcurrentHashMap<>();

    // Claude's assistance: record for a drive's minutes with and without traffic
    public record Leg(double minutes, double freeFlowMinutes) {
        public double delayMinutes() {
            return Math.max(0, minutes - freeFlowMinutes);
        }
    }

    // Claude's assistance: matches roads to traffic points
    public DriveRouter(CampusData data, TrafficProfile traffic) {
        this.graph = new DriveGraph(data.baseMap());
        this.points = traffic.points();
        edgePoint = new int[graph.edgeCount()];
        for (int e = 0; e < graph.edgeCount(); e++) {
            edgePoint[e] = -1;
            if (graph.roadClass(e) > 2) continue;
            double best = MATCH_M;
            for (int p = 0; p < points.size(); p++) {
                double d = points.get(p).location().metersTo(graph.midpoint(e));
                if (d < best) { best = d; edgePoint[e] = p; }
            }
        }
    }

    // Claude's assistance: drive minutes to a lot
    public Leg leg(Origin origin, ParkingLot lot, DayOfWeek day, int slot, boolean inbound, TrafficForecast forecast) {
        int entry = entryNodes.computeIfAbsent(origin, o -> nearest(o.entry()));
        int lotNode = lotNodes.computeIfAbsent(lot.id(), k -> nearest(lot.center()));
        double[] busy = tree(origin, entry, day, slot, inbound, forecast);
        double[] free = tree(origin, entry, day, -1, inbound, forecast);
        return new Leg(busy[lotNode] / 60.0, free[lotNode] / 60.0);
    }

    // Claude's assistance: cached drive-time tree
    private double[] tree(Origin origin, int entry, DayOfWeek day, int slot, boolean inbound, TrafficForecast forecast) {
        String key = slot < 0 ? origin + "|free|" + inbound : origin + "|" + forecast.name() + "|" + day + "|" + slot + "|" + inbound;
        double[] cached = trees.get(key);
        if (cached != null) return cached;
        double[] computed = graph.times(entry, !inbound, slowdown(day, slot, forecast));
        trees.put(key, computed);
        return computed;
    }

    // Claude's assistance: traffic slowdown for each road
    private double[] slowdown(DayOfWeek day, int slot, TrafficForecast forecast) {
        double[] f = new double[graph.edgeCount()];
        Arrays.fill(f, 1.0);
        if (slot < 0) return f;
        for (int e = 0; e < f.length; e++) {
            if (edgePoint[e] < 0) continue;
            double ratio = forecast.speedRatio(points.get(edgePoint[e]), day, slot);
            f[e] = 1.0 / Math.max(0.2, Math.min(1.0, ratio));
        }
        return f;
    }

    // Claude's assistance: closest drivable map point to a location
    private int nearest(GeoPoint p) {
        int best = -1;
        double bestD = Double.POSITIVE_INFINITY;
        for (int i = 0; i < graph.size(); i++) {
            if (!graph.isDrivable(i)) continue;
            double d = p.metersTo(graph.node(i));
            if (d < bestD) { bestD = d; best = i; }
        }
        return best;
    }
}
