package rs.nos.measurement.domain;

import org.springframework.stereotype.Component;
import rs.nos.contract.AnalysisEvent;
import rs.nos.contract.EventType;
import rs.nos.contract.SensorPosition;

/** Deliberately simulated rules, not a real acoustic football-event detector. */
@Component
public class StadiumClassifier {
  public AnalysisEvent analyze(Measurement measurement) {
    boolean homeStand = measurement.sensorPosition() == SensorPosition.HOME_STAND;
    EventType type;
    String explanation;

    if (measurement.soundLevel() >= 110) {
      type = homeStand ? EventType.HOME_GOAL : EventType.AWAY_GOAL;
      explanation = "Demo rule: >=110 dB near a team's supporters suggests a goal for that team.";
    } else if (measurement.soundLevel() >= 95) {
      type = homeStand ? EventType.HOME_CORNER : EventType.AWAY_CORNER;
      explanation =
          "Demo rule: 95–110 dB near a team's supporters suggests a corner for that team.";
    } else {
      type = EventType.NORMAL_PLAY;
      explanation = "Demo rule: <95 dB suggests normal play.";
    }

    return new AnalysisEvent(
        measurement.id(),
        measurement.deviceId(),
        measurement.matchId(),
        measurement.homeTeam(),
        measurement.awayTeam(),
        measurement.sensorPosition(),
        measurement.soundLevel(),
        measurement.timestamp(),
        type,
        explanation);
  }
}
