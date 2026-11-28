package rs.nos.measurement.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rs.nos.measurement.api.CreateMeasurementRequest;
import rs.nos.measurement.api.TimeRange;
import rs.nos.measurement.domain.Measurement;
import rs.nos.measurement.persistence.MeasurementRepository;
import rs.nos.measurement.persistence.OutboxRepository;

@Service
public class MeasurementService {
  private final MeasurementRepository measurements;
  private final OutboxRepository outbox;

  public MeasurementService(MeasurementRepository measurements, OutboxRepository outbox) {
    this.measurements = measurements;
    this.outbox = outbox;
  }

  @Transactional
  public Measurement create(CreateMeasurementRequest request) {
    var measurement =
        new Measurement(
            UUID.randomUUID(),
            request.deviceId(),
            request.matchId(),
            request.homeTeam(),
            request.awayTeam(),
            request.sensorPosition(),
            request.soundLevel(),
            request.timestamp());
    measurements.insert(measurement);
    outbox.insert(measurement.id());
    return measurement;
  }

  public List<Measurement> search(
      String deviceId, String matchId, Instant from, Instant to, int limit) {
    TimeRange.validate(from, to);
    return measurements.search(deviceId, matchId, from, to, limit);
  }
}
