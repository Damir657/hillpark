package edu.uark.hillpark.plan;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

// Claude's assistance: record for one class day
public record DayPlan(DayOfWeek day, List<ClassMeeting> meetings, LocalTime arriveAt, LocalTime leaveAt,
                      List<Suggestion> suggestions, Optional<BusOption> bus) {

    // Claude's assistance: the day's first class and the one that ends last
    public ClassMeeting first() {
        return meetings.get(0);
    }

    public ClassMeeting last() {
        return meetings.stream().max((a, b) -> a.end().compareTo(b.end())).orElseThrow();
    }
}
