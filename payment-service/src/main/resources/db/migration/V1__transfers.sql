CREATE TABLE transfers (
    id                      UUID           PRIMARY KEY,
    initiated_by            UUID           NOT NULL,
    source_account_id       UUID           NOT NULL,
    source_customer_id      UUID           NOT NULL,
    destination_account_id  UUID           NOT NULL,
    destination_customer_id UUID           NOT NULL,
    amount                  NUMERIC(19, 2) NOT NULL CHECK (amount > 0),
    fee                     NUMERIC(19, 2) NOT NULL CHECK (fee >= 0),
    currency                CHAR(3)        NOT NULL,
    type                    VARCHAR(20)    NOT NULL CHECK (type IN ('DOMESTIC', 'INTERNATIONAL')),
    status                  VARCHAR(20)    NOT NULL CHECK (status IN
                                ('PENDING', 'DEBITED', 'CREDITED', 'COMPLETED', 'COMPENSATING', 'FAILED')),
    failure_code            VARCHAR(50),
    version                 BIGINT         NOT NULL DEFAULT 0,
    created_at              TIMESTAMPTZ    NOT NULL,
    updated_at              TIMESTAMPTZ    NOT NULL,
    CONSTRAINT different_accounts CHECK (source_account_id <> destination_account_id)
);

-- Transfer history is read per account, newest first.
CREATE INDEX idx_transfers_source      ON transfers (source_account_id, created_at DESC);
CREATE INDEX idx_transfers_destination ON transfers (destination_account_id, created_at DESC);
