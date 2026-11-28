package rs.nos.measurement.domain;

import java.time.Instant;
import java.util.UUID;
import rs.nos.contract.SensorPosition;

public record Measurement(
    UUID id,
    String deviceId,
    String matchId,
    String homeTeam,
    String awayTeam,
    SensorPosition sensorPosition,
    double soundLevel,
    Instant timestamp) {}
