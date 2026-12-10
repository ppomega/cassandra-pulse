package com.ppomega.iotsim.store;

import java.time.Instant;

public record Reading(String sensor, double temperature, Instant ts) {}
