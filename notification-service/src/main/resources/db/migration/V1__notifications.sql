-- One row per message "sent" (mock channels only log). Kept so a customer can see their alerts.
CREATE TABLE notifications (
    id           UUID         PRIMARY KEY,
    recipient_id UUID         NOT NULL,
    transfer_id  UUID         NOT NULL,
    channel      VARCHAR(10)  NOT NULL,
    event_type   VARCHAR(30)  NOT NULL,
    message      VARCHAR(500) NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL
);
CREATE INDEX idx_notifications_recipient ON notifications (recipient_id, created_at DESC);

-- Idempotent consumer for zerosum.transfer.events.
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
