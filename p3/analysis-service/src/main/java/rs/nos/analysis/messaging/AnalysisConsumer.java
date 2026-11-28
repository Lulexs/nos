package rs.nos.analysis.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validator;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import rs.nos.analysis.application.AnalysisService;
import rs.nos.analysis.config.RabbitTopology;
import rs.nos.contract.AnalysisEvent;

@Component
public class AnalysisConsumer {
  private final AnalysisService service;
  private final ObjectMapper json;
  private final Validator validator;

  public AnalysisConsumer(AnalysisService service, ObjectMapper json, Validator validator) {
    this.service = service;
    this.json = json;
    this.validator = validator;
  }

  @RabbitListener(queues = RabbitTopology.QUEUE)
  public void receive(byte[] payload) {
    final AnalysisEvent event;
    try {
      event = json.readValue(payload, AnalysisEvent.class);
      if (event == null || !validator.validate(event).isEmpty()) {
        throw new IllegalArgumentException("Invalid analysis event");
      }
    } catch (Exception error) {
      throw new AmqpRejectAndDontRequeueException("Malformed analysis message", error);
    }

    // A successful database commit precedes the listener's automatic acknowledgement.
    service.store(event);
  }
}
