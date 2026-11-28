package rs.nos.measurement.api;

import java.time.Instant;

public final class TimeRange {
  private TimeRange() {}

  public static void validate(Instant from, Instant to) {
    if (from != null && to != null && !to.isAfter(from)) {
      throw new IllegalArgumentException(
          "to must be after from; from is inclusive, to is exclusive");
    }
  }
}
