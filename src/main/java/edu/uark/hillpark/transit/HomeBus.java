package edu.uark.hillpark.transit;

import java.time.LocalTime;
import java.util.Optional;

// Claude's assistance: record for the bus from home
public record HomeBus(ParkAndRide.Ride in, Optional<ParkAndRide.Ride> back, LocalTime leaveHome, LocalTime atClass,
                      Optional<LocalTime> home) { }
