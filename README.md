# Gym CRM - Docker Deployment Guide

Runs the whole Gym CRM microservices system with Docker Compose: the main REST API, the trainer
workload service, Eureka service discovery, the ActiveMQ message broker, PostgreSQL (main app) and
MongoDB (workload service). Maven runs inside the image builds,
so you don't need a local JDK.

## Services

| Compose service | Container | Host port | Built from | Spring profile | Storage |
|---|---|---|---|---|---|
| `postgres` | `gym-crm-postgres` | not published (5432 on the compose network only) | `postgres:16-alpine` | - | Docker volume `postgres_data` |
| `activemq` | `gym-crm-activemq` | 61616 (OpenWire) and 8161 (web console), `127.0.0.1` only | `apache/activemq-classic:6.1.3` | - | Docker volume `activemq_data` (KahaDB, persistent messages) |
| `mongo` | `gym-crm-mongo` | 27017 (`127.0.0.1` only) | `mongo:8.0` | - | Docker volume `mongo_data` (database `trainer_workload`) |
| `eureka-server` | `gym-crm-eureka` | 8761 (`127.0.0.1` only) | `gym-crm-eureka-server/Dockerfile` (context: module dir) | `docker` | - |
| `trainer-workload-service` | `gym-crm-workload` | 8083 (`127.0.0.1` only) | `trainer-workload-service/Dockerfile` (context: repo root) | `docker` | MongoDB (`mongo` service) |
| `app` | `gym-crm-app` | 8085 | `gym-crm-main/Dockerfile` (context: repo root) | `dev` | PostgreSQL |
| `mongo-express` (optional, Compose profile `tools`) | `gym-crm-mongo-express` | 8081 (`127.0.0.1` only) | `mongo-express:1.0.2` | - | - (read-only web GUI for `mongo`) |

The app and workload images are built from the repository root because both depend on the
shared `gym-crm-common-security` module (JWT service, auth filter, base security config).

Startup order is enforced with health checks:
`postgres` + `eureka-server` + `activemq` + `mongo` → `trainer-workload-service` → `app`.
A cold start takes about 1-2 minutes.

Eureka (8761), the workload service (8083), ActiveMQ (61616, 8161) and MongoDB (27017) are internal. They are published on the host's
loopback interface only (`127.0.0.1`), for health checks and debugging; other machines on the
network can't reach them. Only the app (8085) listens on all interfaces.

## 1. Prerequisites

- Docker with Compose v2 (the `docker compose` command)
- A `.env` file in the repository root:

```bash
JWT_SECRET=<random string, at least 32 characters>
APP_JWT_SERVICE_PASSWORD=<random string>
EUREKA_USERNAME=eureka
EUREKA_PASSWORD=<random string, URL-safe>
ACTIVEMQ_USERNAME=gymcrm
ACTIVEMQ_PASSWORD=<random string, letters and digits only>
MONGO_USERNAME=gymcrm
MONGO_PASSWORD=<random string, URL-safe>
```

Generate values with, for example, `openssl rand -base64 48`. For `EUREKA_PASSWORD` strip the
characters that aren't URL-safe, since it ends up in the clients' Eureka URL:
`openssl rand -base64 24 | tr -d '/+='`. The same command works for `ACTIVEMQ_PASSWORD`: the broker
image writes it into its config files with `sed`, so it must not contain `/`, `&` or `\`. And for
`MONGO_PASSWORD`, which ends up in the workload service's `MONGODB_URI`.

| Variable | Used by | Why it matters |
|---|---|---|
| `JWT_SECRET` | `app`, `trainer-workload-service` | The app signs service-to-service tokens with it, and the workload service verifies them. **Both containers must get the same value**, otherwise every workload summary read is rejected (`503` on `GET /api/trainers/{username}/workload`). Notifications go through ActiveMQ and don't use it. |
| `EUREKA_USERNAME`, `EUREKA_PASSWORD` | `eureka-server`, `app`, `trainer-workload-service` | HTTP Basic credentials of the Eureka registry and dashboard. Eureka refuses to start without them; Compose builds each client's `EUREKA_URL` (`http://user:password@eureka-server:8761/eureka/`) from them. |
| `ACTIVEMQ_USERNAME`, `ACTIVEMQ_PASSWORD` | `activemq`, `app`, `trainer-workload-service` | The broker only accepts connections with these credentials (its `simpleAuthenticationPlugin` is switched on), The web console and Jolokia log in as `admin` with `ACTIVEMQ_PASSWORD` (the image grants the console's `admins` role only to a user named `admin`). Without them anyone who can reach port 61616 could publish fake workload messages. |
| `MONGO_USERNAME`, `MONGO_PASSWORD` | `mongo`, `trainer-workload-service` | Root user of MongoDB, created on the **first** start of the `mongo_data` volume (changing them later has no effect until the volume is removed). Compose builds the workload service's `MONGODB_URI` (`mongodb://user:password@mongo:27017/trainer_workload?authSource=admin`) from them. |
| `APP_JWT_SERVICE_PASSWORD` | `trainer-workload-service` | Mapped to `app.jwt.service-password`. It currently authenticates nothing: service calls are accepted on the JWT signature (shared `JWT_SECRET`) alone, and the service starts without it. Set it anyway, since `docker-compose.yml` passes it through. |

`JWT_SECRET`, `EUREKA_USERNAME`, `EUREKA_PASSWORD`, `ACTIVEMQ_USERNAME`, `ACTIVEMQ_PASSWORD`,
`MONGO_USERNAME` and `MONGO_PASSWORD` are required: if one is missing, every
`docker compose` command stops with `required variable ... is missing a value`.

## 2. Build and Start

```bash
docker compose up -d --build
docker compose ps
```

Expected once everything is up:

```
gym-crm-activemq   Up ... (healthy)   127.0.0.1:8161->8161/tcp, 127.0.0.1:61616->61616/tcp
gym-crm-app        Up ... (healthy)   0.0.0.0:8085->8085/tcp
gym-crm-eureka     Up ... (healthy)   127.0.0.1:8761->8761/tcp
gym-crm-mongo      Up ... (healthy)   127.0.0.1:27017->27017/tcp
gym-crm-postgres   Up ... (healthy)   5432/tcp
gym-crm-workload   Up ... (healthy)   127.0.0.1:8083->8083/tcp
```

## 3. Service Endpoints

| What | URL | Auth |
|---|---|---|
| Main API | http://localhost:8085/api/... | JWT, except registration, login, refresh, logout and training types |
| Health / liveness / readiness | http://localhost:8085/actuator/health, `/health/liveness`, `/health/readiness` | public; status only (`{"status":"UP","groups":[...]}`), no components or details for anyone |
| Prometheus scrape | http://localhost:8085/actuator/prometheus | public |
| Actuator metrics | http://localhost:8085/actuator/metrics | JWT (any logged-in user) |
| Actuator info | http://localhost:8085/actuator/info | public |
| Training types | http://localhost:8085/api/training_types | public |
| Trainer's own workload | http://localhost:8085/api/trainers/{username}/workload[?year=2024] | JWT of that trainer |
| Main Swagger UI | http://localhost:8085/swagger-ui/index.html | public (use **Authorize** with a JWT to call protected endpoints) |
| Workload API (summaries, read-only) | http://localhost:8083/api/trainer-workload/summary/... (host loopback only) | service token only (internal; called by the app). Workload updates are not accepted over HTTP: they arrive over ActiveMQ |
| Workload Swagger UI | http://localhost:8083/swagger-ui.html | public (host loopback only) |
| Workload health / Prometheus / info | http://localhost:8083/actuator/health, `/actuator/prometheus`, `/actuator/info` | public (host loopback only); health is status only |
| Eureka dashboard | http://localhost:8761/ (host loopback only) | HTTP Basic (`EUREKA_USERNAME` / `EUREKA_PASSWORD`); the browser prompts for them |
| Eureka registry API | http://localhost:8761/eureka/apps (host loopback only) | HTTP Basic; registering, de-registering and reading the registry without credentials gets `401` |
| Eureka health | http://localhost:8761/actuator/health | public (used by the Compose health check); status only |
| ActiveMQ web console | http://localhost:8161/admin/queues.jsp (host loopback only) | HTTP Basic: user `admin`, password `ACTIVEMQ_PASSWORD`. Queues `trainer.workload.queue` and `trainer.workload.dlq` |
| ActiveMQ broker | `tcp://localhost:61616` (host loopback only) | `ACTIVEMQ_USERNAME` / `ACTIVEMQ_PASSWORD` |
| MongoDB (workload data) | `mongodb://localhost:27017/trainer_workload?authSource=admin` (host loopback only) | `MONGO_USERNAME` / `MONGO_PASSWORD` |

No other actuator endpoint exists in any service or profile: `env`, `beans`, `configprops`,
`mappings`, `conditions`, `loggers`, `heapdump`, `threaddump` and `circuitbreakers` return `404`,
also with a valid JWT (any self-registered user has one). Circuit-breaker state is in the
`resilience4j.circuitbreaker.state` metric. The workload service exposes no `/actuator/metrics`.
Its security chain denies every path that is not its API
or public (health, info, prometheus, Swagger UI, `/v3/api-docs`): `401` without a service token, `403`
with one.

Trainers read their workload through the app: `GET /api/trainers/{username}/workload` returns
training minutes per year and month (`?year=YYYY` for one year). Only the trainer themselves may
call it (others get 403). It answers 503 if the workload service is unreachable.

Creating a training (`POST /api/trainings`) has limits, so nobody can push arbitrary minutes into a
trainer's workload:

| Rule | Otherwise |
|---|---|
| Caller is the trainee or the trainer named in the request | `403` |
| The trainer is assigned to the trainee (`PUT /api/trainees/{username}/trainers`); active status is not required | `400 "Trainer X is not assigned to trainee Y"` |
| `trainingDuration` 1 to 600 minutes (`app.training.max-duration-minutes`) | `400`, `details.trainingDuration` |
| `trainingDate` from 2000-01-01 to 365 days after the server's date (UTC in the container; `app.training.max-days-ahead`) | `400`, `details.trainingDate` |
| `trainingName` not blank, at most 255 characters | `400`, `details.trainingName` |

Unassigning a trainer later keeps the existing trainings and their workload; only new trainings need
the assignment. The training's trainee or trainer can still delete them.

The workload service's own endpoints are internal and all need a service token. It is checked in
the security chain before the request is read, validated or routed, so any call without one (no token,
a user's JWT, an expired token or one for another service) gets `401` with `WWW-Authenticate: Bearer`
and `{"timestamp":"...","status":401,"error":"Unauthorized","message":"A valid service token is required",...}`,
whatever the body or path:

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/trainer-workload/summary/{username}` | All years, grouped by year and month |
| GET | `/api/trainer-workload/summary/{username}/yearly` | Same data as above (grouped by year) |
| GET | `/api/trainer-workload/summary/{username}/{year}` | One year (4-digit `year`) |

There is no endpoint that changes workload data (`POST /api/trainer-workload` is `404` with a service
token): ADD/DELETE notifications arrive over ActiveMQ (section 6).

## 5. Error Responses

Both services return errors as JSON:

```json
{
  "timestamp": 1797080645.64,
  "status": 400,
  "error": "Bad request",
  "message": "Invalid value 'abc' for parameter 'trainingId'",
  "path": "/api/trainings/abc",
  "details": null
}
```

Status codes used by the main app:

| Status | When |
|---|---|
| 400 | Validation failure (`details` maps each field to its message, e.g. `details.newPassword` for a new password that breaks the policy), malformed JSON, unknown JSON field, wrong value type, unparseable path or query parameter, missing required parameter, training limits (duration 1-600 minutes, date 2000-01-01 to one year ahead, name at most 255 characters), a training with a trainer not assigned to the trainee, bad login credentials or wrong old password, invalid refresh token (malformed, expired, already used, revoked by logout, password change or account deletion, or revoked because an older token of the same user was replayed) |
| 401 | Missing, invalid, expired or revoked (logged out, or the account was deleted) JWT on a protected endpoint, or a refresh token used as a bearer token |
| 403 | Authenticated but not allowed (e.g. reading another user's profile) |
| 404 | Unknown URL or entity not found (including an unknown trainer in `PUT /api/trainees/{username}/trainers`) |
| 405 / 415 | Wrong HTTP method / unsupported `Content-Type` |
| 409 | Conflict: registering a trainee whose first and last name already exist as a trainee (or a trainer with a trainer's name) |
| 429 | Too many failed logins or wrong old passwords: 3 for one username from one client IP, or 20 from one IP across all usernames, within 5 minutes. Locked for 5 minutes; the `Retry-After` header gives the seconds left and the message is always `Too many failed attempts. Try again later.` (also for unknown usernames). Also a login within 2 seconds of a password change (1 second of an account deletion) of that user, whose sessions were just revoked (`Retry-After: 1` or `2`). |
| 503 | `GET /api/trainers/{username}/workload` while the workload service is unreachable |
| 500 | Unexpected server error only (including any `IllegalStateException`). The response never contains internal details; check the logs. |

**Passwords and lockout.** A new password (`PUT /api/auth/password`) needs at least 8 characters,
at most 72 bytes in UTF-8 (BCrypt ignores anything beyond), and must differ from the old one. A
successful change signs out every session of the user (all refresh tokens, every access token
including the one used for the change) and answers
`{"message":"Password changed. All sessions were signed out; log in again with the new password.","reloginRequired":true}`;
log in again about two seconds later (until then login answers `429` with `Retry-After`). Failed attempts are counted per (username, client IP), so
someone guessing a username can't lock its owner out from another address. The client IP is the
TCP peer address; `X-Forwarded-For` is ignored, because nothing sits in front of the app. If you put
a reverse proxy in front of it, set `server.forward-headers-strategy` and the proxy's trusted
addresses, or every client shares the proxy's address and its lockouts.

Request bodies are parsed strictly: a field the endpoint doesn't define is rejected with
`400 Unknown field '<name>'` instead of being silently ignored.

The workload service uses the same statuses. Its body has `validationErrors` and `transactionId`
instead of `details`, and its `timestamp` is an ISO-8601 string (`"2026-12-12T20:12:47.862836652"`,
container time, UTC). Any call without a valid service token returns `401` (section 4). Unlike the
main app it reads notifications tolerantly: unknown fields are ignored, so the app can send a new field
before the workload service is redeployed.

## 6. Workload Notifications: Outbox, ActiveMQ and the Dead Letter Queue

Creating or deleting a training sends an `ADD` / `DELETE` notification from the app to the workload
service **asynchronously, through ActiveMQ**. The app publishes a persistent JSON message to the queue
`trainer.workload.queue`. The workload service consumes it with Spring's `@JmsListener` whenever it
is up. Neither service waits for the other: the training request returns as soon as the broker has
stored the message, and a workload service outage only makes messages wait in the queue. (The trainer's
workload summary, `GET /api/trainers/{username}/workload`, is still a synchronous REST read: it is a
query the request needs an answer to.)

A message is a `TextMessage` with JSON body and three properties:

```json
{"trainingId":42,"trainerUsername":"John.Smith","trainerFirstName":"John","trainerLastName":"Smith",
 "isActive":true,"trainingDate":"2026-12-20","trainingDuration":60,"actionType":"ADD"}
```

| Property | Value |
|---|---|
| `_type` | `trainerWorkload` (a logical type id, not a Java class name) |
| `transactionId` | The `X-Transaction-ID` of the request that caused it: the workload service logs with the same id |
| `outboxEventId` | The `workload_outbox_events` row it came from |

Each message carries the training's ID. The workload service adds an `ADD`'s duration to the trainer's
month and subtracts a `DELETE`'s, and remembers the last action per training ID in the trainer's
document (section 7): a repeated delivery changes nothing, and a `DELETE` that arrives before its `ADD`
is stored so the late `ADD` is ignored. Order and duplicates don't matter, which is what lets several
consumers process the queue in parallel.

### Producer side: transactional outbox

A database commit and a broker send can't be made atomic (without XA). So every notification is first
written to the `workload_outbox_events` table in the same database transaction as the training change:
it exists only if the change commits. Deleting a trainee writes one `DELETE` per training it had. Right
after the commit, still within the request, the app publishes the row, outside any transaction and
through the `workloadMessaging` circuit breaker:

| Outcome of the immediate publish | Outbox row |
|---|---|
| Broker stored the message | `SENT` |
| Circuit breaker open (broker kept failing) | not attempted, stays `PENDING` |
| Broker unreachable / refused | stays `PENDING`, `error_message` set, `retry_count` 0 |

The training request itself always succeeds. A scheduled job (every 30 s) publishes `PENDING` events
once their `next_attempt_at` has passed. A new row becomes due 30 s after it is written, so the job
doesn't race the immediate publish. Retries use exponential backoff: 30 s, 1, 2, 4, 8 and 16 min, then
every 30 min. After 10 failed retries (a broker outage of about 2 hours) the event is marked `FAILED`.
Each status update commits on its own. Tunable in `application.properties`:
`app.outbox.processor.max-retries`, `.max-backoff` (ms), `.interval` (ms: the job period, the first
backoff step and the initial delay) and `.batch-size`. `SENT` means "stored by the broker", not
"processed": the consumer side takes it from there.

### Consumer side: redelivery and the dead letter queue

The workload service consumes in a **transacted JMS session**: a message is acknowledged only when it
was processed. What happens to a message:

| Case | Result |
|---|---|
| Valid, processed | acknowledged |
| **Invalid**: not JSON, wrong field types, unknown `actionType`, a required field missing or out of range, another `_type`, neither text nor bytes | moved to **`trainer.workload.dlq`** at once (it would fail the same way every time) |
| Processing failed (e.g. database error) | rolled back; ActiveMQ redelivers it after 1, 2, 4, 8 s ... (at most 30 s) |
| Processing failed on the 5th delivery (`app.jms.max-delivery-attempts`) | moved to **`trainer.workload.dlq`** with reason `RETRIES_EXHAUSTED` |

Moving a message to the DLQ and acknowledging the original happen in the same JMS transaction, so a
message is never lost or duplicated between the two queues. A DLQ message keeps the original body
unchanged and gets these properties: `dlqReason` (`MALFORMED_JSON`, `VALIDATION_FAILED`,
`UNKNOWN_TYPE`, `UNSUPPORTED_PAYLOAD`, `RETRIES_EXHAUSTED`), `dlqError`, `dlqOriginalDestination`,
`dlqOriginalMessageId`, `dlqDeliveryCount`, `dlqFailedAt`, plus the original `_type` and
`transactionId`. Nothing consumes the DLQ automatically. Inspect it in the web console
(http://localhost:8161/admin/queues.jsp → `trainer.workload.dlq` → Browse). After fixing the cause, use
the console's *Move* (or copy the body into *Send To* `trainer.workload.queue`) to replay a message.
The counter `workload.messages.dead_lettered{reason=...}` on the workload service's
`/actuator/prometheus` is the alerting hook. Only if moving to the DLQ itself keeps failing does
ActiveMQ give up one delivery later and put the message into its default `ActiveMQ.DLQ` (safety net).

### Scaling the consumers

The queue is point-to-point: every message goes to exactly one consumer. Each workload-service
instance runs 3 to 10 consumer threads under the `docker` profile (`spring.jms.listener.min-concurrency`
/ `max-concurrency`; 1 to 3 in a plain local run), and the broker pushes at most 10 messages ahead to
each consumer (`app.jms.queue-prefetch`) so that a backlog is shared instead of taken by the first one.
Further instances would simply join as competing consumers: they share the MongoDB database, and
concurrent updates of one trainer's document are safe (version check + retry, section 7). Only
`container_name` has to be removed so that `docker compose up --scale` works.

```bash
# Outbox state
docker compose exec postgres psql -U gymcrm_user -d gymcrm -c \
  "SELECT id, training_id, trainer_username, action_type, training_date, status, retry_count, next_attempt_at FROM workload_outbox_events ORDER BY id DESC LIMIT 20;"

# Re-queue FAILED events (e.g. after a long outage)
docker compose exec postgres psql -U gymcrm_user -d gymcrm -c \
  "UPDATE workload_outbox_events SET status = 'PENDING', retry_count = 0, next_attempt_at = NULL WHERE status = 'FAILED';"
```

## 7. Workload Data in MongoDB

The workload service keeps **one document per trainer** in the collection `trainer_training_summaries`
of the database `trainer_workload`:

```json
{
  "trainerUsername": "John.Smith",
  "trainerFirstName": "John",
  "trainerLastName": "Smith",
  "trainerStatus": true,
  "years": [
    { "year": 2026, "months": [ { "month": 11, "trainingsSummaryDuration": 90 },
                                { "month": 12, "trainingsSummaryDuration": 60 } ] }
  ],
  "trainings": { "41": "ADD", "42": "ADD", "43": "DELETE" },
  "version": 3
}
```

| Field | Type | Meaning |
|---|---|---|
| `trainerUsername` | string, required, **unique index** | Trainer username: the document is searched and updated by it |
| `trainerFirstName`, `trainerLastName` | string, required | Name as of the latest notification; **compound index** `idx_trainer_first_last_name` for searches by first + last name |
| `trainerStatus` | boolean, required | Trainer active or not, as of the latest notification |
| `years[].year` / `years[].months[].month` | int (1-9999 / 1-12) | Years list → months list, sorted; a month whose sum drops to 0 is removed, so is a year without months |
| `years[].months[].trainingsSummaryDuration` | number (int), > 0 | Sum of the training durations of that month, in minutes |
| `trainings` | object: training ID → `ADD` / `DELETE` | Last action applied per training: makes redelivered and reordered messages harmless |
| `version` | number ≥ 0 | Incremented by every update (optimistic concurrency) |

How an event is applied: find the trainer's document by username; if there is none, create it with the
year and month of the training date and the training duration; otherwise find that year/month (creating
it if needed) and add the duration (`DELETE`: subtract it); then save. The save only succeeds if nobody
changed the document since it was read (`version`; a new document relies on the unique username index).
Otherwise the event is applied again to a fresh read, up to `app.workload.max-update-attempts` (10)
times, after which the message is rolled back and redelivered. Several consumers can therefore update
the same trainer at once without losing minutes.

**Schema and validation.** At startup the workload service creates the collection with a
`$jsonSchema` validator (`trainer-workload-service/src/main/resources/mongo/trainer-training-summary.schema.json`:
required fields, `trainerStatus` boolean, durations numbers > 0, months 1-12, actions `ADD`/`DELETE`;
strict, invalid writes fail) and the two indexes; an existing collection gets the validator applied.
The same rules are checked with Bean Validation before every write, and incoming messages are
validated before that (invalid ones go to the DLQ, section 6).

```bash
# Look at the documents, the indexes and the validator
docker compose exec mongo mongosh -u "$MONGO_USERNAME" -p "$MONGO_PASSWORD" --authenticationDatabase admin trainer_workload \
  --eval 'db.trainer_training_summaries.find().forEach(printjson); printjson(db.trainer_training_summaries.getIndexes()); printjson(db.getCollectionInfos({name: "trainer_training_summaries"})[0].options)'

# Search by first and last name (uses idx_trainer_first_last_name)
docker compose exec mongo mongosh -u "$MONGO_USERNAME" -p "$MONGO_PASSWORD" --authenticationDatabase admin trainer_workload \
  --eval 'db.trainer_training_summaries.find({trainerFirstName: "John", trainerLastName: "Smith"}).explain().queryPlanner.winningPlan'
```

(Load `.env` into the shell first, e.g. `set -a; . ./.env; set +a`.)

**In a GUI.** Compose has an optional, read-only [mongo-express](https://github.com/mongo-express/mongo-express)
service that is not started by default:

```bash
docker compose --profile tools up -d mongo-express
```

Open http://localhost:8081 (log in with `MONGO_USERNAME` / `MONGO_PASSWORD`), then `trainer_workload` →
`trainer_training_summaries`: one document per trainer; the collection page also lists the indexes.
Read-only on purpose: an edit there would bypass the service's `version` check. Stop it with
`docker compose --profile tools stop mongo-express`. MongoDB Compass works too:
`mongodb://<MONGO_USERNAME>:<MONGO_PASSWORD>@localhost:27017/trainer_workload?authSource=admin`.

**With Postman.** `postman/Gym-CRM-NoSQL.postman_collection.json` and
`postman/Gym-CRM-NoSQL.postman_environment.json` exercise the whole flow with test assertions: users,
trainings, summary, delete, duplicate / out-of-order / invalid messages sent straight to ActiveMQ
(Jolokia), and a persistence check across a restart. Import both, select the environment and set
`amqJmsUser` / `amqPassword` (= `ACTIVEMQ_USERNAME` / `ACTIVEMQ_PASSWORD`). Each folder's description
says what to look for in the GUI.

**Logging.** Every workload log line carries the main app's transaction ID (`[trainer-workload-service,<id>]`).
Each message is one transaction: `[TRANSACTION START] message=... delivery=n transactionId=...` and
`[TRANSACTION END] ... outcome=PROCESSED|DEAD_LETTERED|FAILED duration=...ms`, with the operation lines
in between (`[OPERATION] process ADD ...`, `[OPERATION] 2026/12 trainings summary duration 0 -> 60min ...`,
`[OPERATION] created trainer document ...` / `saved trainer document ... version=n`, and at `DEBUG` each
MongoDB call with its duration). REST calls to the workload service log the same way and continue the
caller's `X-Transaction-ID`. A missing or unsafe ID (more than 64 characters, or characters other than
letters, digits and `. _ : -`) is replaced by a new UUID.

## 8. Data and Persistence

- **PostgreSQL** data lives in the `postgres_data` volume and survives `docker compose down`.
  `docker compose down -v` deletes it.
- **ActiveMQ** keeps persistent messages (queued notifications and the DLQ) in the `activemq_data`
  volume, so they survive a broker restart. `docker compose down -v` deletes them too.
- **MongoDB** (workload summaries) lives in the `mongo_data` volume: summaries survive restarts and
  rebuilds of the workload container. `docker compose down -v` deletes them (past trainings are not
  replayed from the main app). The volume also keeps the root user created from the first
  `MONGO_USERNAME` / `MONGO_PASSWORD`.
- Rebuilding the app with `docker compose up -d --build app` also recreates its dependencies'
  containers if their images changed. Use `--no-deps` to rebuild only the app:

  ```bash
  docker compose build app && docker compose up -d --no-deps app
  ```

## 9. Common Commands

Logs never contain request or response bodies, passwords or tokens: Spring MVC logging stays at
`INFO` in every profile (at `DEBUG` it would print bodies such as `{"username":...,"password":...}`),
Hibernate bind values are never logged, and the DTOs that carry secrets print them as `***`.
Runtime log-level changes are not possible (`/actuator/loggers` is not exposed).

```bash
# Logs
docker compose logs -f                           # all services
docker compose logs -f app                       # one service
docker compose logs -f trainer-workload-service
docker compose logs -f activemq
docker compose logs -f mongo

# Rebuild and restart one service
docker compose up -d --build trainer-workload-service

# PostgreSQL shell (the port is not published to the host)
docker compose exec postgres psql -U gymcrm_user -d gymcrm

# MongoDB shell (workload summaries; credentials from .env)
docker compose exec mongo mongosh -u "$MONGO_USERNAME" -p "$MONGO_PASSWORD" --authenticationDatabase admin trainer_workload

# Shell inside the app container
docker exec gym-crm-app sh -c "ls -la /app && java -version"

# Stop and start the app only (checks DB reconnection)
docker compose stop app
docker compose start app

# Stop everything
docker compose down        # keep the database volume
docker compose down -v     # also delete the volumes (PostgreSQL, ActiveMQ, MongoDB)
```

## 10. Troubleshooting

| Symptom | Cause / fix |
|---|---|
| `app` stays in `Created` / `Waiting` | It waits for `postgres`, `eureka-server`, `activemq` and `trainer-workload-service` (which waits for `mongo`) to be healthy. Check those first: `docker compose ps`, then `docker compose logs <service>`. |
| Compose fails with `required variable JWT_SECRET (or EUREKA_USERNAME, EUREKA_PASSWORD, ACTIVEMQ_USERNAME, ACTIVEMQ_PASSWORD, MONGO_USERNAME, MONGO_PASSWORD) is missing a value` | `.env` is missing, lacks that variable, or is not in the directory you run `docker compose` from. See section 1. |
| `curl http://localhost:8761/eureka/apps` or the dashboard returns `401` | Expected: the registry needs `-u "$EUREKA_USERNAME:$EUREKA_PASSWORD"` (the browser prompts for them). |
| Eureka exits at startup with `EUREKA_USERNAME and EUREKA_PASSWORD must be set` | The variables didn't reach the container (when started outside Compose, export them first). |
| App or workload logs `Cannot execute request on any known server` / `401` from Eureka and never registers | Wrong Eureka credentials in `EUREKA_URL`, or a password with characters that break the URL (`/`, `+`, `=`, `@`, `:`). Use a URL-safe password and recreate the three Java services (`docker compose up -d eureka-server trainer-workload-service app`). |
| `curl http://<host-ip>:8761` or `:8083` from another machine is refused | Expected: those ports are bound to `127.0.0.1`. Use them from the Docker host. |
| App logs `No instances available for trainer-workload-service` | Eureka registry not refreshed yet after a restart. Wait about a minute. Only the summary read uses it (503 meanwhile); notifications go through ActiveMQ and are not affected. |
| Outbox events stay `PENDING` / end up `FAILED`, `error_message` mentions the broker | The app could not reach ActiveMQ (container down, wrong `ACTIVEMQ_*` credentials: the broker log shows `User name [...] or password is invalid`). `PENDING` rows are published once it is back; after 10 retries (about 2 hours) they are `FAILED`. Re-queue them with the `UPDATE` in section 6. |
| Messages appear in `trainer.workload.dlq` | Look at `dlqReason` / `dlqError` in the console. `RETRIES_EXHAUSTED`: the workload service kept failing (its log shows why); replay the message after fixing it. Any other reason: the message itself is invalid (sent by hand or by a different producer version). |
| Workload service logs `Could not refresh JMS Connection for destination 'trainer.workload.queue'` | The broker is down or refuses the credentials. The listener reconnects by itself (1 s, 2 s, ... every 30 s); messages wait in the broker meanwhile. |
| `401` right after logging out or changing the password, also in other browser tabs or devices | Expected: both revoke all of the user's access and refresh tokens. Log in again (after a password change, with the new password). |
| `400 Invalid refresh token: Refresh token revoked or reused` for a token that was fine before | An older, already-rotated refresh token of the same user was replayed (or two refreshes used the same token at once). As a theft response all of the user's refresh tokens are revoked. Log in again. |
| `429` with `Retry-After: 1` or `2` on a login right after changing the password or deleting an account (same username) | The change revoked every token issued up to the end of the change second (password change: also the next second, for logins that were still in flight), so no token is issued before that. Retry after `Retry-After` seconds. |
| `429 Too many failed attempts. Try again later.` | 3 wrong passwords (login or old password on a password change) for that username from your IP, or 20 failures from your IP in total, within 5 minutes. Wait `Retry-After` seconds (at most 5 minutes); other IPs are not affected. Logout does not reset the counter; a successful login or password change from the same IP does. |
| Everybody gets `429` on login after a reverse proxy was added | All requests come from the proxy's address, so they share one per-IP counter. Configure `server.forward-headers-strategy` with the proxy's trusted addresses (see section 5). |
| `400 Trainer X is not assigned to trainee Y` when creating a training | Assign the trainer first: `PUT /api/trainees/{username}/trainers` with a JSON array that includes the trainer (the array replaces the whole list). |
| `400` with `details.trainingDate` or `details.trainingDuration` | The date must be between 2000-01-01 and one year after the server's date (UTC), the duration between 1 and 600 minutes. Both limits are configurable (`app.training.*`). |
| Workload summary is empty for a trainer that has trainings | The notifications are still in the outbox, in `trainer.workload.queue` (workload service down) or in the DLQ, or the `mongo_data` volume was removed. |
| Workload service doesn't start: `Exception authenticating MongoCredential` / `Command failed with error 18 (AuthenticationFailed)` | `MONGO_USERNAME` / `MONGO_PASSWORD` differ from the user created on the volume's first start. Restore the old values, or remove the volume (`docker compose down`, `docker volume rm <project>_mongo_data`; deletes the summaries). |
| Workload service logs `trainer ... document changed concurrently` | Normal under load: another consumer updated the same trainer first, and the event is applied again. Only `WorkloadUpdateConflictException` after 10 attempts makes the message go back to the queue. |
| Users with no trainer/trainee row (`docker compose exec postgres psql -U gymcrm_user -d gymcrm`) | Left over from an old seed script that truncated `trainers`/`trainings` on every app restart (fixed). These accounts can't be used. `docker compose down -v` clears them. |
| `401` on `/actuator/metrics` | Send a JWT: `-H "Authorization: Bearer <token>"`. On the workload service (8083) it is expected: only health, info, prometheus and Swagger are public there, and the API needs a service token only the app has. |
| `404` on `/actuator/env`, `/beans`, `/loggers`, `/circuitbreakers`, ... | Expected: only `health`, `info`, `prometheus` and `metrics` are exposed. Use the `resilience4j.circuitbreaker.state` metric for the circuit breaker, and the logs for anything else. |
| `/actuator/health` shows no components or details | Expected (`show-details=never`): the public health check reports only `UP`/`DOWN`. Look at the logs, or at `/actuator/metrics`, for the cause of a `DOWN`. |
| Need the workload service's raw data | Use `mongosh` (section 7) or a MongoDB GUI on `127.0.0.1:27017` with the `MONGO_*` credentials (`authSource=admin`). |
| Port already in use | `lsof -ti:8085 \| xargs kill -9` (likewise 8083, 8761, 8161, 61616, 27017) |
| A service stays `starting` / `unhealthy` | `docker compose logs <service> --tail=100` |

## 11. Automated Tests

Tests need a local JDK 21, Maven and a running Docker (Testcontainers starts MongoDB, PostgreSQL and
ActiveMQ containers). Everything is written in JUnit 5; the BDD tests use Cucumber 7 (Gherkin
`.feature` files, reports in `<module>/target/cucumber-reports/*.html`).

| Level | Where | What runs | Maven phase |
|---|---|---|---|
| Unit and Spring slice tests | every module, `src/test/java` | mocks, H2, embedded broker, MongoDB container | `test` (Surefire) |
| Component tests (Cucumber) | `gym-crm-main` and `trainer-workload-service`, `src/test/resources/features/component` | one service with its real Spring context and security chain; its neighbours are replaced (main app: embedded broker + a stub workload HTTP server found through simple discovery; workload service: embedded broker + MongoDB container) | `test` (Surefire, `CucumberComponentTest`) |
| Integration tests (Cucumber) | `gym-crm-integration-tests`, `src/test/resources/features/integration` | the real executable jars of Eureka, the workload service and the main app as separate JVMs, wired like Compose, on PostgreSQL, MongoDB and an authenticated ActiveMQ from Testcontainers | `integration-test` / `verify` (Failsafe, `MicroservicesIT`) |

```bash
# Everything: unit, component and integration tests
mvn clean verify

# Component tests of one service
mvn test -pl gym-crm-main -am -Dtest=CucumberComponentTest -Dsurefire.failIfNoSpecifiedTests=false
mvn test -pl trainer-workload-service -am -Dtest=CucumberComponentTest -Dsurefire.failIfNoSpecifiedTests=false

# Integration tests only (packages the three services first, skips their unit tests)
mvn verify -pl gym-crm-integration-tests -am -Dtest=none -Dsurefire.failIfNoSpecifiedTests=false
```

What the scenarios cover:

- **Workload service (component)**: notifications from the queue build the trainer's MongoDB document
  (months and years apart, delete subtracts and drops empty months, names and status follow the latest
  notification); redelivered ADD/DELETE applied once and a DELETE overtaking its ADD cancels it; invalid
  messages (malformed JSON, unknown action, validation failures, another producer's `_type`) go to the
  dead letter queue with their reason and don't block valid ones; the summary API per year / yearly /
  unknown trainer / bad year; 401 for every kind of wrong token; no updates over HTTP.
- **Main app (component)**: registration, login, duplicate trainee (409), invalid registration, wrong
  password, lockout (429 + `Retry-After`); training create/delete publishes ADD/DELETE messages with the
  trainer's data and the request's transaction ID, trainee deletion publishes one DELETE per training;
  unassigned trainer, invalid duration/date/name, another trainee and no token are rejected without a
  message; the workload summary is proxied with a service token and the transaction ID, the year filter
  is passed on, and a failing or unreachable workload service gives 503, while other trainers, trainees
  and a bad year are refused before any call.
- **Microservices (integration)**: all three services healthy and both registered in Eureka (registry 401
  without or with wrong credentials); trainings created and deleted in the main app reach the summary
  and the trainer's MongoDB document, trainee deletion clears them, the year filter works, rejected
  trainings never reach the workload; one transaction ID appears in the logs of both services; the
  workload API refuses a user's token; trainings created while the workload service is stopped are
  applied after it restarts (the summary is 503 meanwhile); a malformed message published straight to
  the broker is dead-lettered (`MALFORMED_JSON`) without blocking valid ones.

The integration tests write each service's output to `gym-crm-integration-tests/target/service-logs/<service>.log`;
a failed scenario also gets the last lines of both service logs attached in the Cucumber report.
