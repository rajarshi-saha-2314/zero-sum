# ZeroSum: interview notes

Short answers to the questions an interviewer is likely to ask, grouped by topic. Each answer names the code that
backs it.

## The 30-second pitch

ZeroSum moves money between accounts across five microservices so that money is never lost, never created and
never moved twice. It uses idempotency keys for client retries, row locks for concurrency, an orchestrated Saga
with a Transactional Outbox for cross-service consistency, and an append-only double-entry ledger with daily
reconciliation for auditability. Under load (500 transfers, each retried with the same key), reconciliation found
zero mismatches and the ledger summed to exactly zero.

## Money and the ledger

**Why `BigDecimal` and not `double`?**
Binary floating point can't represent 0.10 exactly; errors accumulate. `Money` (common) wraps `BigDecimal` at
scale 2 with `HALF_EVEN` (banker's rounding, no upward bias over many operations) and carries a currency, so
adding INR to USD fails loudly. The API rejects more than 2 decimals.

**Why not `long` paise?**
Also valid, and faster. `BigDecimal` reads naturally in code and SQL (`NUMERIC(19,2)`) and makes the fee/rate
math (0.1%, half-price) explicit about rounding. The trade-off was readability over raw speed.

**What does "double-entry" mean here?**
Every journal entry has two or more lines. Debits equal credits. A transfer of X with fee F is: debit source X+F,
credit destination X, credit FEES-0000 F. A deposit is debit CASH-0000, credit the account. The factory methods on
`JournalEntryRequest` hold these posting rules, in one place.

**How is the ledger made immutable?**
Three layers. (1) There is no update/delete API. (2) The service connects as `ledger_app`, which has only
`SELECT`/`INSERT`. Flyway migrates as the owner `ledger_user`. (3) A trigger rejects `UPDATE`/`DELETE` even for
the owner. Corrections are new reversing entries, like real accounting. A deferred constraint trigger checks at
commit that each entry sums to zero, so even a bug in the service can't write an unbalanced entry.

**What is reconciliation and why do you need it if everything is transactional?**
The account balances (account-service) and the ledger (ledger-service) live in different databases, updated by
different transactions linked by Kafka. Reconciliation is the independent check that they agree. It derives every
account's balance from the ledger (credits − debits) and compares it with account-service. It runs daily at
02:00 IST via `@Scheduled`, plus an admin endpoint. A mismatch is re-checked after a few seconds, because a transfer in
flight is legitimately "ahead" in account-service for a moment.

## Concurrency

**Two withdrawals hit the same account at the same time. What happens?**
Both transactions run `SELECT … FOR UPDATE` on the account row (`AccountRepository.findByIdForUpdate`). The second
waits until the first commits, then sees the new balance and fails cleanly if funds are short. `BalanceConcurrencyIT`
fires 100 concurrent ₹10 withdrawals at ₹500: exactly 50 succeed and the balance ends at 0.

**Why pessimistic locks rather than optimistic (`@Version`) only?**
Balance updates on a hot account are high-contention. With optimistic locking most attempts would fail and retry,
and that wastes work and adds latency. Row locks serialise them cheaply. `@Version` stays on the entity as a safety
net for paths that don't lock (freeze/close), with a bounded retry (`OptimisticLockRetry`), and each retry is a fresh
transaction.

**How do you avoid deadlocks?**
When a step locks more than one row (a debit locks the source and FEES-0000), `AccountLocks` always locks in
ascending id order. Two transactions can't each hold a lock the other needs.

## Idempotency

**The client times out and retries a transfer. Why isn't it paid twice?**
The client sends an `Idempotency-Key` (the UI generates a new UUID per submit; a client that retries must resend the same key). In ONE
transaction, payment-service claims the key, creates the transfer and stores a pointer to the response. A retry
finds the key and returns the original transfer. Concurrent requests with the same key race on the unique
constraint; exactly one wins (`tenConcurrentRequestsWithOneKeyCreateExactlyOneTransfer`). The same key with a
different body returns `IDEMPOTENCY_CONFLICT`. Keys expire after 24 h.

**And inside the system, where Kafka may redeliver?**
Every message has an id, and every consumer inserts it into `processed_messages` (`ON CONFLICT DO NOTHING`) in the
same transaction as its effect. If the row already exists, the message is a duplicate and is skipped. Saga steps
also carry a deterministic `operationId`, so a step applied twice is a no-op. That gives effectively-once processing
on top of at-least-once delivery.

## Saga and Outbox

**Why a Saga instead of a distributed transaction (2PC/XA)?**
2PC needs every participant to support it, holds locks across the network while waiting for the coordinator, and
blocks if the coordinator dies. A Saga is a sequence of local transactions with compensating actions. Each service
stays autonomous and the system stays available. The cost is eventual consistency: a transfer is `PENDING` for a
moment.

**Orchestration or choreography? Why?**
Orchestration: payment-service (`TransferSagaOrchestrator`) owns the state machine (PENDING → DEBITED → COMPLETED, or
→ COMPENSATING → FAILED). With choreography the flow is spread across services' listeners and harder to trace and
change. For a money flow, one place that answers "where is this transfer?" is worth it (ADR 0001).

**What if the credit fails after the debit succeeded?**
The account-service reply is CREDIT_FAILED. The orchestrator moves to COMPENSATING and sends REVERSE_DEBIT, which refunds
amount + fee. On DEBIT_REVERSED the transfer is FAILED and the customer is notified. Net effect: nothing moved.

**What if the reversal arrives before a delayed debit?**
The reversal leaves a tombstone for that transfer. When the late debit arrives, it is refused
(`OPERATION_ALREADY_REVERSED`). Without this, money could be debited after compensation and lost.

**What problem does the Transactional Outbox solve?**
The "dual write". If a service commits to its DB and then publishes to Kafka, a crash in between leaves state changed
but no message sent. If it publishes first, a rollback leaves a message about something that never happened. With the
outbox, the message is inserted into an `outbox_events` table in the same transaction as the state change. A poller
(`OutboxPublisher`, `FOR UPDATE SKIP LOCKED` so several instances don't double-send) publishes it, and marks it sent
only after Kafka acknowledges. Delivery is at-least-once, and consumers are idempotent (ADR 0002).

**Why key messages by transfer id?**
Kafka orders messages only within a partition. Keying by transfer id keeps one transfer's messages in order while
different transfers spread across 3 partitions.

**What happens to a message that keeps failing?**
`DefaultErrorHandler` retries 10 times, 1 s apart, then logs and skips. Business rejections aren't failures: they
become FAILED replies. Only infrastructure errors are retried. In production I'd route exhausted messages to a
dead-letter topic with an alert.

**What if a transfer gets stuck (e.g. a service is down for hours)?**
The outbox keeps the message until the service is back; nothing is lost. Messages wait, then resume. What's missing is a
timeout sweeper that alerts on transfers stuck in DEBITED/COMPENSATING. That's listed under future improvements, and
reconciliation would flag any money discrepancy.

## Microservices and boundaries

**Why these five services?**
They follow different responsibilities and data ownership. Accounts own balances. Payments own the transfer
lifecycle and fees. The ledger owns the immutable history. Notifications are a pure consumer. The gateway is the
edge. Each has its own database, so no service can reach into another's tables.

**Isn't one Postgres container a single point of failure?**
For a laptop, yes: one container with four databases and four login roles keeps memory low while keeping data
isolation. In production each service would get its own managed database (or at least its own server for the
ledger).

**Where do you still use synchronous REST, and why?**
Only for reads that need an immediate answer. payment-service looks up the destination account by number before
accepting a transfer, so a typo fails fast with 404. Reconciliation snapshots all balances. Every money movement is
asynchronous.

## Security

**How does authentication work?**
account-service issues a JWT (HS256, issuer `zerosum`, `role` claim, 1 h TTL) after checking a bcrypt password.
The gateway validates signature, issuer and expiry before routing. Each service validates it again (defence in
depth). `/internal/**` endpoints require a `SERVICE` token and are never routed by the gateway. Admin endpoints
require `ADMIN`.

**Why HS256 and not RS256?**
It's simpler for a demo: one shared secret from `.env`. The downside is that every service holding the secret could
mint tokens. In production I'd use RS256/JWKS so only the issuer holds the private key.

**What did you do because the demo URL is public?**
Only the gateway is published. It routes `/api/**` only, requires a JWT except for register/login, rate-limits per
client IP (429 `RATE_LIMITED`), caps bodies at 64 KB (413), and serves only `/livez`/`/readyz`. Actuator is on an
unpublished port, and Swagger is disabled in the `demo` profile. Secrets are never committed: they live in `.env` (git-ignored),
including the ngrok token, which the start script hands only to the ngrok process.

**Why no CORS?**
The browser only ever calls the relative `/api` path. Vercel's rewrite (and the Vite proxy / nginx locally)
forwards it to the gateway, so every request is same-origin. A config-driven allowed-origins list exists but is
empty (ADR 0004).

**How does the gateway know the real client IP behind Vercel and ngrok?**
`server.forward-headers-strategy: framework` applies `X-Forwarded-For`. Caveat: Spring takes the leftmost entry,
which a client hitting ngrok directly could spoof. In production I'd trust a fixed number of proxy hops or rate-limit
at the edge.

## Patterns

**Where's the Strategy pattern?**
Fees. `FeeStrategy` has three implementations: domestic is 0.1% clamped to ₹2–₹25; international is 1% + ₹50; premium
is free domestic and half-price international. `FeeStrategyResolver` picks one by transfer type and account type.
Adding a student tariff is a new class, not a new `if`.

**Factory?**
`AccountFactory` creates valid accounts (unique `ZS` + 10-digit number, zero INR balance, ACTIVE). The
`JournalEntryRequest` static factories build balanced entries for each posting rule.

**Observer?**
notification-service: `TransferEventListener` receives TransferCompleted/Failed from Kafka and notifies every
`NotificationChannel` bean (mock Email and SMS that only log). Publishers don't know the subscribers; a new channel is
a new bean.

## Testing

**How do you test concurrency and failures, not just happy paths?**
Integration tests run against real Postgres and Kafka via Testcontainers, not H2 or mocks, because locking and
`ON CONFLICT` semantics are database-specific. They cover 100 concurrent withdrawals, 10 concurrent same-key
requests, duplicate Kafka delivery, credit-failure compensation through a real broker, reversal tombstones, and
attempts to update or delete ledger rows (rejected by role and trigger).

**What do the E2E tests cover?**
Selenium + TestNG with the Page Object Model (`e2e-tests/.../pages`). The 10 tests cover the full user journey through
the real stack in headless Chrome: register, fund, transfer to COMPLETED, history and ledger lines, insufficient funds
→ FAILED with balance unchanged, route guards, admin reconciliation with zero mismatches.

**What did the load test show?**
5,397 requests with 0 errors. POST transfer p95 556 ms. A same-key retry is ~3x cheaper (p50 67 ms). The Saga takes
~0.9 s median end to end, mostly Kafka hops plus a 200 ms outbox poll in two services. Afterwards all 500 transfers had
COMPLETED, there were no duplicates, reconciliation showed 0 mismatches, and the ledger total was 0.00. The easiest
latency win would be publishing right after commit and keeping the poller only as a fallback.

## Observability

**How would you debug one transfer across five services?**
The gateway assigns an `X-Correlation-Id` that is in every log line (MDC). Kafka listeners put the transfer id in the
MDC. Prometheus scrapes every service, and the Grafana dashboard shows transfers completed/failed, p95 latency, 5xx,
429s, Kafka throughput, heap and DB connections. Next step: OpenTelemetry tracing.

## What I'd change for production

Multi-broker Kafka (RF 3, `min.insync.replicas=2`), a schema registry, and dead-letter topics. CDC (Debezium) instead of
outbox polling. RS256 JWTs and a secret manager. A Redis or edge rate limiter. Managed Postgres with PITR. Kubernetes
with the existing probes. A stuck-Saga sweeper with alerts. Real FX for international transfers.

## Things I would admit I simplified

- Single-currency (INR); "international" only changes the fee.
- Notifications are mock channels, and an alert can be lost if the service crashes between commit and send.
- In-memory rate limiting works per gateway instance.
- One Postgres container for four databases.
