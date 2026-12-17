package edu.uark.hillpark.transit;

import edu.uark.hillpark.data.GeoPoint;

// Claude's assistance: record for one bus stop
public record Stop(int index, String id, String name, GeoPoint location) { }