package rs.nos.analysis.persistence;

import static rs.nos.analysis.jooq.tables.Analyses.ANALYSES;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;
import rs.nos.contract.AnalysisEvent;
import rs.nos.contract.EventType;
import rs.nos.contract.SensorPosition;

@Repository
public class AnalysisRepository {
  private final DSLContext dsl;

  public AnalysisRepository(DSLContext dsl) {
    this.dsl = dsl;
  }

  public void insertIfAbsent(AnalysisEvent event) {
    dsl.insertInto(ANALYSES)
        .set(ANALYSES.MEASUREMENT_ID, event.measurementId())
        .set(ANALYSES.DEVICE_ID, event.deviceId())
        .set(ANALYSES.MATCH_ID, event.matchId())
        .set(ANALYSES.HOME_TEAM, event.homeTeam())
        .set(ANALYSES.AWAY_TEAM, event.awayTeam())
        .set(ANALYSES.SENSOR_POSITION, event.sensorPosition().name())
        .set(ANALYSES.SOUND_LEVEL, event.soundLevel())
        .set(ANALYSES.MEASURED_AT, event.timestamp().atOffset(ZoneOffset.UTC))
        .set(ANALYSES.EVENT_TYPE, event.eventType().name())
        .set(ANALYSES.EXPLANATION, event.explanation())
        .onConflict(ANALYSES.MEASUREMENT_ID)
        .doNothing()
        .execute();
  }

  public List<AnalysisEvent> search(
      String deviceId, String matchId, EventType eventType, Instant from, Instant to, int limit) {
    Condition filter = DSL.noCondition();
    if (deviceId != null) filter = filter.and(ANALYSES.DEVICE_ID.eq(deviceId));
    if (matchId != null) filter = filter.and(ANALYSES.MATCH_ID.eq(matchId));
    if (eventType != null) filter = filter.and(ANALYSES.EVENT_TYPE.eq(eventType.name()));
    if (from != null) filter = filter.and(ANALYSES.MEASURED_AT.ge(from.atOffset(ZoneOffset.UTC)));
    if (to != null) filter = filter.and(ANALYSES.MEASURED_AT.lt(to.atOffset(ZoneOffset.UTC)));

    return dsl.selectFrom(ANALYSES)
        .where(filter)
        .orderBy(ANALYSES.MEASURED_AT.desc(), ANALYSES.MEASUREMENT_ID.desc())
        .limit(limit)
        .fetch(
            row ->
                new AnalysisEvent(
                    row.getMeasurementId(),
                    row.getDeviceId(),
                    row.getMatchId(),
                    row.getHomeTeam(),
                    row.getAwayTeam(),
                    SensorPosition.valueOf(row.getSensorPosition()),
                    row.getSoundLevel(),
                    row.getMeasuredAt().toInstant(),
                    EventType.valueOf(row.getEventType()),
                    row.getExplanation()));
  }
}
