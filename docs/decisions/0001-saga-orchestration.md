# 0001: Orchestrated Saga in payment-service

**Status:** accepted

**Context.** A transfer touches two accounts (possibly two databases in the future) and the ledger.
A distributed transaction (2PC) would couple the services and block on failures.

**Decision.** payment-service orchestrates the transfer as a Saga: it sends one command at a time
(debit, credit, reverse-debit) and reacts to each reply. The state machine lives in one place
(`TransferStatus`, `TransferSagaOrchestrator`). Compensation for a failed credit is a reverse-debit.

**Alternatives.** Choreography (each service reacts to the others' events) has no central
coordinator, but the flow is spread across services and harder to follow and test.

**Consequences.** Transfers are eventually consistent: `POST` returns `PENDING` and the client polls.
The orchestrator must handle duplicates and out-of-order events (dedupe + state guards).
