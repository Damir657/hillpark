package edu.uark.hillpark.plan;

import edu.uark.hillpark.data.CampusBuilding;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.Set;

// Claude's assistance: record for one class: building, days, start and end
public record ClassMeeting(CampusBuilding building, Set<DayOfWeek> days, LocalTime start, LocalTime end) {

    // Claude's assistance: rejects a class that ends before it starts
    public ClassMeeting {
        days = Set.copyOf(days);
        if (end.isBefore(start)) throw new IllegalArgumentException("A class can't end before it starts");
    }

    // Claude's assistance: true if the class meets on that day
    public boolean meetsOn(DayOfWeek day) {
        return days.contains(day);
    }
}
