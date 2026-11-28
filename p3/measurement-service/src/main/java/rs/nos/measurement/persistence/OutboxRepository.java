package rs.nos.measurement.persistence;

import static rs.nos.measurement.jooq.tables.Measurements.MEASUREMENTS;
import static rs.nos.measurement.jooq.tables.Outbox.OUTBOX;

import java.util.Optional;
import java.util.UUID;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;
import rs.nos.measurement.domain.Measurement;

@Repository
public class OutboxRepository {
  private final DSLContext dsl;

  public OutboxRepository(DSLContext dsl) {
    this.dsl = dsl;
  }

  public void insert(UUID measurementId) {
    dsl.insertInto(OUTBOX).set(OUTBOX.MEASUREMENT_ID, measurementId).execute();
  }

  /** Must be called inside the transaction that publishes and removes the entry. */
  public Optional<Measurement> lockNextMeasurement() {
    return dsl.select(MEASUREMENTS.fields())
        .from(OUTBOX)
        .join(MEASUREMENTS)
        .on(MEASUREMENTS.ID.eq(OUTBOX.MEASUREMENT_ID))
        .orderBy(MEASUREMENTS.MEASURED_AT, MEASUREMENTS.ID)
        .limit(1)
        .forUpdate()
        .of(OUTBOX)
        .skipLocked()
        .fetchOptional(MeasurementRepository::map);
  }

  public void delete(UUID measurementId) {
    dsl.deleteFrom(OUTBOX).where(OUTBOX.MEASUREMENT_ID.eq(measurementId)).execute();
  }
}
