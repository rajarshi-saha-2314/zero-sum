-- Transactional Outbox: messages are written in the same transaction as the state change, then
-- published to Kafka by OutboxPublisher (at-least-once).
CREATE TABLE outbox_events (
    id          UUID         PRIMARY KEY,
    topic       VARCHAR(100) NOT NULL,
    message_key VARCHAR(100) NOT NULL,
    payload     TEXT         NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL,
    sent_at     TIMESTAMPTZ
);

CREATE INDEX idx_outbox_events_unsent ON outbox_events (created_at) WHERE sent_at IS NULL;

-- Idempotent consumers: a message id is recorded in the same transaction as its effects, so a
-- redelivered message is ignored.
CREATE TABLE processed_messages (
    message_id   UUID        PRIMARY KEY,
    processed_at TIMESTAMPTZ NOT NULL
);
