package edu.uark.hillpark.plan;

import edu.uark.hillpark.space.FillRisk;
import edu.uark.hillpark.transit.ParkAndRide;

import java.util.Optional;

// Claude's assistance: record for the park & ride option
public record BusOption(ParkAndRide trip, Optional<FillRisk.Reading> fill, double driveInMinutes, double driveOutMinutes,
                        double morningCostMin, double eveningCostMin, boolean drivesCounted) { }

