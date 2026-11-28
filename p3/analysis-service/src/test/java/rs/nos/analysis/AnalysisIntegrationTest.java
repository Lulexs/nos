package rs.nos.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static rs.nos.analysis.jooq.tables.Analyses.ANALYSES;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.UUID;
import org.jooq.DSLContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import rs.nos.analysis.messaging.AnalysisConsumer;
import rs.nos.contract.AnalysisEvent;
import rs.nos.contract.EventType;
import rs.nos.contract.SensorPosition;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.rabbitmq.dynamic=false",
      "spring.rabbitmq.listener.simple.auto-startup=false"
    })
@EnabledIfEnvironmentVariable(named = "PG_TEST_BASE_URL", matches = ".+")
class AnalysisIntegrationTest {
  @Autowired DSLContext dsl;
  @Autowired AnalysisConsumer consumer;
  @Autowired ObjectMapper json;
  @Autowired TestRestTemplate http;

  @DynamicPropertySource
  static void database(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", () -> System.getenv("PG_TEST_BASE_URL") + "/analyses");
    registry.add("spring.datasource.username", () -> "stadium");
    registry.add("spring.datasource.password", () -> "stadium");
    // Isolated tests do not need credentials from the developer's environment.
    registry.add("spring.rabbitmq.username", () -> "test");
    registry.add("spring.rabbitmq.password", () -> "test");
  }

  @BeforeEach
  void clean() {
    dsl.deleteFrom(ANALYSES).execute();
  }

  @Test
  void storesReceivedAnalysisOnlyOnceAndSupportsFilters() throws Exception {
    var event =
        new AnalysisEvent(
            UUID.randomUUID(),
            "sensor-1",
            "match-1",
            "Red Star",
            "Partizan",
            SensorPosition.AWAY_STAND,
            120.0,
            Instant.EPOCH,
            EventType.AWAY_GOAL,
            "Demo rule: away goal.");
    consumer.receive(json.writeValueAsBytes(event));
    consumer.receive(json.writeValueAsBytes(event));

    assertThat(dsl.fetchCount(ANALYSES)).isEqualTo(1);
    var result =
        http.getForEntity(
            "/api/analyses?matchId=match-1&deviceId=sensor-1&eventType=AWAY_GOAL",
            AnalysisEvent[].class);
    assertThat(result.getBody()).containsExactly(event);
    assertThat(
            http.getForEntity("/api/analyses?eventType=HOME_GOAL", AnalysisEvent[].class).getBody())
        .isEmpty();
    assertThat(http.getForEntity("/api/analyses?matchId=other", AnalysisEvent[].class).getBody())
        .isEmpty();
    assertThat(http.getForEntity("/api/analyses?limit=201", String.class).getStatusCode().value())
        .isEqualTo(400);
    assertThat(
            http.getForEntity(
                    "/api/analyses?from=2026-01-02T00:00:00Z&to=2026-01-01T00:00:00Z", String.class)
                .getStatusCode()
                .value())
        .isEqualTo(400);
  }
}
