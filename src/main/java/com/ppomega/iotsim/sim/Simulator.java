package com.ppomega.iotsim.sim;

import com.ppomega.iotsim.store.SensorOps;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Simulates IoT sensors sending temperature readings and dashboards reading them.
 * Runs every 100 ms and performs (rate / 10) operations per tick. readPercent of
 * those operations are reads of a random active sensor's recent readings; the
 * rest are writes cycling through the active sensors. Temperatures drift
 * realistically (random walk).
 */
@Component
public class Simulator {

    private static final Logger log = LoggerFactory.getLogger(Simulator.class);

    public static final List<String> ALL_SENSORS = List.of(
            "kitchen", "server-room", "warehouse", "lobby", "cold-storage",
            "parking", "rooftop", "lab", "office", "garage");

    public static final int MAX_RATE = 1000;

    private final SensorOps ops;
    private final Map<String, Double> temps = new ConcurrentHashMap<>();

    private volatile boolean running;
    private volatile int sensors;
    private volatile int rate;
    private volatile int readPercent;

    private double carry;
    private int next;
    private long opSeq;

    public Simulator(SensorOps ops,
                     @Value("${simulator.autostart}") boolean autostart,
                     @Value("${simulator.sensors}") int sensors,
                     @Value("${simulator.rate}") int rate,
                     @Value("${simulator.read-percent}") int readPercent) {
        this.ops = ops;
        this.running = autostart;
        configure(sensors, rate, readPercent);
    }

    @Scheduled(fixedRate = 100)
    public void tick() {
        if (!running) return;
        carry += rate / 10.0;
        int count = (int) carry;
        carry -= count;
        int active = sensors;
        for (int i = 0; i < count; i++) {
            if (SensorOps.isRead(opSeq++, readPercent)) {
                ops.read(ALL_SENSORS.get(ThreadLocalRandom.current().nextInt(active)));
            } else {
                next = (next + 1) % active;
                String sensor = ALL_SENSORS.get(next);
                ops.write(sensor, nextTemperature(sensor));
            }
        }
    }

    private double nextTemperature(String sensor) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        return temps.compute(sensor, (k, prev) -> {
            double t = (prev == null) ? 20 + r.nextDouble(10) : prev + r.nextDouble(-0.5, 0.5);
            t = Math.max(15, Math.min(40, t));
            return Math.round(t * 10) / 10.0;
        });
    }

    public void start() {
        running = true;
        log.info("Simulation started ({} sensors, {} ops/sec, {}% reads)", sensors, rate, readPercent);
    }

    public void stop() { running = false; log.info("Simulation stopped"); }

    public void configure(int sensors, int rate, int readPercent) {
        this.sensors = Math.max(1, Math.min(ALL_SENSORS.size(), sensors));
        this.rate = Math.max(1, Math.min(MAX_RATE, rate));
        this.readPercent = Math.max(0, Math.min(100, readPercent));
        this.next = 0;
        log.info("Simulation configured: {} sensors, {} ops/sec, {}% reads",
                this.sensors, this.rate, this.readPercent);
    }

    public boolean isRunning() { return running; }
    public int sensors()       { return sensors; }
    public int rate()          { return rate; }
    public int readPercent()   { return readPercent; }
    public List<String> activeSensors() { return ALL_SENSORS.subList(0, sensors); }
}
