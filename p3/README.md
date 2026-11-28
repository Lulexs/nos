# Stadium Monitor

A deliberately small application for learning Docker and Kubernetes: a Python script sends synthetic stadium sound levels, the first service derives a simulated match event, and the second service stores the received analysis.

## Data flow

```text
Python publisher
    │ POST /api/measurements
    ▼
Measurement service :8081
    │ one database transaction
    ├── measurements: original reading and match context
    └── outbox: measurement_id only
            │ scheduled task loads the referenced measurement
            │ applies demo classification and publishes ANALYSIS JSON
            ▼
         RabbitMQ
            │
            ▼
Analysis service :8082
    │ stores the received analysis, deduplicated by measurement_id
    ▼
Separate PostgreSQL database
    └── GET /api/analyses
```

The outbox rows are internal delivery references, **never the published payload**. The second service does not perform classification or access the first database.

Java 25, Spring Boot 3.5.16, PostgreSQL, RabbitMQ, jOOQ, and Flyway. There is no browser or microphone code. Docker Compose runs the full application; Kubernetes is a later project stage.

## Docker Compose

First, create your local credential file:

```bash
cp .env.example .env
```

Fill in all four values in `.env`: `DB_USER`, `DB_PASSWORD`, `RABBITMQ_USER`, and `RABBITMQ_PASSWORD`. `.env` is gitignored and must remain local. Credentials have no defaults in Compose or either service's application configuration. Compose rejects missing or empty values.

From the repository root, with Maven running on JDK 25 (`./mvnw -version`):

```bash
./mvnw verify
docker compose up -d --build
docker compose logs -f measurement-service analysis-service
```

Compose starts five containers: the two Java services, two separate PostgreSQL 17 instances, and RabbitMQ with its management UI. Database users/databases are created automatically, and Flyway creates each service's schema. The Python publisher runs on the host.

Each service has its own small Dockerfile: [measurement-service/Dockerfile](measurement-service/Dockerfile) and [analysis-service/Dockerfile](analysis-service/Dockerfile). Run `./mvnw verify` locally to build the shared contract and both executable JARs, then Compose copies each JAR into a Java 25 runtime image. Each image uses its service directory as the build context. Java 25 is required locally; Maven is provided by the wrapper. After Java changes, run both the Maven command and the Compose command again to rebuild the JARs and images.

`depends_on` starts the database and broker containers before the Java containers, but does not wait for them to be ready. If a service exits because its database is still initializing, `restart: on-failure` retries it. Wait until both services log `Started Application`, then leave the log viewer with Ctrl+C and run:

```bash
python3 scripts/smoke.py
```

Compose uses fixed demo ports and loads credentials from your shell environment or local `.env` file. The services receive them as environment variables. In Kubernetes, the same four variables can be populated from Secrets using `secretKeyRef`; no application change is needed. These values are kept out of tracked configuration files, but runtime environment variables remain accessible to administrators with container access.

| Component | Host address | Credentials supplied through |
| --- | --- | --- |
| Measurement API | http://localhost:8081 | — |
| Analysis API | http://localhost:8082 | — |
| Measurement PostgreSQL | localhost:5433 / measurements | `DB_USER`, `DB_PASSWORD` |
| Analysis PostgreSQL | localhost:5434 / analyses | `DB_USER`, `DB_PASSWORD` |
| RabbitMQ AMQP | localhost:5672 | `RABBITMQ_USER`, `RABBITMQ_PASSWORD` |
| RabbitMQ management UI | http://localhost:15672 | `RABBITMQ_USER`, `RABBITMQ_PASSWORD` |

All published ports bind to localhost. Inside the Compose network, services use DNS names (`measurement-db`, `analysis-db`, `rabbitmq`) and container ports, independently of the host port mappings.

To change host ports, edit the `ports` entries directly in `compose.yaml`. Pass matching URLs to the Python scripts if you change the API ports. Database and broker credentials are initialized only when their data volumes are first created. For existing volumes, supply their existing credentials or explicitly rotate the accounts in PostgreSQL/RabbitMQ; editing `.env` alone does not change stored passwords.

Useful commands:

```bash
docker compose ps
docker compose logs -f measurement-service analysis-service
python3 scripts/publish_measurements.py
docker compose down
```

Named volumes preserve both databases and RabbitMQ data across `down`/`up`. For an intentional full data reset, `docker compose down -v` removes all three volumes.

To run Java services locally while keeping infrastructure in containers:

```bash
docker compose up -d measurement-db analysis-db rabbitmq
```

Wait for the databases and broker to finish startup before launching local Java services. The application defaults match those exposed ports. Before running JARs locally, export the four credential variables; Spring Boot does not automatically read the Compose `.env` file. See below for manual JAR startup and environment overrides.

## Layout

```text
event-contract/             Shared JSON message record and enums; a library, not a service
measurement-service/
  src/main/java/rs/nos/measurement/
    api/                    REST controller, request validation, error responses
    application/            Transactional measurement creation and outbox processing
    domain/                 Measurement record and simulated classifier
    persistence/            jOOQ repositories
    messaging/              JSON publication and RabbitMQ confirmations
    config/                 Broker topology and scheduling
  src/main/resources/
    db/migration/           Flyway SQL migrations
    application.yml
analysis-service/
  src/main/java/rs/nos/analysis/
    api/                    Read/search REST API
    application/            Store/search received analyses
    persistence/            jOOQ repository
    messaging/              RabbitMQ consumer and payload validation
    config/                 Broker topology
  src/main/resources/
    db/migration/
    application.yml
scripts/
  publish_measurements.py    Synthetic device publisher, Python standard library only
  smoke.py                   Live end-to-end test with a real broker
  test-postgres.sh            Integration tests in a disposable PostgreSQL cluster
```

jOOQ generates typed table classes from the Flyway SQL files during Maven's `generate-sources` phase. They live under each service's `target/generated-sources/jooq`; do not edit them. Building requires no running database. Flyway applies the same migrations to each real database when its owning service starts.

## Simulated rules

`soundLevel` represents a synthetic dB value in the range 0–140. Each reading includes the home/away teams and whether its sensor is near the home or away supporters.

| Sound level | HOME_STAND | AWAY_STAND |
| --- | --- | --- |
| Below 95 | NORMAL_PLAY | NORMAL_PLAY |
| 95 to below 110 | HOME_CORNER | AWAY_CORNER |
| 110 or higher | HOME_GOAL | AWAY_GOAL |

These are deliberately fake rules for demonstrating message processing. A sound reading cannot reliably identify a real football event. Every analysis includes an explanation starting with `Demo rule:`. There are no real aggregates or match-state tracking.

## Build and formatting

```bash
./mvnw verify
```

This builds both executable JARs, runs unit tests, and checks Java formatting. Database integration tests are skipped unless `PG_TEST_BASE_URL` is set. To format modified Java sources:

```bash
./mvnw spotless:apply
```

Java uses Google Java Format. Generated jOOQ sources are excluded from formatting checks.

## Local runtime configuration (without application containers)

Use the infrastructure-only Compose command above, or provide two separate PostgreSQL instances and a RabbitMQ broker yourself. PostgreSQL 17 is the recommended container version for the managed Flyway version. Defaults:

| Setting | Measurement service | Analysis service |
| --- | --- | --- |
| HTTP port | 8081 | 8082 |
| PostgreSQL host port | 5433 | 5434 |
| Database | measurements | analyses |
| Database credentials | `DB_USER`, `DB_PASSWORD` (required) | `DB_USER`, `DB_PASSWORD` (required) |
| RabbitMQ address | localhost:5672 | localhost:5672 |
| RabbitMQ credentials | `RABBITMQ_USER`, `RABBITMQ_PASSWORD` (required) | `RABBITMQ_USER`, `RABBITMQ_PASSWORD` (required) |

For manually provisioned infrastructure, use an administrator connection to create the user/database in each respective PostgreSQL instance. Compose performs this initialization automatically. In the first instance:

```sql
CREATE USER your_db_user WITH PASSWORD '<your-db-password>';
CREATE DATABASE measurements OWNER your_db_user;
```

Replace the SQL placeholders with the same credentials you provide through `DB_USER`/`DB_PASSWORD`. In the second instance, create that user and `CREATE DATABASE analyses OWNER your_db_user;`. Flyway creates the tables. RabbitMQ needs your configured user with configure/write/read permissions on `/`; the services declare their own exchanges, bindings, and queues.

Start each JAR in its own terminal, from the repository root:

```bash
java -jar measurement-service/target/measurement-service-0.0.1-SNAPSHOT.jar
```

```bash
java -jar analysis-service/target/analysis-service-0.0.1-SNAPSHOT.jar
```

Environment overrides supported by each service:

| Variable | Purpose |
| --- | --- |
| `SERVER_PORT` | HTTP port |
| `DB_URL` | Full PostgreSQL JDBC URL |
| `DB_USER`, `DB_PASSWORD` | Database credentials |
| `RABBITMQ_HOST`, `RABBITMQ_PORT` | Broker address |
| `RABBITMQ_USER`, `RABBITMQ_PASSWORD` | Broker credentials |

For example:

```bash
DB_URL=jdbc:postgresql://localhost:5433/measurements \
  java -jar measurement-service/target/measurement-service-0.0.1-SNAPSHOT.jar
```

The measurement publisher runs every second and processes up to 20 entries per run. Set `APP_OUTBOX_DELAYMS` to override the millisecond delay or pass `--app.outbox.delay-ms=2000`; pass `--app.outbox.enabled=false` to disable scheduling for diagnostics.

## Publish demo data

Send ten readings at one-second intervals, cycling through 80, 100, and 120 dB:

```bash
python3 scripts/publish_measurements.py
```

Simulate a sensor near the away supporters:

```bash
python3 scripts/publish_measurements.py \
  --device-id away-sensor-1 \
  --sensor-position AWAY_STAND
```

Use your own match context and a fixed level:

```bash
python3 scripts/publish_measurements.py \
  --match-id final-001 \
  --home-team Arsenal \
  --away-team Chelsea \
  --device-id away-sensor-2 \
  --sensor-position AWAY_STAND \
  --sound-level 120 \
  --count 5 \
  --interval 0.5
```

`--count 0` runs until Ctrl+C. `--url` changes the first service's base URL. The script publishes measurements over HTTP, not directly to RabbitMQ. It does not automatically retry a failed POST, since the server may have committed before a connection failed.

## REST APIs and message payload

### Measurement service

`POST /api/measurements` returns **201** with the stored measurement and its generated `id`:

```json
{
  "deviceId": "away-sensor-1",
  "matchId": "derby-001",
  "homeTeam": "Red Star",
  "awayTeam": "Partizan",
  "sensorPosition": "AWAY_STAND",
  "soundLevel": 120,
  "timestamp": "2026-11-15T18:30:00Z"
}
```

A successful response means the measurement **and** its outbox reference are committed. Publishing is asynchronous.

`GET /api/measurements` supports `deviceId`, `matchId`, `from`, `to`, and `limit`:

```bash
curl 'http://localhost:8081/api/measurements?matchId=derby-001&limit=10'
```

### RabbitMQ analysis event

The scheduled publisher loads that measurement and produces:

```json
{
  "measurementId": "ec660edd-0912-4af0-9f05-0dc782830abd",
  "deviceId": "away-sensor-1",
  "matchId": "derby-001",
  "homeTeam": "Red Star",
  "awayTeam": "Partizan",
  "sensorPosition": "AWAY_STAND",
  "soundLevel": 120,
  "timestamp": "2026-11-15T18:30:00Z",
  "eventType": "AWAY_GOAL",
  "explanation": "Demo rule: >=110 dB near a team's supporters suggests a goal for that team."
}
```

`measurementId` is also the stable message identity used for redelivery deduplication. The message goes to durable exchange `stadium.analysis`, routing key `analysis.created`, and queue `stadium.analysis.store`.

### Analysis service

`GET /api/analyses` returns the stored analysis events. Filters: `deviceId`, `matchId`, `eventType`, `from`, `to`, and `limit`.

```bash
curl 'http://localhost:8082/api/analyses?matchId=derby-001&eventType=AWAY_GOAL'
```

Both search APIs return newest first, accept ISO-8601 timestamps, use inclusive `from` and exclusive `to`, and default to a limit of 50 (allowed range: 1–200). The timestamp is the original measurement time. Invalid input returns **400**.

## Delivery guarantees

- Measurement and outbox inserts share a Spring transaction. Failure of either rolls back both.
- The publisher locks one outbox row with `FOR UPDATE ... SKIP LOCKED`, so concurrent service replicas do not process the same locked entry.
- It publishes a persistent **analysis event**, waits for a broker confirmation, checks that it was not returned as unroutable, then deletes the outbox entry within the same database transaction. On failure, the entry remains for retry.
- A crash after broker acceptance but before the database commit may cause redelivery. The second database uses `measurement_id` as its primary key and inserts with `ON CONFLICT DO NOTHING`.
- The consumer acknowledges only after its database write commits. Repeated failures are retried, then dead-lettered to `stadium.analysis.store.dead` for manual inspection/replay.

This is at-least-once delivery with idempotent storage, not a distributed transaction. A publisher transaction briefly holds its database connection while awaiting the broker; the confirmation timeout is five seconds. The rules are deterministic, so retries of a measurement produce the same analysis.

## Tests

```bash
./scripts/test-postgres.sh
```

Requires local PostgreSQL server binaries (`pg_config`, `initdb`, `pg_ctl`), Python 3, and a non-root user. It creates a disposable cluster on port 55432, runs both services' database/HTTP integration tests, and removes the cluster afterward. It does not use your existing PostgreSQL instance. `PG_BIN` and `PG_TEST_PORT` can override the binary directory and port.

Tests cover classification boundaries for both sensor positions, REST validation/search, transactional rollback, enriched message content, rejected/unroutable confirmations, outbox retention/deletion, consumer validation, and duplicate-safe analysis storage. RabbitMQ publishing is mocked in these database tests.

With both services and a real broker running, verify the complete path:

```bash
python3 scripts/smoke.py
```

This inserts five synthetic measurements under a unique match ID and verifies all five event types through the second API. It leaves that demo data in the databases.

Both services expose `/actuator/health/liveness` and `/actuator/health/readiness`. Readiness includes PostgreSQL and RabbitMQ availability; liveness is independent of those external services.
