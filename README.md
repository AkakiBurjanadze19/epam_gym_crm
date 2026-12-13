# Gym CRM - Docker Deployment Guide

Runs the whole Gym CRM microservices system with Docker Compose: the main REST API, the trainer
workload service, Eureka service discovery and PostgreSQL. Maven runs inside the image builds,
so you don't need a local JDK.

## Services

| Compose service | Container | Host port | Built from | Spring profile | Storage |
|---|---|---|---|---|---|
| `postgres` | `gym-crm-postgres` | not published (5432 on the compose network only) | `postgres:16-alpine` | - | Docker volume `postgres_data` |
| `eureka-server` | `gym-crm-eureka` | 8761 (`127.0.0.1` only) | `gym-crm-eureka-server/Dockerfile` (context: module dir) | `docker` | - |
| `trainer-workload-service` | `gym-crm-workload` | 8083 (`127.0.0.1` only) | `trainer-workload-service/Dockerfile` (context: repo root) | `docker` | **H2 in-memory** (lost when the container restarts) |
| `app` | `gym-crm-app` | 8085 | `gym-crm-main/Dockerfile` (context: repo root) | `dev` | PostgreSQL |

The app and workload images are built from the repository root because both depend on the
shared `gym-crm-common-security` module (JWT service, auth filter, base security config).

Startup order is enforced with health checks:
`postgres` + `eureka-server` → `trainer-workload-service` → `app`.
A cold start takes about 1-2 minutes.

Eureka (8761) and the workload service (8083) are internal. They are published on the host's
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
```

Generate values with, for example, `openssl rand -base64 48`. For `EUREKA_PASSWORD` strip the
characters that aren't URL-safe, since it ends up in the clients' Eureka URL:
`openssl rand -base64 24 | tr -d '/+='`.

| Variable | Used by | Why it matters |
|---|---|---|
| `JWT_SECRET` | `app`, `trainer-workload-service` | The app signs service-to-service tokens with it, and the workload service verifies them. **Both containers must get the same value**, otherwise every workload notification is rejected. |
| `EUREKA_USERNAME`, `EUREKA_PASSWORD` | `eureka-server`, `app`, `trainer-workload-service` | HTTP Basic credentials of the Eureka registry and dashboard. Eureka refuses to start without them; Compose builds each client's `EUREKA_URL` (`http://user:password@eureka-server:8761/eureka/`) from them. |
| `APP_JWT_SERVICE_PASSWORD` | `trainer-workload-service` | Mapped to `app.jwt.service-password`. It currently authenticates nothing: service calls are accepted on the JWT signature (shared `JWT_SECRET`) alone, and the service starts without it. Set it anyway, since `docker-compose.yml` passes it through. |

`JWT_SECRET`, `EUREKA_USERNAME` and `EUREKA_PASSWORD` are required: if one is missing, every
`docker compose` command stops with `required variable ... is missing a value`.

## 2. Build and Start

```bash
docker compose up -d --build
docker compose ps
```

Expected once everything is up:

```
gym-crm-app        Up ... (healthy)   0.0.0.0:8085->8085/tcp
gym-crm-eureka     Up ... (healthy)   127.0.0.1:8761->8761/tcp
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
| Workload API | http://localhost:8083/api/trainer-workload/... (host loopback only) | service token only (internal; called by the app) |
| Workload Swagger UI | http://localhost:8083/swagger-ui.html | public (host loopback only) |
| Workload health / Prometheus / info | http://localhost:8083/actuator/health, `/actuator/prometheus`, `/actuator/info` | public (host loopback only); health is status only |
| Eureka dashboard | http://localhost:8761/ (host loopback only) | HTTP Basic (`EUREKA_USERNAME` / `EUREKA_PASSWORD`); the browser prompts for them |
| Eureka registry API | http://localhost:8761/eureka/apps (host loopback only) | HTTP Basic; registering, de-registering and reading the registry without credentials gets `401` |
| Eureka health | http://localhost:8761/actuator/health | public (used by the Compose health check); status only |

No other actuator endpoint exists in any service or profile: `env`, `beans`, `configprops`,
`mappings`, `conditions`, `loggers`, `heapdump`, `threaddump` and `circuitbreakers` return `404`,
also with a valid JWT (any self-registered user has one). Circuit-breaker state is in the
`resilience4j.circuitbreaker.state` metric. The workload service exposes no `/actuator/metrics`,
and its H2 console is off in the container. Its security chain denies every path that is not its API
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
| POST | `/api/trainer-workload` | ADD/DELETE notification from the app |
| GET | `/api/trainer-workload/summary/{username}` | All years, grouped by year and month |
| GET | `/api/trainer-workload/summary/{username}/yearly` | Same data as above (grouped by year) |
| GET | `/api/trainer-workload/summary/{username}/{year}` | One year (4-digit `year`) |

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

## 6. Workload Notifications and the Outbox

Creating or deleting a training sends an `ADD` / `DELETE` notification from the app to the
workload service, authenticated with a service JWT. The app mints one per request; it is valid
for 60 s (`app.jwt.service-token-expiration`) and its audience (`aud`) is
`trainer-workload-service`, which the workload service requires. Each notification carries the
training's ID. The workload service keeps one row per training ID: an `ADD` creates it, a `DELETE`
marks it deleted (or stores it as deleted when the `DELETE` arrives first, so the late `ADD` is
ignored), and repeated deliveries change nothing. It therefore counts every training separately
(several per trainer and day) and subtracts exactly the deleted one. Two notifications for one
training that arrive at the same moment (an outbox retry and the live request) collide on the unique
training ID; the second is applied again against the first one's row, and both get `200`.

Notifications use a transactional outbox. Every notification is first written to the
`workload_outbox_events` table in the same database transaction as the training change, so it
exists only if the change commits. Deleting a trainee writes one `DELETE` per training it had.
Right after the commit, still within the request, the app sends the row to the workload service.
It does this outside any transaction and through the circuit breaker, without retries:

| Outcome of the immediate delivery | Outbox row |
|---|---|
| Delivered | `SENT` (the summary is up to date when the request returns) |
| Circuit breaker open | not attempted, stays `PENDING` |
| Service down, 5xx, 401/403 (transient) | stays `PENDING`, `error_message` set, `retry_count` 0 |
| 400, 404, 409, 422 (permanent rejection) | `FAILED` immediately |

The training request itself always succeeds. A scheduled job (every 30 s) retries `PENDING` events
once their `next_attempt_at` has passed. A new row becomes due 30 s after it is written, so
the job doesn't race the immediate delivery. Retries use exponential backoff: 30 s, 1, 2, 4,
8 and 16 min, then every 30 min. After 10 failed retries (about 2 hours), or on a permanent
rejection, the event is marked `FAILED`. Each status update commits on its own. Tunable in
`application.properties`: `app.outbox.processor.max-retries`, `.max-backoff` (ms), `.interval`
(ms: the job period, the first backoff step and the initial delay) and `.batch-size`. The workload
service ignores repeated deliveries of the same training ID, so a double delivery is harmless.

```bash
# Outbox state
docker compose exec postgres psql -U gymcrm_user -d gymcrm -c \
  "SELECT id, training_id, trainer_username, action_type, training_date, status, retry_count, next_attempt_at FROM workload_outbox_events ORDER BY id DESC LIMIT 20;"

# Re-queue FAILED events (e.g. after a long outage)
docker compose exec postgres psql -U gymcrm_user -d gymcrm -c \
  "UPDATE workload_outbox_events SET status = 'PENDING', retry_count = 0, next_attempt_at = NULL WHERE status = 'FAILED';"
```

## 7. Data and Persistence

- **PostgreSQL** data lives in the `postgres_data` volume and survives `docker compose down`.
  `docker compose down -v` deletes it.
- **Workload service data is in-memory (H2).** Restarting or recreating `gym-crm-workload`
  clears all workload summaries, and past trainings are not replayed from the main app. Rebuilding
  the app with `docker compose up -d --build app` also recreates the workload container (it is a
  dependency). Use `--no-deps` to keep it running:

  ```bash
  docker compose build app && docker compose up -d --no-deps app
  ```

## 8. Common Commands

Logs never contain request or response bodies, passwords or tokens: Spring MVC logging stays at
`INFO` in every profile (at `DEBUG` it would print bodies such as `{"username":...,"password":...}`),
Hibernate bind values are never logged, and the DTOs that carry secrets print them as `***`.
Runtime log-level changes are not possible (`/actuator/loggers` is not exposed).

```bash
# Logs
docker compose logs -f                           # all services
docker compose logs -f app                       # one service
docker compose logs -f trainer-workload-service

# Rebuild and restart one service
docker compose up -d --build trainer-workload-service

# PostgreSQL shell (the port is not published to the host)
docker compose exec postgres psql -U gymcrm_user -d gymcrm

# Shell inside the app container
docker exec gym-crm-app sh -c "ls -la /app && java -version"

# Stop and start the app only (checks DB reconnection)
docker compose stop app
docker compose start app

# Stop everything
docker compose down        # keep the database volume
docker compose down -v     # also delete the database volume
```

## 9. Troubleshooting

| Symptom | Cause / fix |
|---|---|
| `app` stays in `Created` / `Waiting` | It waits for `postgres`, `eureka-server` and `trainer-workload-service` to be healthy. Check those first: `docker compose ps`, then `docker compose logs <service>`. |
| Compose fails with `required variable JWT_SECRET (or EUREKA_USERNAME / EUREKA_PASSWORD) is missing a value` | `.env` is missing, lacks that variable, or is not in the directory you run `docker compose` from. See section 1. |
| `curl http://localhost:8761/eureka/apps` or the dashboard returns `401` | Expected: the registry needs `-u "$EUREKA_USERNAME:$EUREKA_PASSWORD"` (the browser prompts for them). |
| Eureka exits at startup with `EUREKA_USERNAME and EUREKA_PASSWORD must be set` | The variables didn't reach the container (when started outside Compose, export them first). |
| App or workload logs `Cannot execute request on any known server` / `401` from Eureka and never registers | Wrong Eureka credentials in `EUREKA_URL`, or a password with characters that break the URL (`/`, `+`, `=`, `@`, `:`). Use a URL-safe password and recreate the three Java services (`docker compose up -d eureka-server trainer-workload-service app`). |
| `curl http://<host-ip>:8761` or `:8083` from another machine is refused | Expected: those ports are bound to `127.0.0.1`. Use them from the Docker host. |
| App logs `No instances available for trainer-workload-service` | Eureka registry not refreshed yet after a restart. Wait about a minute. Notifications sent meanwhile are retried from the outbox. |
| Outbox events end up `FAILED` | The workload service rejected the notification as invalid (400, 404, 409 or 422: marked `FAILED` at once, the reason is in `error_message`), was unreachable for 10 retries (about 2 hours), or kept refusing it (check its logs for 401/403, which usually means a `JWT_SECRET` mismatch, or clocks more than a minute apart, since service tokens live 60 s). Re-queue them with the `UPDATE` in section 6. |
| `401` right after logging out or changing the password, also in other browser tabs or devices | Expected: both revoke all of the user's access and refresh tokens. Log in again (after a password change, with the new password). |
| `400 Invalid refresh token: Refresh token revoked or reused` for a token that was fine before | An older, already-rotated refresh token of the same user was replayed (or two refreshes used the same token at once). As a theft response all of the user's refresh tokens are revoked. Log in again. |
| `429` with `Retry-After: 1` or `2` on a login right after changing the password or deleting an account (same username) | The change revoked every token issued up to the end of the change second (password change: also the next second, for logins that were still in flight), so no token is issued before that. Retry after `Retry-After` seconds. |
| `429 Too many failed attempts. Try again later.` | 3 wrong passwords (login or old password on a password change) for that username from your IP, or 20 failures from your IP in total, within 5 minutes. Wait `Retry-After` seconds (at most 5 minutes); other IPs are not affected. Logout does not reset the counter; a successful login or password change from the same IP does. |
| Everybody gets `429` on login after a reverse proxy was added | All requests come from the proxy's address, so they share one per-IP counter. Configure `server.forward-headers-strategy` with the proxy's trusted addresses (see section 5). |
| `400 Trainer X is not assigned to trainee Y` when creating a training | Assign the trainer first: `PUT /api/trainees/{username}/trainers` with a JSON array that includes the trainer (the array replaces the whole list). |
| `400` with `details.trainingDate` or `details.trainingDuration` | The date must be between 2000-01-01 and one year after the server's date (UTC), the duration between 1 and 600 minutes. Both limits are configurable (`app.training.*`). |
| Workload summary is empty for a trainer that has trainings | The workload container restarted (in-memory data), or the notifications are still in the outbox. |
| Users with no trainer/trainee row (`docker compose exec postgres psql -U gymcrm_user -d gymcrm`) | Left over from an old seed script that truncated `trainers`/`trainings` on every app restart (fixed). These accounts can't be used. `docker compose down -v` clears them. |
| `401` on `/actuator/metrics` | Send a JWT: `-H "Authorization: Bearer <token>"`. On the workload service (8083) it is expected: only health, info, prometheus and Swagger are public there, and the API needs a service token only the app has. |
| `404` on `/actuator/env`, `/beans`, `/loggers`, `/circuitbreakers`, ... | Expected: only `health`, `info`, `prometheus` and `metrics` are exposed. Use the `resilience4j.circuitbreaker.state` metric for the circuit breaker, and the logs for anything else. |
| `/actuator/health` shows no components or details | Expected (`show-details=never`): the public health check reports only `UP`/`DOWN`. Look at the logs, or at `/actuator/metrics`, for the cause of a `DOWN`. |
| Need the workload service's raw rows (`/h2-console` is `401`) | The console is disabled under the `docker` profile. Read the data through `GET /api/trainers/{username}/workload`, or run the service locally without a profile (`http://localhost:8083/h2-console`, `jdbc:h2:mem:trainerworkload`, user `sa`). |
| Port already in use | `lsof -ti:8085 \| xargs kill -9` (likewise 8083, 8761) |
| A service stays `starting` / `unhealthy` | `docker compose logs <service> --tail=100` |
