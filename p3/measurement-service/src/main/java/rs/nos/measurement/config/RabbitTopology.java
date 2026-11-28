package rs.nos.measurement.config;

import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitTopology {
  public static final String EXCHANGE = "stadium.analysis";
  public static final String QUEUE = "stadium.analysis.store";
  public static final String ROUTING_KEY = "analysis.created";

  @Bean
  Declarables analysisTopology() {
    var exchange = new DirectExchange(EXCHANGE, true, false);
    var deadExchange = new DirectExchange(EXCHANGE + ".dead", true, false);
    var queue =
        QueueBuilder.durable(QUEUE)
            .deadLetterExchange(EXCHANGE + ".dead")
            .deadLetterRoutingKey("failed")
            .build();
    var deadQueue = QueueBuilder.durable(QUEUE + ".dead").build();

    return new Declarables(
        exchange,
        deadExchange,
        queue,
        deadQueue,
        BindingBuilder.bind(queue).to(exchange).with(ROUTING_KEY),
        BindingBuilder.bind(deadQueue).to(deadExchange).with("failed"));
  }
}
