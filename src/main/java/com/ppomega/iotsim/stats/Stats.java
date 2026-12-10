package com.ppomega.iotsim.stats;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Counts reads, writes, errors and latency. Every second it computes the
 * current read/write rates and average latencies, and logs a WARN line if
 * operations failed (useful for the log monitor to pick up).
 */
@Component
public class Stats {

    private static final Logger log = LoggerFactory.getLogger(Stats.class);

    /** Counters and a one-second latency window for one kind of operation. */
    private static final class OpStats {
        final AtomicLong total = new AtomicLong();
        final AtomicLong windowLatencyNanos = new AtomicLong();
        final AtomicLong windowCount = new AtomicLong();
        volatile long currentRate;
        volatile double avgLatencyMs;
        long prevTotal;

        void success(long startNanos) {
            total.incrementAndGet();
            windowLatencyNanos.addAndGet(System.nanoTime() - startNanos);
            windowCount.incrementAndGet();
        }

        void tick() {
            long t = total.get();
            currentRate = t - prevTotal;
            prevTotal = t;
            long count = windowCount.getAndSet(0);
            long nanos = windowLatencyNanos.getAndSet(0);
            avgLatencyMs = count == 0 ? 0 : (nanos / 1_000_000.0) / count;
        }
    }

    private final OpStats writes = new OpStats();
    private final OpStats reads = new OpStats();
    private final AtomicLong errors = new AtomicLong();

    private volatile String lastError = "";
    private volatile long recentErrors;
    private long prevErrors;

    public void recordWrite(long startNanos, Throwable error) { record(writes, "Write", startNanos, error); }
    public void recordRead(long startNanos, Throwable error)  { record(reads, "Read", startNanos, error); }

    private void record(OpStats op, String kind, long startNanos, Throwable error) {
        if (error == null) {
            op.success(startNanos);
        } else {
            errors.incrementAndGet();
            Throwable root = error.getCause() != null ? error.getCause() : error;
            lastError = kind + " failed: " + root.getClass().getSimpleName() + ": " + root.getMessage();
        }
    }

    @Scheduled(fixedRate = 1000)
    public void tick() {
        writes.tick();
        reads.tick();

        long e = errors.get();
        recentErrors = e - prevErrors;
        if (recentErrors > 0) {
            log.warn("{} operation errors in the last second. Last error: {}", recentErrors, lastError);
        }
        prevErrors = e;
    }

    private static double round2(double v) { return Math.round(v * 100) / 100.0; }

    public long totalWrites()        { return writes.total.get(); }
    public long currentWriteRate()   { return writes.currentRate; }
    public double avgWriteLatencyMs() { return round2(writes.avgLatencyMs); }

    public long totalReads()         { return reads.total.get(); }
    public long currentReadRate()    { return reads.currentRate; }
    public double avgReadLatencyMs() { return round2(reads.avgLatencyMs); }

    public long totalErrors()  { return errors.get(); }
    public String lastError()  { return lastError; }
    public long recentErrors() { return recentErrors; }
}
