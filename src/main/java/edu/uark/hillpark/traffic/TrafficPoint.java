package edu.uark.hillpark.traffic;

import edu.uark.hillpark.data.GeoPoint;

// Claude's assistance: record for one traffic point
public record TrafficPoint(String label, GeoPoint location, int frc, double freeFlowKmh, double freeFlowSeconds) {

    // Claude's assistance: shortens the label for display
    public String shortName() {
        String s = label.replaceAll("\\s*\\(.*?\\)", "");
        String dir = label.contains("southbound") ? " SB" : label.contains("northbound") ? " NB" : "";
        int comma = s.indexOf(',');
        if (comma >= 0) s = s.substring(0, comma);
        return s.replace(" corridor", "").trim() + dir;
    }
}
