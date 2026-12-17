package edu.uark.hillpark.drive;

import edu.uark.hillpark.data.GeoPoint;

// Claude's assistance: enum of directions into campus
public enum Origin {
    NOT_SURE("Not sure", null),
    NORTH("North, on Garland Ave", new GeoPoint(36.08404, -94.17515)),
    WEST("West, on Wedington Dr (Hwy 16)", new GeoPoint(36.07818, -94.19757)),
    I49("I-49, via MLK Blvd", new GeoPoint(36.05367, -94.19574)),
    SOUTH("South, on School Ave", new GeoPoint(36.04889, -94.16434)),
    EAST("East / downtown, on Maple St", new GeoPoint(36.06998, -94.15892));

    private final String label;
    private final GeoPoint entry;

    Origin(String label, GeoPoint entry) {
        this.label = label;
        this.entry = entry;
    }

    // Claude's assistance: entrance point and whether one is set
    public GeoPoint entry() {
        return entry;
    }

    public boolean isKnown() {
        return entry != null;
    }

    // AS04; Claude's assistance: the road name for each direction
    public String road() {
        return switch (this) {
            case NORTH -> "Garland Ave";
            case WEST -> "Wedington Dr";
            case I49 -> "MLK Blvd";
            case SOUTH -> "School Ave";
            case EAST -> "Maple St";
            case NOT_SURE -> "";
        };
    }

    // CD01
    @Override
    public String toString() {
        return label;
    }
}
