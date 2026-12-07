# ZeroSum

**A microservices payment and double-entry ledger system where money is never lost, never created, and never moved
twice, even under retries, partial failures and heavy concurrency.**

Java 21 · Spring Boot 3.5 · Spring Cloud Gateway · Kafka (KRaft) · PostgreSQL 17 · React + TypeScript ·
Testcontainers · Selenium/TestNG · JMeter · Prometheus/Grafana · Docker

## The problem

| Problem | Real-world failure | ZeroSum's fix |
|---|---|---|
| Duplicate requests | Network drops, client retries, customer charged twice | Idempotency keys (claim + effect + stored response in one DB transaction) |
| Race conditions | Two simultaneous withdrawals both pass the balance check, balance goes negative | Row locks (`SELECT … FOR UPDATE`) taken in id order + `@Version` as a safety net + bounded retry |
| Partial failure across services | Debit succeeds, credit service crashes, money vanishes | Orchestrated Saga with compensation + Transactional Outbox + idempotent consumers |
| Auditability | Corrupted balance, nobody can explain it | Append-only double-entry ledger (DB-enforced) + daily reconciliation |

**The invariant behind the name:** every journal entry's debits equal its credits, so the sum over the whole ledger is
always **zero**. Money enters or leaves only through deposits and withdrawals against the system account `CASH-0000`.

## Architecture

```mermaid
flowchart LR
    B[Browser<br/>React SPA] -->|/api| G[api-gateway :8080<br/>JWT · routing · rate limit<br/>correlation id · size limit]
    G --> A[account-service :8081<br/>auth, accounts, balances]
    G --> P[payment-service :8082<br/>transfers, Saga orchestrator]
    G --> L[ledger-service :8083<br/>journal, reconciliation]
    G --> N[notification-service :8084<br/>alerts]

    P <-->|account commands / events| K[(Kafka)]
    A <--> K
    A -->|ledger commands| K
    P -->|ledger commands, transfer events| K
    K --> L
    K --> N
    L -->|REST: all balances| A
    P -->|REST: account lookups| A

    A --- DA[(account_db)]
    P --- DP[(payment_db)]
    L --- DL[(ledger_db)]
    N --- DN[(notification_db)]

    PR[Prometheus] -.scrape.-> A & P & L & N & G
    GR[Grafana] -.-> PR
```

- **Database per service** (one Postgres container, four databases, four login roles). No service reads another's
  tables.
- **Synchronous REST** only for reads that need an answer now (account lookups, reconciliation's balance snapshot).
  Every money movement goes through **Kafka**, written via each service's **outbox**.
- The **gateway** is the only public entry point. Services also validate the JWT themselves (defence in depth).

### Transfer Saga

```mermaid
sequenceDiagram
    autonumber
    actor C as Client
    participant P as payment-service (orchestrator)
    participant A as account-service
    participant L as ledger-service
    participant N as notification-service

    C->>P: POST /transfers (Idempotency-Key)
    P->>P: 1 tx: Transfer PENDING + idempotency record + outbox(DEBIT)
    P-->>C: 201 PENDING
    P->>A: DEBIT amount+fee (via Kafka)
    alt debit rejected (e.g. INSUFFICIENT_FUNDS)
        A->>P: DEBIT_FAILED
        P->>P: FAILED, nothing moved
    else debited
        A->>P: DEBITED
        P->>A: CREDIT amount
        alt credited
            A->>P: CREDITED
            P->>P: COMPLETED + outbox(RecordJournalEntry, TransferCompleted)
            P->>L: Dr source X+F · Cr dest X · Cr FEES F
        else credit rejected (e.g. destination frozen)
            A->>P: CREDIT_FAILED
            P->>A: REVERSE_DEBIT (compensation, fee included)
            A->>P: DEBIT_REVERSED
            P->>P: FAILED
        end
    end
    P->>N: TransferCompleted / TransferFailed
```

Full diagram and the failure-by-failure table: [docs/transfer-saga-sequence.md](docs/transfer-saga-sequence.md).
Decisions: [docs/decisions](docs/decisions) (Saga orchestration, Outbox, ledger immutability, CORS/public demo).

## Design patterns, and where

| Pattern | Where | Why |
|---|---|---|
| **Factory** | `AccountFactory` (account-service); `JournalEntryRequest.transfer/deposit/withdrawal` (common) | One place creates valid accounts (number, zero balance, status) and balanced journal entries. Posting rules live in one spot. |
| **Strategy** | `FeeStrategy` + `DomesticFeeStrategy`, `InternationalFeeStrategy`, `PremiumFeeStrategy`, picked by `FeeStrategyResolver` (payment-service) | New pricing is a new class, not a new `if`. Domestic 0.1% (min ₹2, max ₹25); international 1% + ₹50; premium: domestic free, international half price. |
| **Saga (orchestration)** | `TransferSagaOrchestrator` (payment-service) | One place owns the transfer state machine and compensation. Easy to trace and to explain. |
| **Transactional Outbox** | `common-messaging`: `Outbox`, `OutboxPublisher` (`FOR UPDATE SKIP LOCKED`) | A state change and the message about it commit atomically. No "saved but never sent". |
| **Idempotent consumer** | `processed_messages` + `INSERT … ON CONFLICT DO NOTHING` in every listener | Kafka delivers at least once; effects happen exactly once. |
| **Observer** | notification-service: `TransferEventListener` → every `NotificationChannel` bean (`EmailChannel`, `SmsChannel`) | Publishers don't know who listens; a new channel is a new bean. |
| **Repository** | Spring Data repositories in every service | Persistence behind an interface; locking queries (`findByIdForUpdate`) are named and documented. |

## How correctness is guaranteed

- **Money type:** `Money` record over `BigDecimal` (scale 2, `HALF_EVEN`), never `double`. The API rejects more than 2
  decimals.
- **Concurrency:** every balance change locks the affected rows with `SELECT … FOR UPDATE`, several rows always in
  ascending id order (a debit locks the source and `FEES-0000`), so no lost updates and no lock-order deadlocks. `@Version` guards paths that don't lock (status changes),
  with a bounded retry.
- **Idempotency (API):** the `Idempotency-Key` claim, the effect and the stored response commit in one transaction.
  The same key with a different body returns `IDEMPOTENCY_CONFLICT`.
- **Idempotency (messages):** every message has an id, and every consumer records it in the same transaction as its
  effect. Each Saga step also has a deterministic `operationId`. A reversal leaves a tombstone, so a late duplicate
  debit can't land after it was compensated.
- **Atomic publish:** state + outbox row in one commit; the publisher retries until Kafka acknowledges (`acks=all`).
- **Ledger:** `ledger_app` (the runtime role) has only `SELECT`/`INSERT` on the journal. An append-only trigger
  blocks `UPDATE`/`DELETE` even for the owner. A deferred constraint trigger rejects any transaction whose entry
  doesn't sum to zero.
- **Reconciliation:** daily at 02:00 IST (and on demand by an admin), compares every account's balance with the
  ledger-derived balance. Re-checks mismatches after a short delay so in-flight transfers aren't false alarms.

## Tech stack

| Area | Choice |
|---|---|
| Backend | Java 21, Spring Boot 3.5 (Web, Data JPA, Validation, Security/OAuth2 resource server, Kafka, Actuator) |
| Gateway | Spring Cloud Gateway (WebFlux), reactive JWT validation |
| Data | PostgreSQL 17, Flyway migrations, database per service |
| Messaging | Apache Kafka 4 (KRaft, no ZooKeeper), JSON payloads, 3 partitions, keyed by transfer id |
| Auth | JWT (HS256) issued by account-service, roles `CUSTOMER`, `ADMIN`, `SERVICE` |
| Frontend | React 19 + TypeScript (Vite), React Router, axios |
| Tests | JUnit 5, AssertJ, Mockito, Testcontainers (Postgres + Kafka), Selenium 4 + TestNG (Page Object Model), JMeter |
| Observability | Micrometer → Prometheus, Grafana dashboard, correlation ids in every log line |
| Ops | Docker (multi-stage), Docker Compose, GitHub Actions CI, Spotless (google-java-format) |

## Run locally (one command)

Prerequisites: Docker Desktop. (For development: JDK 21 and Node 24. Maven is not needed; use `./mvnw`.)

```bash
cp .env.example .env                 # then set real passwords and secrets
docker compose up -d --build --wait  # images compile the code (multi-stage); first build takes a few minutes
```

Then open http://localhost:3000, register, open an account, deposit, and send money to another customer's account
number.

| Component | Host address | Notes |
|---|---|---|
| Frontend | http://localhost:3000 | nginx; proxies `/api` to the gateway |
| API gateway | http://localhost:8080 | the only API entry point (`/readyz`, `/livez` for health) |
| Grafana | http://localhost:3001 | user `admin`, password `GRAFANA_ADMIN_PASSWORD`; dashboard "ZeroSum" |
| Prometheus | http://localhost:9090 | scrapes every service's `/actuator/prometheus` |
| PostgreSQL 17 | `localhost:5432` | databases `account_db`, `payment_db`, `ledger_db`, `notification_db` |
| Kafka 4 (KRaft) | `localhost:9094` | containers use `kafka:9092` |

All ports bind to 127.0.0.1. The services themselves (8081-8084) and the gateway's management port (8090) are
reachable only inside the compose network. The admin user (for the reconciliation page) is created from
`ZEROSUM_ADMIN_EMAIL` / `ZEROSUM_ADMIN_PASSWORD` in `.env`.

<details>
<summary>Running services from source instead (for development)</summary>

```bash
docker compose up -d postgres kafka
./mvnw package -DskipTests
java -jar account-service/target/account-service-0.1.0-SNAPSHOT.jar           # 8081
java -jar payment-service/target/payment-service-0.1.0-SNAPSHOT.jar           # 8082
java -jar ledger-service/target/ledger-service-0.1.0-SNAPSHOT.jar             # 8083
java -jar notification-service/target/notification-service-0.1.0-SNAPSHOT.jar # 8084
java -jar api-gateway/target/api-gateway-0.1.0-SNAPSHOT.jar                   # 8080
cd frontend && npm install && npm run dev   # http://localhost:5173, /api proxied to :8080
```

Run from the repo root so the services find `.env`. Swagger UI: `http://localhost:808{1..4}/swagger-ui/index.html`.
</details>

## Live demo (Vercel + ngrok)

```
Browser → https://<project>.vercel.app (React, Vercel)
        → /api/* (Vercel rewrite)
        → https://<your-domain>.ngrok-free.app (ngrok tunnel)
        → api-gateway on the laptop (Docker Desktop, 127.0.0.1:8080)
        → account / payment / ledger / notification services → Postgres, Kafka
```

Only the gateway is exposed. The demo override ([deploy/docker-compose.demo.yml](deploy/docker-compose.demo.yml))
unpublishes Postgres, Kafka and Prometheus, caps memory (`-Xmx256m` per JVM), sets `restart: unless-stopped` and
the `demo` profile (no Swagger). Grafana stays on `localhost:3001` for screenshots. Browser calls are same-origin
through the rewrite, so there is no CORS ([ADR 0004](docs/decisions/0004-cors-and-public-demo.md)).

One-time setup (you do these; nothing in this repo touches your accounts):

1. Install ngrok (v3). In the ngrok dashboard, copy your authtoken and claim your free static domain.
2. Fill in the demo block of `.env` (git-ignored, never committed):

   ```properties
   NGROK_AUTHTOKEN=<your token>
   NGROK_DOMAIN=your-name.ngrok-free.app
   VERCEL_APP_URL=https://<project>.vercel.app      # after step 3
   LOCAL_GATEWAY_URL=http://localhost:8080
   LOCAL_FRONTEND_URL=http://localhost:3000
   ```
3. In Vercel, import the GitHub repo: root directory `frontend`, framework Vite, build command `npm run build`,
   output directory `dist`, environment variable `VITE_API_BASE_URL=/api`. Put the resulting URL in `VERCEL_APP_URL`.

Before each demo:

4. Run `scripts/start-demo.ps1` (Windows) or `scripts/start-demo.sh`. It:
   - writes `NGROK_DOMAIN` into the rewrite in `frontend/vercel.json`. Vercel can't read `.env`, so the first time
     (or after changing domains) it asks you to commit and push that file so Vercel redeploys.
   - starts the stack with the demo override and waits for `/readyz`;
   - starts `ngrok http 8080 --url https://$NGROK_DOMAIN`, passing the token only to the ngrok process;
   - checks `https://$NGROK_DOMAIN/readyz` and that `$VERCEL_APP_URL/api/...` reaches the gateway (expects 401);
   - prints the demo, public API and local URLs.

   Open the Vercel URL from another device or network (e.g. a phone on mobile data) to confirm. Stop with
   `scripts/stop-demo.ps1` / `.sh`.

Troubleshooting:

- **ngrok warning page instead of data:** the frontend sends `ngrok-skip-browser-warning: true` on every request;
  if you call the API by hand, add that header.
- **502 / "Backend is offline":** the stack or tunnel isn't running. Run the start script and check
  `docker compose ps` and `.demo/ngrok.log`.
- **First request slow:** the JVMs warm up (JIT, connection pools) for a few seconds after start. Click around once
  before presenting.
- **Laptop sleeps:** the tunnel drops. Disable sleep and keep the charger in during demos.

The demo works only while the laptop, Docker and ngrok are running. Keep a recorded demo video as a backup.

**Moving to an always-on server later:** run the same `docker compose -f docker-compose.yml -f
deploy/docker-compose.demo.yml up -d` on any Linux VM, put TLS in front of port 8080 (Caddy or nginx), and change
only the rewrite destination in `frontend/vercel.json`. Nothing in the frontend code changes.

## API overview

All through the gateway (`/api/v1/...`). Every endpoint except register/login needs `Authorization: Bearer <jwt>`.
Errors share one body: `{code, message, traceId, timestamp}` (codes such as `INSUFFICIENT_FUNDS`,
`ACCOUNT_NOT_ACTIVE`, `IDEMPOTENCY_CONFLICT`, `LIMIT_EXCEEDED`, `RATE_LIMITED`).

| Method | Path | Notes |
|---|---|---|
| POST | `/auth/register`, `/auth/login` | login returns `{accessToken, tokenType, expiresIn}` |
| POST / GET | `/accounts`, `/accounts/{id}` | open (`{"type":"SAVINGS"\|"CURRENT"\|"PREMIUM"}`), list own, get one |
| POST | `/accounts/{id}/deposit`, `/accounts/{id}/withdraw` | `Idempotency-Key` required; ledger entry against `CASH-0000` |
| POST | `/transfers` | `Idempotency-Key` required; `{sourceAccountId, destinationAccountNumber, amount, type}` → 201 `PENDING` |
| GET | `/transfers/{id}`, `/transfers?accountId=` | poll until `COMPLETED` / `FAILED` (with `failureCode`) |
| GET | `/ledger/accounts/{id}/entries` | the account's journal lines (read-only; no update/delete endpoints exist) |
| GET | `/notifications` | the caller's latest alerts |
| POST / GET | `/admin/reconciliation/run`, `/admin/reconciliation/reports` | `ADMIN` only |

Transfers are capped at ₹2,00,000 each. `/internal/**` (service-to-service) is never routed by the gateway.

## Tests and results

| Layer | What | Count |
|---|---|---|
| Unit | Money, posting rules, fee strategies, state machine, balance comparison, factories | `./mvnw test` |
| Integration (`*IT`) | Real Postgres + Kafka (Testcontainers): 100 concurrent withdrawals (exactly 50 succeed, never negative), idempotency (same key/different body, concurrent same key), Saga happy path + compensation through a real broker, duplicate delivery, reversal tombstones, ledger immutability (role + trigger), reconciliation, gateway routing/JWT/rate limit/size limit | `./mvnw verify` (needs Docker) |
| E2E | Selenium 4 + TestNG, Page Object Model, headless Chrome: register/login, wrong password, route guard, open + fund, transfer to COMPLETED, history + ledger, insufficient funds → FAILED with balance unchanged, unknown payee, admin-only page, reconciliation with 0 mismatches | 10, `./mvnw -f e2e-tests/pom.xml test` against the running stack |
| Load | JMeter: 20 users × 25 transfers, each retried with the same key | [load-tests/](load-tests) |

**Load results** (whole stack on one laptop, [details](load-tests/results/summary.md)):

| Metric | Result |
|---|---|
| Requests | 5,397, **0 errors** |
| POST transfer | p50 193 ms, p95 556 ms |
| Same-key retry | p50 67 ms (returns the original transfer) |
| Transfer end-to-end (POST → COMPLETED through the Saga) | p50 931 ms, p95 1.86 s |
| After the run | all 500 transfers COMPLETED, no duplicates, **reconciliation 0 mismatches, ledger total 0.00** |

**Grafana:** _screenshot placeholder: `docs/images/grafana.png` (dashboard "ZeroSum": transfers completed/failed,
gateway traffic by status, p95 latency, 5xx, Kafka throughput, heap, DB connections)._

CI (GitHub Actions) runs `./mvnw verify` and the frontend build on every push and pull request. There is no
deployment workflow.

## What changes for real production

- **Secrets:** a vault or a cloud secret manager instead of `.env`; asymmetric JWT signing (RS256/JWKS) so services
  hold only a public key; short-lived tokens with refresh.
- **Kafka:** 3+ brokers, replication factor 3, `min.insync.replicas=2`, schema registry (Avro/Protobuf) instead of
  JSON strings, dead-letter topics with alerting instead of log-and-skip after retries.
- **Outbox:** CDC (Debezium) instead of polling, for lower latency and less DB load.
- **Database:** managed Postgres with replicas, PITR backups, partitioned journal tables, a separate database
  server per service where the blast radius matters.
- **Gateway:** distributed rate limiting (Redis or the edge/WAF), trusted-proxy-hop handling for client IPs, mTLS
  between services.
- **Ops:** Kubernetes with liveness/readiness probes (already exposed), horizontal scaling, distributed tracing
  (OpenTelemetry) on top of the correlation ids, alerting on reconciliation mismatches and stuck Sagas.
- **Compliance:** audit logs of who did what, PII encryption at rest, data retention policies.

## Future improvements

- Saga timeouts: a scheduler that finds transfers stuck in `DEBITED`/`COMPENSATING` and re-drives or escalates them.
- Real currencies and FX for international transfers (currently INR only; the type only drives the fee).
- Push notifications and real email/SMS providers behind the existing `NotificationChannel` interface.
- Statements and search over the ledger; pagination on all list endpoints.
- Kubernetes manifests (kind/minikube) and a staging environment.

## Repository layout

```
common/                shared kernel: Money, error codes, posting rules, event records
common-web/            JWT security, error handling, correlation id, REST client helpers
common-messaging/      Transactional Outbox + idempotent-consumer support (auto-configured)
account-service/       auth, accounts, balances (row locks), Saga participant
payment-service/       transfers, idempotency, fees (Strategy), Saga orchestrator
ledger-service/        append-only double-entry journal, reconciliation
notification-service/  transfer alerts via mock Email/SMS channels (Observer)
api-gateway/           Spring Cloud Gateway: JWT, routing, rate limit, size limit
frontend/              React + TypeScript SPA (Vite), nginx image, vercel.json
e2e-tests/             Selenium + TestNG (Page Object Model)
load-tests/            JMeter plan and results
deploy/                Dockerfile, Postgres init, Prometheus, Grafana, demo override
scripts/               start/stop demo
docs/                  Saga sequence, ADRs, interview notes
```

See [docs/INTERVIEW_NOTES.md](docs/INTERVIEW_NOTES.md) for likely questions about each decision.
