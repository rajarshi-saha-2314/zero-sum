-- One row per transfer step applied to an account (debit, credit, reversal). It serves three jobs:
--  1. Idempotency: a retried step with the same operation_id is answered from here, not re-applied.
--  2. Safe compensation: a reversal only gives money back if a matching debit really happened.
--  3. Tombstone: a reversal is recorded even when no debit happened yet, so a late, retried debit
--     for the same transfer is refused instead of taking money after the transfer was abandoned.
CREATE TABLE account_operations (
    operation_id UUID           PRIMARY KEY,
    transfer_id  UUID           NOT NULL,
    account_id   UUID           NOT NULL REFERENCES accounts (id),
    type         VARCHAR(20)    NOT NULL CHECK (type IN ('DEBIT', 'CREDIT', 'REVERSE_DEBIT')),
    amount       NUMERIC(19, 2) NOT NULL CHECK (amount > 0),   -- for DEBIT: amount + fee
    created_at   TIMESTAMPTZ    NOT NULL,
    -- Each step happens at most once per transfer, whatever operation id a caller sends.
    CONSTRAINT one_step_per_transfer UNIQUE (transfer_id, type)
);
