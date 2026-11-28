package rs.nos.measurement.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.concurrent.TimeUnit;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import rs.nos.contract.AnalysisEvent;
import rs.nos.measurement.config.RabbitTopology;

@Component
public class AnalysisPublisher {
  private final RabbitTemplate rabbit;
  private final ObjectMapper json;

  public AnalysisPublisher(RabbitTemplate rabbit, ObjectMapper json) {
    this.rabbit = rabbit;
    this.json = json;
  }

  public void publish(AnalysisEvent event) {
    var correlation = new CorrelationData(event.measurementId().toString());
    var message =
        MessageBuilder.withBody(serialize(event))
            .setContentType(MessageProperties.CONTENT_TYPE_JSON)
            .setMessageId(event.measurementId().toString())
            .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
            .build();

    rabbit.send(RabbitTopology.EXCHANGE, RabbitTopology.ROUTING_KEY, message, correlation);
    try {
      var confirm = correlation.getFuture().get(5, TimeUnit.SECONDS);
      if (!confirm.isAck() || correlation.getReturned() != null) {
        throw new IllegalStateException("Analysis was not routed and confirmed by RabbitMQ");
      }
    } catch (InterruptedException error) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Interrupted while confirming analysis", error);
    } catch (Exception error) {
      throw new IllegalStateException("Could not confirm analysis delivery", error);
    }
  }

  private byte[] serialize(AnalysisEvent event) {
    try {
      return json.writeValueAsBytes(event);
    } catch (JsonProcessingException error) {
      throw new IllegalStateException("Could not serialize analysis", error);
    }
  }
}
