package edu.uark.hillpark.transit;

import java.util.Arrays;

// CD01
public final class Trip {

    private final String id;
    private final String route;
    private final String color;
    private final String headsign;
    private final int[] stops;
    private final int[] times;
    private final String shapeId;
    private final double[] dist;

    public Trip(String id, String route, String color, String headsign, int[] stops, int[] times, String shapeId, double[] dist) {
        // Claude's assistance: stops, times and distances must line up one per stop
        if (stops.length != times.length || stops.length != dist.length) throw new IllegalArgumentException("per-stop arrays differ in length");
        this.id = id;
        this.route = route;
        this.color = color;
        this.headsign = headsign;
        this.stops = stops.clone();
        this.times = times.clone();
        this.shapeId = shapeId == null ? "" : shapeId;
        this.dist = dist.clone();
    }

    public String shapeId() { return shapeId; }

    public double dist(int i) { return dist[i]; }

    public String id() { return id; }

    public String route() { return route; }

    public String color() { return color; }

    public String headsign() { return headsign; }

    public int size() { return stops.length; }

    public int stop(int i) { return stops[i]; }

    public int time(int i) { return times[i]; }

    // CD01
    @Override
    public String toString() {
        return route + " trip " + id + " " + Arrays.toString(times);
    }
}
