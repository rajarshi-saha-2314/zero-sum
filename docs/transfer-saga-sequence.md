# Transfer Saga (orchestrated by payment-service)

Every arrow between services is a Kafka message written through a **Transactional Outbox** and
consumed by an **idempotent consumer** (`processed_messages`). Messages are keyed by transfer id, so
one transfer's messages stay in order.

```mermaid
sequenceDiagram
    autonumber
    actor C as Client
    participant P as payment-service<br/>(orchestrator)
    participant K as Kafka
    participant A as account-service
    participant L as ledger-service
    participant N as notification-service

    C->>P: POST /api/v1/transfers (Idempotency-Key)
    P->>P: one DB tx: Transfer(PENDING) + idempotency record + outbox(DebitCommand)
    P-->>C: 201 PENDING
    P->>K: OutboxPublisher: DebitCommand
    K->>A: DebitCommand
    A->>A: one tx: debit amount+fee (row lock), fee to FEES-0000, processed + outbox(reply)
    A->>K: AccountDebited / DebitFailed

    alt DebitFailed (e.g. INSUFFICIENT_FUNDS)
        K->>P: DebitFailed
        P->>P: FAILED + outbox(TransferFailed)
    else AccountDebited
        K->>P: AccountDebited
        P->>P: DEBITED + outbox(CreditCommand)
        P->>K: CreditCommand
        K->>A: CreditCommand
        alt AccountCredited
            A->>K: AccountCredited
            K->>P: AccountCredited
            P->>P: COMPLETED + outbox(RecordJournalEntry, TransferCompleted)
            P->>K: RecordJournalEntry
            K->>L: RecordJournalEntry -> Dr source X+F, Cr dest X, Cr FEES F
        else CreditFailed (e.g. destination frozen)
            A->>K: CreditFailed
            K->>P: CreditFailed
            P->>P: COMPENSATING + outbox(ReverseDebitCommand)
            P->>K: ReverseDebitCommand
            K->>A: ReverseDebitCommand
            A->>A: refund amount+fee, leave reversal tombstone
            A->>K: DebitReversed
            K->>P: DebitReversed
            P->>P: FAILED + outbox(TransferFailed)
        end
    end
    P->>K: TransferCompleted / TransferFailed
    K->>N: notify sender and receiver (mock email/SMS)
```

## Why money can't be lost, created or moved twice

| Failure | What happens |
|---|---|
| Client retries POST | Same `Idempotency-Key` returns the original transfer; nothing new is queued. |
| payment-service crashes after saving | The DebitCommand is in the outbox in the same commit; the publisher sends it after restart. |
| Kafka delivers a command twice | account-service finds the message id in `processed_messages`; the step is also keyed by `operationId`. |
| A reply is delivered twice | payment-service ignores the duplicate message id; out-of-state events are ignored too. |
| Credit fails after debit | Compensation reverses the debit **including the fee**. |
| Reversal overtakes a late debit | The reversal leaves a tombstone; the late debit is refused (`OPERATION_ALREADY_REVERSED`). |
| Ledger entry missing or wrong | Nightly reconciliation compares every account with the ledger and reports differences. |
