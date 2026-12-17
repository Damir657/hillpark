package edu.uark.hillpark.walk;

import edu.uark.hillpark.data.GeoPoint;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// Claude's assistance: fast nearest-point lookup using a grid
public final class NearestNode {

    private static final double CELL_M = 60;
    private final WalkGraph graph;
    private final double lat0;
    private final double mPerDegLat = 110_540;   // same approximations as MapProjection
    private final double mPerDegLng;
    private final Map<Long, List<Integer>> cells = new HashMap<>();

    // Claude's assistance: record for nearest point and distance
    public record Snap(int node, double meters) { }

    // Claude's assistance: puts each main-network point into its grid cell
    public NearestNode(WalkGraph graph) {
        this.graph = graph;
        this.lat0 = graph.size() > 0 ? graph.node(0).lat() : 36.0;
        this.mPerDegLng = 111_320 * Math.cos(Math.toRadians(lat0));
        for (int i = 0; i < graph.size(); i++) {
            if (!graph.isMain(i)) continue;
            cells.computeIfAbsent(key(cellX(graph.node(i)), cellY(graph.node(i))), k -> new ArrayList<>()).add(i);
        }
    }

    // Claude's assistance: grid cell of a point, and one number key per cell
    private long cellX(GeoPoint p) { return (long) Math.floor(p.lng() * mPerDegLng / CELL_M); }
    private long cellY(GeoPoint p) { return (long) Math.floor(p.lat() * mPerDegLat / CELL_M); }
    private static long key(long x, long y) { return (x << 32) ^ (y & 0xffffffffL); }

    // Claude's assistance: searches outward until the closest point is found
    public Snap nearest(GeoPoint p) {
        long cx = cellX(p), cy = cellY(p);
        int best = -1;
        double bestD = Double.POSITIVE_INFINITY;
        // widen the search ring by ring until a node is found and no closer cell can remain
        for (int r = 0; r < 200; r++) {
            for (long x = cx - r; x <= cx + r; x++) {
                for (long y = cy - r; y <= cy + r; y++) {
                    if (Math.max(Math.abs(x - cx), Math.abs(y - cy)) != r) continue;
                    for (int i : cells.getOrDefault(key(x, y), List.of())) {
                        double d = p.metersTo(graph.node(i));
                        if (d < bestD) { bestD = d; best = i; }
                    }
                }
            }
            if (best >= 0 && bestD <= r * CELL_M) break;
        }
        return new Snap(best, bestD);
    }
}

