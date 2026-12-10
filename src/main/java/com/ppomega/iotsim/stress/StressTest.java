package com.ppomega.iotsim.stress;

import com.ppomega.iotsim.store.SensorOps;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Floods Cassandra with async reads and writes in a background thread.
 * "ops" = total operations, of which readPercent% are reads.
 * "threads" = max operations in flight at once (a semaphore caps concurrency),
 * so the database is pushed hard without the app running out of memory.
 */
@Component
public class StressTest {

    private static final Logger log = LoggerFactory.getLogger(StressTest.class);
    private static final int STRESS_SENSORS = 100;

    private final SensorOps ops;
    private final long maxOps;
    private final int maxThreads;

    private final AtomicLong done = new AtomicLong();
    private final AtomicLong readsDone = new AtomicLong();
    private volatile boolean running;
    private volatile boolean cancelled;
    private volatile long target;
    private volatile int concurrency;
    private volatile int readPercent;

    public StressTest(SensorOps ops,
                      @Value("${stress.max-writes}") long maxOps,
                      @Value("${stress.max-threads}") int maxThreads) {
        this.ops = ops;
        this.maxOps = maxOps;
        this.maxThreads = maxThreads;
    }

    /** @return false if a stress test is already running */
    public synchronized boolean start(long operations, int threads, int readPercent) {
        if (running) return false;
        target = Math.max(1, Math.min(maxOps, operations));
        concurrency = Math.max(1, Math.min(maxThreads, threads));
        this.readPercent = Math.max(0, Math.min(100, readPercent));
        done.set(0);
        readsDone.set(0);
        cancelled = false;
        running = true;
        Thread t = new Thread(this::run, "stress-test");
        t.setDaemon(true);
        t.start();
        return true;
    }

    public void stop() {
        cancelled = true;
    }

    private void run() {
        log.info("Stress test started: {} ops ({}% reads), {} concurrent", target, readPercent, concurrency);
        long startMs = System.currentTimeMillis();
        Semaphore permits = new Semaphore(concurrency);
        try {
            for (long i = 0; i < target && !cancelled; i++) {
                permits.acquire();
                String sensor = "stress-" + (i % STRESS_SENSORS);
                boolean read = SensorOps.isRead(i, readPercent);
                var stage = read
                        ? ops.read(sensor)
                        : ops.write(sensor, 20 + ThreadLocalRandom.current().nextDouble(15));
                stage.whenComplete((v, e) -> {
                    if (read) readsDone.incrementAndGet();
                    done.incrementAndGet();
                    permits.release();
                });
            }
            permits.acquire(concurrency); // wait for in-flight operations to finish
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            running = false;
            long secs = Math.max(1, (System.currentTimeMillis() - startMs) / 1000);
            long reads = readsDone.get();
            log.info("Stress test {}: {} ops ({} reads, {} writes) in {}s (~{}/sec)",
                    cancelled ? "stopped" : "finished", done.get(), reads, done.get() - reads,
                    secs, done.get() / secs);
        }
    }

    public boolean isRunning()  { return running; }
    public long done()          { return done.get(); }
    public long readsDone()     { return readsDone.get(); }
    public long target()        { return target; }
    public int concurrency()    { return concurrency; }
    public int readPercent()    { return readPercent; }
}
