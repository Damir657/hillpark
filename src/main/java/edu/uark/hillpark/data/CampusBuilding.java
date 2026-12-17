package edu.uark.hillpark.data;

// Claude's assistance: record for one campus building
public record CampusBuilding(String name, String category, GeoPoint location) {

    // Claude's assistance: gets the building code from its name
    public String code() {
        int open = name.lastIndexOf('(');
        int close = name.lastIndexOf(')');
        return open >= 0 && close > open ? name.substring(open + 1, close) : null;
    }

    // CD01
    @Override
    public String toString() {
        return name;
    }
}
