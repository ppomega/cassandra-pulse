package com.ppomega.iotsim.api;

import com.ppomega.iotsim.sim.Simulator;
import com.ppomega.iotsim.stats.Stats;
import com.ppomega.iotsim.store.CassandraStore;
import com.ppomega.iotsim.store.Reading;
import com.ppomega.iotsim.stress.StressTest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class ApiController {

    private final Simulator simulator;
    private final StressTest stress;
    private final Stats stats;
    private final CassandraStore store;

    public ApiController(Simulator simulator, StressTest stress, Stats stats, CassandraStore store) {
        this.simulator = simulator;
        this.stress = stress;
        this.stats = stats;
        this.store = store;
    }

    // ---------- Simulation ----------

    @PostMapping("/sim/start")
    public Map<String, Object> startSim() {
        simulator.start();
        return simState();
    }

    @PostMapping("/sim/stop")
    public Map<String, Object> stopSim() {
        simulator.stop();
        return simState();
    }

    @PostMapping("/sim/config")
    public Map<String, Object> configureSim(@RequestParam int sensors, @RequestParam int rate,
                                            @RequestParam(required = false) Integer readPct) {
        simulator.configure(sensors, rate, readPct != null ? readPct : simulator.readPercent());
        return simState();
    }

    // ---------- Stress test ----------

    @PostMapping("/stress/start")
    public ResponseEntity<Map<String, Object>> startStress(
            @RequestParam(required = false) Long ops,
            @RequestParam(required = false) Long writes, // older name for ops, still accepted
            @RequestParam(defaultValue = "50") int threads,
            @RequestParam(defaultValue = "0") int readPct) {
        long total = ops != null ? ops : writes != null ? writes : 100_000;
        if (!stress.start(total, threads, readPct)) {
            return ResponseEntity.status(409).body(Map.of("error", "A stress test is already running"));
        }
        return ResponseEntity.ok(stressState());
    }

    @PostMapping("/stress/stop")
    public Map<String, Object> stopStress() {
        stress.stop();
        return stressState();
    }

    // ---------- Stats & readings ----------

    @GetMapping("/stats")
    public Map<String, Object> stats() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("totalWrites", stats.totalWrites());
        m.put("totalReads", stats.totalReads());
        m.put("errors", stats.totalErrors());
        m.put("currentRate", stats.currentWriteRate());
        m.put("avgLatencyMs", stats.avgWriteLatencyMs());
        m.put("currentReadRate", stats.currentReadRate());
        m.put("avgReadLatencyMs", stats.avgReadLatencyMs());
        m.put("errorsLastSecond", stats.recentErrors());
        m.put("lastError", stats.lastError());
        m.put("simulation", simState());
        m.put("stress", stressState());
        return m;
    }

    @GetMapping("/readings/latest")
    public ResponseEntity<?> latestReadings() {
        try {
            List<Reading> list = new ArrayList<>();
            for (String s : simulator.activeSensors()) {
                store.latest(s).ifPresent(list::add);
            }
            return ResponseEntity.ok(list);
        } catch (Exception e) {
            return ResponseEntity.status(503).body(Map.of("error", "Database unavailable"));
        }
    }

    private Map<String, Object> simState() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("running", simulator.isRunning());
        m.put("sensors", simulator.sensors());
        m.put("rate", simulator.rate());
        m.put("readPct", simulator.readPercent());
        m.put("maxRate", Simulator.MAX_RATE);
        return m;
    }

    private Map<String, Object> stressState() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("running", stress.isRunning());
        m.put("done", stress.done());
        m.put("readsDone", stress.readsDone());
        m.put("target", stress.target());
        m.put("threads", stress.concurrency());
        m.put("readPct", stress.readPercent());
        return m;
    }
}
