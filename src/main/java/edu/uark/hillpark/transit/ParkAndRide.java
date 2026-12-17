package edu.uark.hillpark.transit;

import edu.uark.hillpark.data.GeoPoint;
import edu.uark.hillpark.data.ParkingLot;

import java.time.Duration;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

// Claude's assistance: record for a park & ride day
public record ParkAndRide(ParkingLot lot, Ride in, Ride out, LocalTime beAtLot, LocalTime atClass, LocalTime backAtLot,
                          Optional<LocalTime> earlierBus) {

    // Claude's assistance: record for one bus ride
    public record Ride(String route, String color, Stop board, Stop alight, LocalTime departs, LocalTime arrives,
                       double walkBeforeM, double walkAfterM, List<GeoPoint> path) {

        // Claude's assistance: minutes on the bus, from departure to arrival
        public double rideMinutes() {
            return Duration.between(departs, arrives).toSeconds() / 60.0;
        }
    }

    // Claude's assistance: total walking for the day, both ways
    public double walkMeters() {
        return in.walkBeforeM() + in.walkAfterM() + out.walkBeforeM() + out.walkAfterM();
    }
}
