# Load test results

**Run:** 2026-12-07, `transfer-load.jmx`, 20 virtual users, 10 s ramp-up, 25 transfers each (500 transfers,
500 same-key retries). Whole stack in Docker Desktop on one Windows laptop (5 JVMs, Postgres, Kafka, Prometheus,
Grafana); JMeter in a container on the compose network, through the gateway.

| Request | Samples | Errors | Mean (ms) | p50 | p90 | p95 | p99 |
|---|---:|---:|---:|---:|---:|---:|---:|
| POST transfer | 500 | 0% | 226 | 193 | 429 | 556 | 760 |
| POST transfer (retry, same key) | 500 | 0% | 88 | 67 | 170 | 229 | 369 |
| GET transfer status | 4,314 | 0% | 80 | 61 | 160 | 207 | 328 |
| **Transfer end-to-end** (POST until COMPLETED) | 500 | 0% | 1,005 | 931 | 1,670 | 1,857 | 2,156 |
| Register / Login (bcrypt) | 20 / 20 | 0% | 259 / 256 | 229 / 238 | 510 / 426 | 531 / 587 | - |
| **All requests** | **5,397** | **0%** | 96 | 69 | 201 | 262 | 489 |

Throughput: ~98 requests/s overall, ~9.4 completed transfers/s (each user waits for its transfer to finish
before sending the next, so this is a closed-loop test, not a maximum-throughput test).

## Correctness under load

Checked after the run:

- **All 500 transfers COMPLETED**; none stuck in an intermediate state.
- **500 client retries with the same `Idempotency-Key` returned the original transfer**; no duplicate payment
  (JSR223 assertion, 0 failures).
- **Reconciliation: 0 mismatches** across 33 accounts; ledger total (credits − debits over all accounts,
  including CASH and FEES) **exactly 0.00**.
- Prometheus: `zerosum_transfers_finished_total{outcome="completed"}` matched.

## Reading the numbers

- A retry is ~2.5x cheaper than the first POST: it is one indexed lookup of the idempotency key, with no account
  lookups and no outbox write.
- End-to-end time (~0.9 s median) is dominated by the Saga's hops through Kafka (3 topics, 4 consumers) and the
  200 ms outbox poll interval in each of two services. Lowering `zerosum.outbox.poll-interval` or publishing right
  after commit (and keeping the poller only as a fallback) would cut it the most.
- Login is deliberately slow (bcrypt).
