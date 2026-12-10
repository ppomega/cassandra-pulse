# Cassandra Pulse

A sample Spring Boot app that puts real load on Cassandra so a monitoring and
notification system has something to watch.

- **Simulation:** fake IoT sensors write temperature readings continuously (rate adjustable from the UI)
- **Read / write mix:** choose what share of operations are reads (0–100%), for both the simulation and the stress test
- **Stress test:** one button floods Cassandra with async reads and writes to spike CPU and memory
- **Live stats:** reads/sec and writes/sec, read and write latency, totals and errors
- **Latest readings:** the current temperature per sensor

## Run

```bash
docker compose up -d --build
```

Cassandra takes 1–2 minutes to become healthy; the simulator starts after it.
Then open **http://localhost:8081**.

## API

| Method | Endpoint | Purpose |
|---|---|---|
| POST | `/api/sim/start` | Start the simulation |
| POST | `/api/sim/stop` | Stop the simulation |
| POST | `/api/sim/config?sensors=3&rate=10&readPct=30` | Change sensors (1–10), total operations/sec (1–1000) and the share of reads (0–100, optional) |
| POST | `/api/stress/start?ops=100000&threads=50&readPct=50` | Start a stress test in the background (`writes=` is still accepted in place of `ops`) |
| POST | `/api/stress/stop` | Cancel the running stress test |
| GET | `/api/stats` | Reads/sec and writes/sec, latency, totals, errors, simulation and stress state |
| GET | `/api/readings/latest` | Latest reading per active sensor |

## Data model

```sql
CREATE TABLE iot.sensor_readings (
  sensor_id   text,
  ts          timestamp,
  temperature double,
  PRIMARY KEY (sensor_id, ts)
) WITH CLUSTERING ORDER BY (ts DESC);
```

The keyspace and table are created automatically on startup.

A **read** fetches a sensor's 10 most recent readings
(`SELECT ... WHERE sensor_id = ? LIMIT 10`), a single-partition slice, which is
the typical IoT dashboard query. The mix is exact and evenly spread: at 25% reads,
every fourth operation is a read.

## Demo scenarios

| Scenario | How | What you see |
|---|---|---|
| Normal traffic | Simulation running at 3 writes/sec | Steady stats, readings update every second |
| Higher load | Drag the rate slider to 500+ | Writes/sec climbs |
| Mixed workload | Set the mix to **50 / 50** or **Read heavy** | Reads/sec and read latency appear beside writes |
| CPU spike | Press **Run stress** | Thousands of ops/sec, latency rises |
| Database down | `docker stop cass` | Errors climb, "Database unavailable", WARN lines in `docker logs iot-simulator` |
| Recovery | `docker start cass` | Writes resume automatically |

## Check the data directly

```bash
docker exec -it cass cqlsh -e "SELECT * FROM iot.sensor_readings WHERE sensor_id='kitchen' LIMIT 5;"
```

## Run without Docker (for development)

Start Cassandra with `docker compose up -d cassandra`, then:

```bash
mvn spring-boot:run
```
