package rs.nos.measurement.persistence;

import static rs.nos.measurement.jooq.tables.Measurements.MEASUREMENTS;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;
import rs.nos.contract.SensorPosition;
import rs.nos.measurement.domain.Measurement;

@Repository
public class MeasurementRepository {
  private final DSLContext dsl;

  public MeasurementRepository(DSLContext dsl) {
    this.dsl = dsl;
  }

  public static Measurement map(Record row) {
    return new Measurement(
        row.get(MEASUREMENTS.ID),
        row.get(MEASUREMENTS.DEVICE_ID),
        row.get(MEASUREMENTS.MATCH_ID),
        row.get(MEASUREMENTS.HOME_TEAM),
        row.get(MEASUREMENTS.AWAY_TEAM),
        SensorPosition.valueOf(row.get(MEASUREMENTS.SENSOR_POSITION)),
        row.get(MEASUREMENTS.SOUND_LEVEL),
        row.get(MEASUREMENTS.MEASURED_AT).toInstant());
  }

  public void insert(Measurement measurement) {
    dsl.insertInto(MEASUREMENTS)
        .set(MEASUREMENTS.ID, measurement.id())
        .set(MEASUREMENTS.DEVICE_ID, measurement.deviceId())
        .set(MEASUREMENTS.MATCH_ID, measurement.matchId())
        .set(MEASUREMENTS.HOME_TEAM, measurement.homeTeam())
        .set(MEASUREMENTS.AWAY_TEAM, measurement.awayTeam())
        .set(MEASUREMENTS.SENSOR_POSITION, measurement.sensorPosition().name())
        .set(MEASUREMENTS.SOUND_LEVEL, measurement.soundLevel())
        .set(MEASUREMENTS.MEASURED_AT, measurement.timestamp().atOffset(ZoneOffset.UTC))
        .execute();
  }

  public List<Measurement> search(
      String deviceId, String matchId, Instant from, Instant to, int limit) {
    Condition filter = DSL.noCondition();
    if (deviceId != null) filter = filter.and(MEASUREMENTS.DEVICE_ID.eq(deviceId));
    if (matchId != null) filter = filter.and(MEASUREMENTS.MATCH_ID.eq(matchId));
    if (from != null)
      filter = filter.and(MEASUREMENTS.MEASURED_AT.ge(from.atOffset(ZoneOffset.UTC)));
    if (to != null) filter = filter.and(MEASUREMENTS.MEASURED_AT.lt(to.atOffset(ZoneOffset.UTC)));

    return dsl.selectFrom(MEASUREMENTS)
        .where(filter)
        .orderBy(MEASUREMENTS.MEASURED_AT.desc(), MEASUREMENTS.ID.desc())
        .limit(limit)
        .fetch(MeasurementRepository::map);
  }
}
