package edu.uark.hillpark.map;

import edu.uark.hillpark.data.BaseMap;
import edu.uark.hillpark.data.GeoPoint;

// Claude's assistance: converts lat/lng to map x/y
public final class MapProjection {

    private final double minLng;
    private final double maxLat;
    private final double mPerDegLng;
    private final double mPerDegLat = 110_540;
    private final double width;
    private final double height;

    // Claude's assistance: finds the map's edges and scale
    public MapProjection(BaseMap map) {
        double minLat = Double.MAX_VALUE, maxLatV = -Double.MAX_VALUE, minLngV = Double.MAX_VALUE, maxLng = -Double.MAX_VALUE;
        for (int i = 0; i < map.nodeCount(); i++) {
            minLat = Math.min(minLat, map.nodeLat()[i]);
            maxLatV = Math.max(maxLatV, map.nodeLat()[i]);
            minLngV = Math.min(minLngV, map.nodeLng()[i]);
            maxLng = Math.max(maxLng, map.nodeLng()[i]);
        }
        this.minLng = minLngV;
        this.maxLat = maxLatV;
        this.mPerDegLng = 111_320 * Math.cos(Math.toRadians((minLat + maxLatV) / 2));
        this.width = (maxLng - minLngV) * mPerDegLng;
        this.height = (maxLatV - minLat) * mPerDegLat;
    }

    // Claude's assistance: x and y on the map (y counts down from the top)
    public double x(GeoPoint p) {
        return (p.lng() - minLng) * mPerDegLng;
    }

    public double y(GeoPoint p) {
        return (maxLat - p.lat()) * mPerDegLat;
    }

    // Claude's assistance: map size, and whether a point is on the map
    public double width() {
        return width;
    }

    public double height() {
        return height;
    }

    public boolean contains(GeoPoint p) {
        double x = x(p), y = y(p);
        return x >= 0 && y >= 0 && x <= width && y <= height;
    }
}
