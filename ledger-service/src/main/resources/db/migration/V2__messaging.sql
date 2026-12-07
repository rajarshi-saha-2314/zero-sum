-- Idempotent consumer for zerosum.ledger.commands (the ledger publishes nothing, so no outbox).
CREATE TABLE processed_messages (
    message_id   UUID        PRIMARY KEY,
    processed_at TIMESTAMPTZ NOT NULL
);

-- The shared messaging module maps the outbox too; the table exists but stays empty here.
CREATE TABLE outbox_events (
    id          UUID         PRIMARY KEY,
    topic       VARCHAR(100) NOT NULL,
    message_key VARCHAR(100) NOT NULL,
    payload     TEXT         NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL,
    sent_at     TIMESTAMPTZ
);

GRANT SELECT, INSERT ON processed_messages TO ${appRole};
GRANT SELECT, INSERT, UPDATE ON outbox_events TO ${appRole};
