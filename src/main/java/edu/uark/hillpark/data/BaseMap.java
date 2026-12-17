package edu.uark.hillpark.data;

import java.util.List;

// Claude's assistance: record holding the map data
public record BaseMap(double[] nodeLat, double[] nodeLng, List<Way> ways, List<List<GeoPoint>> buildings,
                      List<List<GeoPoint>> green, List<List<GeoPoint>> water, List<List<GeoPoint>> pitches, Planned planned) {

    public record Way(int roadClass, String name, int oneWay, int[] nodes) { }

    public record Planned(String name, GeoPoint location, int stalls, String note) { }

    // Claude's assistance: number of map points and one point as a GeoPoint
    public int nodeCount() {
        return nodeLat.length;
    }

    public GeoPoint node(int i) {
        return new GeoPoint(nodeLat[i], nodeLng[i]);
    }
}
