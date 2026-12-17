package edu.uark.hillpark.plan;

import edu.uark.hillpark.data.ParkingLot;

import java.time.DayOfWeek;
import java.util.List;
import java.util.Map;

// Claude's assistance: record for a whole-week plan
public record WeekOption(int maxLots, List<ParkingLot> lots, Map<DayOfWeek, Suggestion> byDay, double totalScore,
                         String solver, String status, long millis) {

    // Claude's assistance: week's total walk and traffic minutes
    public double totalWalkMinutes() {
        return byDay.values().stream().mapToDouble(Suggestion::walkMinutes).sum();
    }

    public double totalTrafficMinutes() {
        return byDay.values().stream().mapToDouble(Suggestion::trafficMinutes).sum();
    }

    // Claude's assistance: the weekdays this plan uses a given lot
    public List<DayOfWeek> daysFor(ParkingLot lot) {
        return byDay.entrySet().stream().filter(e -> e.getValue().lot().equals(lot)).map(Map.Entry::getKey).sorted().toList();
    }
}
