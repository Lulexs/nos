package rs.nos.analysis.application;

import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import rs.nos.analysis.api.TimeRange;
import rs.nos.analysis.persistence.AnalysisRepository;
import rs.nos.contract.AnalysisEvent;
import rs.nos.contract.EventType;

@Service
public class AnalysisService {
  private final AnalysisRepository repository;

  public AnalysisService(AnalysisRepository repository) {
    this.repository = repository;
  }

  public void store(AnalysisEvent event) {
    repository.insertIfAbsent(event);
  }

  public List<AnalysisEvent> search(
      String deviceId, String matchId, EventType eventType, Instant from, Instant to, int limit) {
    TimeRange.validate(from, to);
    return repository.search(deviceId, matchId, eventType, from, to, limit);
  }
}
