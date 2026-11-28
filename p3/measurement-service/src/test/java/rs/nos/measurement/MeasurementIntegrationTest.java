package rs.nos.measurement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static rs.nos.measurement.jooq.tables.Measurements.MEASUREMENTS;
import static rs.nos.measurement.jooq.tables.Outbox.OUTBOX;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.Map;
import org.jooq.DSLContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import rs.nos.contract.AnalysisEvent;
import rs.nos.contract.EventType;
import rs.nos.contract.SensorPosition;
import rs.nos.measurement.api.CreateMeasurementRequest;
import rs.nos.measurement.application.MeasurementService;
import rs.nos.measurement.application.OutboxProcessor;
import rs.nos.measurement.domain.Measurement;
import rs.nos.measurement.persistence.OutboxRepository;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"spring.rabbitmq.dynamic=false", "app.outbox.enabled=false"})
@EnabledIfEnvironmentVariable(named = "PG_TEST_BASE_URL", matches = ".+")
class MeasurementIntegrationTest {
  private static final Instant TIME = Instant.parse("2026-01-01T12:00:00Z");
  @Autowired TestRestTemplate http;
  @Autowired DSLContext dsl;
  @Autowired ObjectMapper json;
  @Autowired MeasurementService service;
  @Autowired OutboxProcessor processor;
  @MockitoBean RabbitTemplate rabbit;
  @MockitoSpyBean OutboxRepository outbox;

  @DynamicPropertySource
  static void database(DynamicPropertyRegistry registry) {
    registry.add(
        "spring.datasource.url", () -> System.getenv("PG_TEST_BASE_URL") + "/measurements");
    registry.add("spring.datasource.username", () -> "stadium");
    registry.add("spring.datasource.password", () -> "stadium");
    // Isolated tests do not need credentials from the developer's environment.
    registry.add("spring.rabbitmq.username", () -> "test");
    registry.add("spring.rabbitmq.password", () -> "test");
  }

  @BeforeEach
  void clean() {
    dsl.deleteFrom(OUTBOX).execute();
    dsl.deleteFrom(MEASUREMENTS).execute();
  }

  @Test
  void storesMeasurementAndOnlyItsIdInOutboxAndSupportsSearch() {
    var response =
        http.postForEntity(
            "/api/measurements", request(SensorPosition.HOME_STAND, 120), Measurement.class);

    assertThat(response.getStatusCode().value()).isEqualTo(201);
    var saved = response.getBody();
    assertThat(dsl.fetchCount(MEASUREMENTS)).isEqualTo(1);
    assertThat(dsl.selectFrom(OUTBOX).fetchSingle().getMeasurementId()).isEqualTo(saved.id());
    assertThat(OUTBOX.fields()).hasSize(1);

    var found =
        http.getForEntity(
            "/api/measurements?deviceId=sensor-1&matchId=match-1", Measurement[].class);
    assertThat(found.getBody()).containsExactly(saved);
    assertThat(http.getForEntity("/api/measurements?matchId=other", Measurement[].class).getBody())
        .isEmpty();
    assertThat(
            http.getForEntity("/api/measurements?to=2026-01-01T12:00:00Z", Measurement[].class)
                .getBody())
        .isEmpty();
    assertThat(http.getForEntity("/api/measurements?limit=0", String.class).getStatusCode().value())
        .isEqualTo(400);
    assertThat(
            http.getForEntity(
                    "/api/measurements?from=2026-01-02T00:00:00Z&to=2026-01-01T00:00:00Z",
                    String.class)
                .getStatusCode()
                .value())
        .isEqualTo(400);
  }

  @Test
  void rejectsMissingFieldsAndInvalidLevels() {
    assertThat(
            http.postForEntity(
                    "/api/measurements", request(SensorPosition.HOME_STAND, 141), String.class)
                .getStatusCode()
                .value())
        .isEqualTo(400);
    assertThat(
            http.postForEntity("/api/measurements", Map.of("deviceId", "sensor-1"), String.class)
                .getStatusCode()
                .value())
        .isEqualTo(400);
    var identicalTeams =
        new CreateMeasurementRequest(
            "sensor-1", "match-1", "Home", " home ", SensorPosition.HOME_STAND, 80.0, TIME);
    assertThat(
            http.postForEntity("/api/measurements", identicalTeams, String.class)
                .getStatusCode()
                .value())
        .isEqualTo(400);
    assertThat(dsl.fetchCount(MEASUREMENTS)).isZero();
    assertThat(dsl.fetchCount(OUTBOX)).isZero();
  }

  @Test
  void rollsBackMeasurementWhenOutboxInsertFails() {
    doThrow(new IllegalStateException("Simulated outbox failure")).when(outbox).insert(any());

    assertThatThrownBy(() -> service.create(request(SensorPosition.HOME_STAND, 120)))
        .isInstanceOf(IllegalStateException.class);
    assertThat(dsl.fetchCount(MEASUREMENTS)).isZero();
    assertThat(dsl.fetchCount(OUTBOX)).isZero();
  }

  @Test
  void publishesEnrichedAnalysisAndRetainsOutboxUntilRoutedAndConfirmed() {
    var saved = service.create(request(SensorPosition.AWAY_STAND, 120));
    doAnswer(
            invocation -> {
              CorrelationData correlation = invocation.getArgument(3);
              correlation.getFuture().complete(new CorrelationData.Confirm(false, "test nack"));
              return null;
            })
        .when(rabbit)
        .send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));
    processor.processPending();
    assertThat(dsl.fetchCount(OUTBOX)).isEqualTo(1);

    doAnswer(
            invocation -> {
              CorrelationData correlation = invocation.getArgument(3);
              Message message = invocation.getArgument(2);
              correlation.setReturned(
                  new ReturnedMessage(
                      message, 312, "NO_ROUTE", "stadium.analysis", "analysis.created"));
              correlation.getFuture().complete(new CorrelationData.Confirm(true, null));
              return null;
            })
        .when(rabbit)
        .send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));
    processor.processPending();
    assertThat(dsl.fetchCount(OUTBOX)).isEqualTo(1);

    doAnswer(
            invocation -> {
              Message message = invocation.getArgument(2);
              var event = json.readValue(message.getBody(), AnalysisEvent.class);
              assertThat(event.measurementId()).isEqualTo(saved.id());
              assertThat(event.eventType()).isEqualTo(EventType.AWAY_GOAL);
              assertThat(event.homeTeam()).isEqualTo("Red Star");
              assertThat(event.awayTeam()).isEqualTo("Partizan");
              assertThat(event.sensorPosition()).isEqualTo(SensorPosition.AWAY_STAND);
              assertThat(event.explanation()).startsWith("Demo rule:");
              assertThat(message.getMessageProperties().getMessageId())
                  .isEqualTo(saved.id().toString());
              CorrelationData correlation = invocation.getArgument(3);
              correlation.getFuture().complete(new CorrelationData.Confirm(true, null));
              return null;
            })
        .when(rabbit)
        .send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));
    processor.processPending();

    assertThat(dsl.fetchCount(OUTBOX)).isZero();
    assertThat(dsl.fetchCount(MEASUREMENTS)).isEqualTo(1);
  }

  private CreateMeasurementRequest request(SensorPosition position, double level) {
    return new CreateMeasurementRequest(
        "sensor-1", "match-1", "Red Star", "Partizan", position, level, TIME);
  }
}
