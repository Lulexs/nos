package rs.nos.measurement.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import rs.nos.contract.EventType;
import rs.nos.contract.SensorPosition;

class StadiumClassifierTest {
  private final StadiumClassifier classifier = new StadiumClassifier();

  @ParameterizedTest
  @CsvSource({
    "HOME_STAND, 0, NORMAL_PLAY",
    "AWAY_STAND, 94.99, NORMAL_PLAY",
    "HOME_STAND, 95, HOME_CORNER",
    "AWAY_STAND, 95, AWAY_CORNER",
    "HOME_STAND, 109.99, HOME_CORNER",
    "AWAY_STAND, 109.99, AWAY_CORNER",
    "HOME_STAND, 110, HOME_GOAL",
    "AWAY_STAND, 110, AWAY_GOAL",
    "HOME_STAND, 140, HOME_GOAL"
  })
  void classifiesUsingSoundAndSensorPosition(
      SensorPosition position, double level, EventType expected) {
    var measurement =
        new Measurement(
            UUID.randomUUID(),
            "sensor-1",
            "match-1",
            "Red Star",
            "Partizan",
            position,
            level,
            Instant.EPOCH);
    var event = classifier.analyze(measurement);

    assertThat(event.eventType()).isEqualTo(expected);
    assertThat(event.measurementId()).isEqualTo(measurement.id());
    assertThat(event.homeTeam()).isEqualTo("Red Star");
    assertThat(event.awayTeam()).isEqualTo("Partizan");
    assertThat(event.soundLevel()).isEqualTo(level);
    assertThat(event.timestamp()).isEqualTo(Instant.EPOCH);
    assertThat(event.explanation()).startsWith("Demo rule:");
  }
}
