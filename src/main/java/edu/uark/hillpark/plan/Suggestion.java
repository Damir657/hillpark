package edu.uark.hillpark.plan;

import edu.uark.hillpark.data.ParkingLot;
import edu.uark.hillpark.drive.Origin;
import edu.uark.hillpark.permit.PermitRules;
import edu.uark.hillpark.space.FillRisk;
import edu.uark.hillpark.traffic.TrafficPoint;

import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

// Claude's assistance: record for one suggested lot
public record Suggestion(ParkingLot lot, PermitRules.Decision access, double walkToFirstM, double walkFromLastM,
                         double walkMinutes, LocalTime parkAt, LocalTime backAtCar, TrafficPoint road,
                         double arriveDelayMin, double leaveDelayMin, Optional<Drive> drive,
                         Optional<FillRisk.Reading> fill, double score, List<String> reasons) {

    // Claude's assistance: record for the drive in and out
    public record Drive(Origin origin, double inMinutes, double inFreeMinutes, double outMinutes, double outFreeMinutes) { }

    // Claude's assistance: traffic delay both ways
    public double trafficMinutes() {
        return arriveDelayMin + leaveDelayMin;
    }

    // Claude's assistance: drive minutes in and out
    public double driveInMinutes() {
        return drive.map(Drive::inMinutes).orElse(0.0);
    }

    public double driveOutMinutes() {
        return drive.map(Drive::outMinutes).orElse(0.0);
    }
}
