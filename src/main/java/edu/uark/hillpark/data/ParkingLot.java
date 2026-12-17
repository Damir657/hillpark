package edu.uark.hillpark.data;

import java.util.Arrays;
import java.util.List;

// Claude's assistance: record for one parking lot
public record ParkingLot(String id, String name, String type, List<String> categories, String permits, int stalls,
                         boolean stallsOfficial, double areaM2, String rules, GeoPoint center, List<List<GeoPoint>> outline) {

    // Claude's assistance: splits the lot's permit text on commas into a list
    public List<String> permitTokens() {
        if (permits == null || permits.isBlank()) return List.of();
        return Arrays.stream(permits.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    // Claude's assistance: small checks for garage and lot category
    public boolean isGarage() {
        return "Garage".equals(type);
    }

    public boolean hasCategory(String category) {
        return categories.contains(category);
    }
}