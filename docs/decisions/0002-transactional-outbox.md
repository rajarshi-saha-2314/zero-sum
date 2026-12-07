# 0002: Transactional Outbox

**Status:** accepted

**Context.** Writing to the database and publishing to Kafka are two systems. Doing both directly
can lose a message (DB commits, publish fails) or send a phantom one (publish succeeds, DB rolls back).

**Decision.** Services write outgoing messages to an `outbox_events` table in the same transaction
as the state change. `OutboxPublisher` polls unsent rows (`FOR UPDATE SKIP LOCKED`), publishes them,
and marks them sent after Kafka acknowledges.

**Consequences.** Delivery is at-least-once, so every consumer is idempotent: it records the message
id in `processed_messages` in the same transaction as its effects. Polling adds ~200 ms latency;
CDC (Debezium) would remove it but adds infrastructure.
