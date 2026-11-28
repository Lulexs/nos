package rs.nos.measurement.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import rs.nos.measurement.domain.StadiumClassifier;
import rs.nos.measurement.messaging.AnalysisPublisher;
import rs.nos.measurement.persistence.OutboxRepository;

@Component
public class OutboxProcessor {
  private static final Logger log = LoggerFactory.getLogger(OutboxProcessor.class);
  private final OutboxRepository outbox;
  private final StadiumClassifier classifier;
  private final AnalysisPublisher publisher;
  private final TransactionTemplate transaction;

  public OutboxProcessor(
      OutboxRepository outbox,
      StadiumClassifier classifier,
      AnalysisPublisher publisher,
      TransactionTemplate transaction) {
    this.outbox = outbox;
    this.classifier = classifier;
    this.publisher = publisher;
    this.transaction = transaction;
  }

  @Scheduled(
      fixedDelayString = "${app.outbox.delay-ms:1000}",
      initialDelayString = "${app.outbox.delay-ms:1000}")
  public void processPending() {
    for (int i = 0; i < 20; i++) {
      try {
        boolean sent = Boolean.TRUE.equals(transaction.execute(status -> publishNext()));
        if (!sent) return;
      } catch (Exception error) {
        log.warn(
            "Analysis delivery failed; outbox entry retained for retry: {}", error.getMessage());
        return;
      }
    }
  }

  private boolean publishNext() {
    var measurement = outbox.lockNextMeasurement();
    if (measurement.isEmpty()) {
      return false;
    }

    // Read the measurement and publish its analysis; the outbox holds only the reference.
    publisher.publish(classifier.analyze(measurement.get()));
    outbox.delete(measurement.get().id());
    return true;
  }
}
