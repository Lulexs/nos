package rs.nos.measurement.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import rs.nos.measurement.application.MeasurementService;
import rs.nos.measurement.domain.Measurement;

@RestController
@RequestMapping("/api/measurements")
public class MeasurementController {
  private final MeasurementService service;

  public MeasurementController(MeasurementService service) {
    this.service = service;
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public Measurement create(@Valid @RequestBody CreateMeasurementRequest request) {
    return service.create(request);
  }

  @GetMapping
  public List<Measurement> search(
      @RequestParam(required = false) String deviceId,
      @RequestParam(required = false) String matchId,
      @RequestParam(required = false) Instant from,
      @RequestParam(required = false) Instant to,
      @RequestParam(defaultValue = "50") @Min(1) @Max(200) int limit) {
    return service.search(deviceId, matchId, from, to, limit);
  }
}
