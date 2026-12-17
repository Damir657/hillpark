package edu.uark.hillpark.plan;

import java.util.List;

// Claude's assistance: record holding the day plans and the whole-week options
public record WeekPlan(List<DayPlan> days, List<WeekOption> options) {

    public boolean isEmpty() {
        return days.isEmpty();
    }
}
