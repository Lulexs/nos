package rs.nos.analysis.messaging;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import jakarta.validation.Validation;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import rs.nos.analysis.application.AnalysisService;
import rs.nos.contract.AnalysisEvent;
import rs.nos.contract.EventType;
import rs.nos.contract.SensorPosition;

class AnalysisConsumerTest {
  @Test
  void acceptsAnalysisButRejectsRawOutboxRowsAndMalformedMessages() throws Exception {
    var service = mock(AnalysisService.class);
    var json = JsonMapper.builder().addModule(new JavaTimeModule()).build();
    try (var factory = Validation.buildDefaultValidatorFactory()) {
      var consumer = new AnalysisConsumer(service, json, factory.getValidator());
      var event =
          new AnalysisEvent(
              UUID.randomUUID(),
              "sensor-1",
              "match-1",
              "Red Star",
              "Partizan",
              SensorPosition.HOME_STAND,
              120.0,
              Instant.EPOCH,
              EventType.HOME_GOAL,
              "Demo rule: home goal.");

      consumer.receive(json.writeValueAsBytes(event));
      verify(service).store(event);
      assertThatThrownBy(() -> consumer.receive("invalid json".getBytes()))
          .isInstanceOf(AmqpRejectAndDontRequeueException.class);
      var rawOutboxRow = "{\"measurementId\":\"" + event.measurementId() + "\"}";
      assertThatThrownBy(() -> consumer.receive(rawOutboxRow.getBytes()))
          .isInstanceOf(AmqpRejectAndDontRequeueException.class);
      verifyNoMoreInteractions(service);
    }
  }
}
