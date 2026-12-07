-- Remembers the outcome of deposit/withdraw requests so a retried request is answered from here
-- instead of moving money twice. The primary key is what makes concurrent duplicates safe: the
-- second INSERT blocks until the first transaction finishes, then sees the existing row.
CREATE TABLE idempotency_records (
    idempotency_key UUID        PRIMARY KEY,
    customer_id     UUID        NOT NULL,
    request_hash    CHAR(64)    NOT NULL,   -- SHA-256 (hex) of operation + account + amount + customer
    response_status INT,
    response_body   JSONB,
    created_at      TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_idempotency_records_created_at ON idempotency_records (created_at);
