package rs.nos.analysis.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import rs.nos.analysis.application.AnalysisService;
import rs.nos.contract.AnalysisEvent;
import rs.nos.contract.EventType;

@RestController
@RequestMapping("/api/analyses")
public class AnalysisController {
  private final AnalysisService service;

  public AnalysisController(AnalysisService service) {
    this.service = service;
  }

  @GetMapping
  public List<AnalysisEvent> search(
      @RequestParam(required = false) String deviceId,
      @RequestParam(required = false) String matchId,
      @RequestParam(required = false) EventType eventType,
      @RequestParam(required = false) Instant from,
      @RequestParam(required = false) Instant to,
      @RequestParam(defaultValue = "50") @Min(1) @Max(200) int limit) {
    return service.search(deviceId, matchId, eventType, from, to, limit);
  }
}
