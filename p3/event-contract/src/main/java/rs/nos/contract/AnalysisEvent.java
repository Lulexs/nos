package rs.nos.contract;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

/** The RabbitMQ message contract. Contains an inferred result, never an outbox row. */
public record AnalysisEvent(
    @NotNull UUID measurementId,
    @NotBlank @Size(max = 80) String deviceId,
    @NotBlank @Size(max = 80) String matchId,
    @NotBlank @Size(max = 80) String homeTeam,
    @NotBlank @Size(max = 80) String awayTeam,
    @NotNull SensorPosition sensorPosition,
    @NotNull @DecimalMin("0") @DecimalMax("140") Double soundLevel,
    @NotNull Instant timestamp,
    @NotNull EventType eventType,
    @NotBlank @Size(max = 200) String explanation) {
  @JsonIgnore
  @AssertTrue(message = "Teams must differ and soundLevel must be finite")
  public boolean isConsistent() {
    return homeTeam != null
        && awayTeam != null
        && !homeTeam.strip().equalsIgnoreCase(awayTeam.strip())
        && soundLevel != null
        && Double.isFinite(soundLevel);
  }
}
