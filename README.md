# ZeroSum

A microservices payment and double-entry ledger system where money is never lost, never created,
and never moved twice, even under retries, partial failures and heavy concurrency.

> Work in progress. The full README (architecture, Saga diagram, design decisions, test results)
> is written in the final phase.

## Prerequisites

- JDK 21 (Maven is not required: use the bundled wrapper `./mvnw` / `mvnw.cmd`)
- Docker Desktop

## Build and test

```bash
./mvnw verify            # Windows: mvnw.cmd verify
./mvnw spotless:apply    # auto-format Java sources (verify fails on formatting drift)
```

## Run everything in Docker

```bash
cp .env.example .env                 # then set real passwords and secrets
./mvnw package -DskipTests           # images copy the built jars
docker compose up -d --build --wait
```

| Component | Host address | Notes |
|---|---|---|
| Frontend | http://localhost:3000 | nginx; proxies `/api` to the gateway |
| API gateway | http://localhost:8080 | the only API entry point (`/readyz`, `/livez` for health) |
| Grafana | http://localhost:3001 | user `admin`, password `GRAFANA_ADMIN_PASSWORD`; dashboard "ZeroSum" |
| Prometheus | http://localhost:9090 | scrapes every service's `/actuator/prometheus` |
| PostgreSQL 17 | `localhost:5432` | databases `account_db`, `payment_db`, `ledger_db`, `notification_db`, one role each |
| Kafka 4 (KRaft) | `localhost:9094` | containers use `kafka:9092` |

All ports bind to 127.0.0.1. The services themselves (8081-8084) and the gateway's management port (8090) are
reachable only inside the compose network. Infrastructure alone: `docker compose up -d postgres kafka`.

The Grafana dashboard shows transfers completed/failed (`zerosum_transfers_finished_total`), gateway traffic by
status (including 429s), p95 latency and 5xx per service, Kafka messages handled, JVM heap and DB connections.

## Run a service locally

With the infrastructure up, from the repo root (so the service finds `.env`):

```bash
./mvnw -pl account-service,payment-service,ledger-service,notification-service,api-gateway -am package -DskipTests
java -jar account-service/target/account-service-0.1.0-SNAPSHOT.jar   # port 8081
java -jar payment-service/target/payment-service-0.1.0-SNAPSHOT.jar   # port 8082, calls 8081 + 8083
java -jar ledger-service/target/ledger-service-0.1.0-SNAPSHOT.jar     # port 8083, calls 8081
java -jar notification-service/target/notification-service-0.1.0-SNAPSHOT.jar # port 8084, Kafka only
java -jar api-gateway/target/api-gateway-0.1.0-SNAPSHOT.jar           # port 8080, the only public entry point
```

| Service | Port | Swagger UI |
|---|---|---|
| api-gateway | 8080 | (routes `/api/v1/**` to the services below) |
| account-service | 8081 | http://localhost:8081/swagger-ui/index.html |
| payment-service | 8082 | http://localhost:8082/swagger-ui/index.html |
| ledger-service | 8083 | http://localhost:8083/swagger-ui/index.html |
| notification-service | 8084 | http://localhost:8084/swagger-ui/index.html |

Services find each other via `ACCOUNT_SERVICE_URL` (default `http://localhost:8081`) and talk through Kafka
(`KAFKA_BOOTSTRAP_SERVERS`, default `localhost:9094`). Transfers run as an orchestrated Saga with a
Transactional Outbox: see [docs/transfer-saga-sequence.md](docs/transfer-saga-sequence.md) and [docs/decisions](docs/decisions).

ledger-service connects as `ledger_app`, which may only read and append to the journal; Flyway migrates as the owner
`ledger_user`. Both roles are created by `deploy/postgres/init` on a fresh volume (`docker compose down -v` to recreate).

notification-service subscribes to `zerosum.transfer.events` and alerts the sender (and, on success, the receiver)
through every `NotificationChannel` bean: mock Email and SMS channels that only log (Observer pattern; a new channel
is a new bean). Alerts are stored and listed at `GET /api/v1/notifications`; redelivered events are dropped by
message id.

### API gateway

Clients talk only to the gateway on `:8080`. It validates the JWT (signature, issuer, expiry) before a request
reaches a service, requires `ADMIN` for `/api/v1/admin/**`, never exposes `/internal/**` or actuator endpoints other
than health, adds an `X-Correlation-Id` (kept if the client sent a well-formed one), rate-limits per client IP
(`RATE_LIMIT_PER_MINUTE`, default 600; 429 `RATE_LIMITED`) and rejects bodies over 64 KB (413). Each service still
checks the token itself (defence in depth). The steps below use the services' own ports; through the gateway, use
`:8080` for all of them.

### Try a transfer

1. `POST :8081/api/v1/auth/register`, then `POST :8081/api/v1/auth/login` to get a token.
2. `POST :8081/api/v1/accounts` (`{"type":"SAVINGS"}`) and `POST :8081/api/v1/accounts/{id}/deposit`
   (header `Idempotency-Key: <uuid>`).
3. `POST :8082/api/v1/transfers` with `Authorization: Bearer <token>`, `Idempotency-Key: <uuid>` and
   `{"sourceAccountId":"<your account id>","destinationAccountNumber":"ZS...","amount":1000.00,"type":"DOMESTIC"}`.
   The response is `PENDING`; poll `GET :8082/api/v1/transfers/{id}` until `COMPLETED` or `FAILED`.
   Sending the same request again with the same key returns the same transfer and moves no money.
4. `GET :8083/api/v1/ledger/accounts/{id}/entries` shows the account's journal lines.
5. As the admin (`ZEROSUM_ADMIN_EMAIL` in `.env`): `POST :8083/api/v1/admin/reconciliation/run` compares every
   ledger balance with account-service; `GET :8083/api/v1/admin/reconciliation/reports` lists past runs.

## Frontend

React + TypeScript (Vite) in [frontend/](frontend): login/register, dashboard (accounts, deposit, alerts), transfer
(new `Idempotency-Key` per submit, polls until `COMPLETED`/`FAILED`), history (transfers + ledger lines) and, for
the admin, reconciliation.

```bash
cd frontend && npm install && npm run dev   # http://localhost:5173, /api proxied to the gateway on :8080
```

The API base URL comes only from `VITE_API_BASE_URL` (default `/api`). Every request sends
`ngrok-skip-browser-warning: true`; network errors and 502/503/504 show "Backend is offline. The demo server may be
sleeping."

## Tests

- `./mvnw test`: unit tests only (fast, no Docker).
- `./mvnw verify`: unit and integration tests (`*IT`, real Postgres and Kafka via Testcontainers; Docker must be
  running).
- Browser E2E ([e2e-tests/](e2e-tests), Selenium 4 + TestNG, headless Chrome) against the running stack:
  `./mvnw -f e2e-tests/pom.xml test` (`-De2e.baseUrl=...`, `-De2e.headless=false`). The admin test reads
  `ZEROSUM_ADMIN_EMAIL`/`ZEROSUM_ADMIN_PASSWORD` from the environment and is skipped without them.
  Covers register/login, wrong password, route protection, open + fund, transfer to COMPLETED, history and ledger,
  insufficient funds to FAILED with balance unchanged, unknown payee, admin-only page, reconciliation.
- Load ([load-tests/](load-tests), JMeter): 500 transfers + 500 same-key retries from 20 users, 0 errors, 0
  reconciliation mismatches. Numbers in [load-tests/results/summary.md](load-tests/results/summary.md).
