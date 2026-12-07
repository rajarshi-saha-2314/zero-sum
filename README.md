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

## Local infrastructure

```bash
cp .env.example .env     # then set real passwords
docker compose up -d --wait
```

| Component | Host address | Notes |
|---|---|---|
| PostgreSQL 17 | `localhost:5432` | databases `account_db`, `payment_db`, `ledger_db`, `notification_db`, one role each |
| Kafka 4 (KRaft) | `localhost:9094` | containers use `kafka:9092` |

## Run a service locally

With the infrastructure up, from the repo root (so the service finds `.env`):

```bash
./mvnw -pl account-service,payment-service -am package -DskipTests
java -jar account-service/target/account-service-0.1.0-SNAPSHOT.jar   # port 8081
java -jar payment-service/target/payment-service-0.1.0-SNAPSHOT.jar   # port 8082, calls 8081
```

| Service | Port | Swagger UI |
|---|---|---|
| account-service | 8081 | http://localhost:8081/swagger-ui/index.html |
| payment-service | 8082 | http://localhost:8082/swagger-ui/index.html |

payment-service finds account-service via `ACCOUNT_SERVICE_URL` (default `http://localhost:8081`).

### Try a transfer

1. `POST :8081/api/v1/auth/register`, then `POST :8081/api/v1/auth/login` to get a token.
2. `POST :8081/api/v1/accounts` (`{"type":"SAVINGS"}`) and `POST :8081/api/v1/accounts/{id}/deposit`
   (header `Idempotency-Key: <uuid>`).
3. `POST :8082/api/v1/transfers` with `Authorization: Bearer <token>`, `Idempotency-Key: <uuid>` and
   `{"sourceAccountId":"<your account id>","destinationAccountNumber":"ZS...","amount":1000.00,"type":"DOMESTIC"}`.
   Sending the same request again with the same key returns the same transfer and moves no money.

## Tests

- `./mvnw test`: unit tests only (fast, no Docker).
- `./mvnw verify`: unit and integration tests (`*IT`, real Postgres via Testcontainers; Docker must be running).
