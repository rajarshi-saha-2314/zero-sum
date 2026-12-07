-- CASH-0000: the bank's view of money outside the system (deposits in, withdrawals out).
-- FEES-0000: collects transfer fees.
-- Fixed UUIDs so other services (ledger, payment) can refer to them deterministically.
INSERT INTO accounts (id, account_number, customer_id, type, status, currency, balance, version, created_at, updated_at)
VALUES
    ('00000000-0000-0000-0000-000000000001', 'CASH-0000', NULL, 'SYSTEM', 'ACTIVE', 'INR', 0, 0, now(), now()),
    ('00000000-0000-0000-0000-000000000002', 'FEES-0000', NULL, 'SYSTEM', 'ACTIVE', 'INR', 0, 0, now(), now());
