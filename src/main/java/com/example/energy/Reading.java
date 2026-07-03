package com.example.energy;

import java.time.Instant;

/** One hourly reading, as stored in the GridDB {@code home_power_hourly} container. */
public record Reading(
        Instant timestamp,
        double activePowerKw,
        double voltageV,
        double intensityA,
        double subKitchenWh,
        double subLaundryWh,
        double subClimateWh
) {
}
