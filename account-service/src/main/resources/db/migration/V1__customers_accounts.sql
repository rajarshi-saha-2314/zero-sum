CREATE TABLE customers (
    id            UUID         PRIMARY KEY,
    email         VARCHAR(254) NOT NULL UNIQUE,   -- stored lower-cased by the application
    password_hash VARCHAR(100) NOT NULL,          -- BCrypt
    full_name     VARCHAR(100) NOT NULL,
    role          VARCHAR(20)  NOT NULL CHECK (role IN ('CUSTOMER', 'ADMIN')),
    created_at    TIMESTAMPTZ  NOT NULL
);

CREATE TABLE accounts (
    id             UUID          PRIMARY KEY,
    account_number VARCHAR(20)   NOT NULL UNIQUE,
    customer_id    UUID          REFERENCES customers (id),   -- NULL only for system accounts
    type           VARCHAR(20)   NOT NULL CHECK (type IN ('SAVINGS', 'CURRENT', 'PREMIUM', 'SYSTEM')),
    status         VARCHAR(20)   NOT NULL CHECK (status IN ('ACTIVE', 'FROZEN', 'CLOSED')),
    currency       CHAR(3)       NOT NULL,
    balance        NUMERIC(19, 2) NOT NULL DEFAULT 0,
    version        BIGINT        NOT NULL DEFAULT 0,
    created_at     TIMESTAMPTZ   NOT NULL,
    updated_at     TIMESTAMPTZ   NOT NULL,
    -- Database backstop for the "no overdraft" rule. System accounts are exempt: CASH-0000 goes
    -- negative as money enters the bank, which keeps SUM(balance) over all accounts at exactly 0.
    CONSTRAINT balance_non_negative CHECK (balance >= 0 OR type = 'SYSTEM'),
    CONSTRAINT owner_matches_type CHECK ((type = 'SYSTEM') = (customer_id IS NULL))
);

CREATE INDEX idx_accounts_customer_id ON accounts (customer_id);
