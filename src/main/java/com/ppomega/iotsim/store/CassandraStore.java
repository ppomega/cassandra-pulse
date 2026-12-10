package com.ppomega.iotsim.store;

import com.datastax.oss.driver.api.core.CqlSession;
import com.datastax.oss.driver.api.core.cql.AsyncResultSet;
import com.datastax.oss.driver.api.core.cql.PreparedStatement;
import com.datastax.oss.driver.api.core.cql.Row;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.CompletionStage;

/**
 * All Cassandra access lives here: creates the keyspace/table on startup,
 * then exposes a fast async insert, an async "recent readings" read and a
 * "latest reading" query.
 */
@Component
public class CassandraStore {

    private static final Logger log = LoggerFactory.getLogger(CassandraStore.class);

    private final CqlSession session;
    private final PreparedStatement insert;
    private final PreparedStatement latest;
    private final PreparedStatement recent;

    /** Rows fetched by each simulated read. */
    public static final int RECENT_LIMIT = 10;

    public CassandraStore(CqlSession session) {
        this.session = session;

        session.execute("""
                CREATE KEYSPACE IF NOT EXISTS iot
                WITH replication = {'class': 'SimpleStrategy', 'replication_factor': 1}
                """);
        session.execute("""
                CREATE TABLE IF NOT EXISTS iot.sensor_readings (
                    sensor_id   text,
                    ts          timestamp,
                    temperature double,
                    PRIMARY KEY (sensor_id, ts)
                ) WITH CLUSTERING ORDER BY (ts DESC)
                """);

        this.insert = session.prepare(
                "INSERT INTO iot.sensor_readings (sensor_id, ts, temperature) VALUES (?, ?, ?)");
        this.latest = session.prepare(
                "SELECT sensor_id, ts, temperature FROM iot.sensor_readings WHERE sensor_id = ? LIMIT 1");

        this.recent = session.prepare(
                "SELECT sensor_id, ts, temperature FROM iot.sensor_readings WHERE sensor_id = ? LIMIT "
                        + RECENT_LIMIT);

        log.info("Cassandra schema ready (keyspace iot, table sensor_readings)");
    }

    public CompletionStage<AsyncResultSet> insertAsync(String sensor, Instant ts, double temperature) {
        return session.executeAsync(insert.bind(sensor, ts, temperature));
    }

    /** Typical IoT read: the most recent readings of one sensor (a single-partition slice). */
    public CompletionStage<AsyncResultSet> recentAsync(String sensor) {
        return session.executeAsync(recent.bind(sensor));
    }

    public Optional<Reading> latest(String sensor) {
        Row row = session.execute(latest.bind(sensor)).one();
        if (row == null) return Optional.empty();
        return Optional.of(new Reading(row.getString("sensor_id"),
                row.getDouble("temperature"), row.getInstant("ts")));
    }
}
