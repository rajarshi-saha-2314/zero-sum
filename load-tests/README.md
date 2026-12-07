# Load tests (JMeter)

`transfer-load.jmx`: each virtual user registers, opens and funds an account once, then loops:

1. `POST /api/v1/transfers` with a fresh `Idempotency-Key`
2. the same request again with the same key (a client retry); asserts the same transfer id comes back
3. polls `GET /api/v1/transfers/{id}` until `COMPLETED`/`FAILED`

"Transfer end-to-end" times steps 1-3: the whole asynchronous Saga (debit, credit, ledger entry) as a user sees it.

## Run

With the stack up (`docker compose up -d`). Every virtual user shares one IP, so raise the gateway's per-IP limit
for the run, then restore it:

```bash
RATE_LIMIT_PER_MINUTE=1000000 docker compose up -d api-gateway
docker run --rm --network zerosum_default -v "$PWD/load-tests:/tests" justb4/jmeter:latest \
  -n -t /tests/transfer-load.jmx -Jhost=api-gateway -Jport=8080 -Jthreads=20 -Jrampup=10 -Jloops=25 \
  -l /tests/results/results.jtl -e -o /tests/results/report
docker compose up -d api-gateway
```

Properties: `host`, `port`, `threads` (20), `rampup` (10 s), `loops` (25). The HTML report lands in
`results/report/` (git-ignored). The latest numbers are in [results/summary.md](results/summary.md).
