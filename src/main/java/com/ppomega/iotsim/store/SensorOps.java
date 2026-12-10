package com.ppomega.iotsim.store;

import com.ppomega.iotsim.stats.Stats;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.Supplier;

/**
 * Single entry point for reading and writing sensor data. Records success/failure
 * and latency in Stats. The returned stages always complete normally (errors are
 * counted, not thrown), so callers can safely chain on them.
 */
@Component
public class SensorOps {

    private final CassandraStore store;
    private final Stats stats;

    public SensorOps(CassandraStore store, Stats stats) {
        this.store = store;
        this.stats = stats;
    }

    /** Inserts one temperature reading. */
    public CompletionStage<Void> write(String sensor, double temperature) {
        long start = System.nanoTime();
        return track(() -> store.insertAsync(sensor, Instant.now(), temperature))
                .handle((r, e) -> { stats.recordWrite(start, e); return null; });
    }

    /** Fetches the most recent readings of one sensor. */
    public CompletionStage<Void> read(String sensor) {
        long start = System.nanoTime();
        return track(() -> store.recentAsync(sensor))
                .handle((r, e) -> { stats.recordRead(start, e); return null; });
    }

    private static CompletionStage<?> track(Supplier<CompletionStage<?>> call) {
        try {
            return call.get();
        } catch (Exception e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    /**
     * Decides whether operation number {@code i} (0, 1, 2, ...) is a read, so that
     * exactly {@code readPercent}% of operations are reads, spread evenly
     * (e.g. 25% gives W W W R W W W R ...).
     */
    public static boolean isRead(long i, int readPercent) {
        return (i + 1) * readPercent / 100 > i * readPercent / 100;
    }
}
