-- Double-entry ledger. Append-only: rows are inserted once and never changed.
-- balance(account) = SUM(credits) - SUM(debits) over its lines.

CREATE TABLE journal_entries (
    id          UUID          PRIMARY KEY,
    -- One entry per business event ("TRANSFER:<id>", "DEPOSIT:<key>"); makes recording idempotent.
    reference   VARCHAR(100)  NOT NULL,
    type        VARCHAR(20)   NOT NULL,
    currency    CHAR(3)       NOT NULL,
    description VARCHAR(200),
    created_at  TIMESTAMPTZ   NOT NULL,
    CONSTRAINT uq_journal_entries_reference UNIQUE (reference),
    CONSTRAINT chk_journal_entries_type CHECK (type IN ('TRANSFER', 'DEPOSIT', 'WITHDRAWAL'))
);

CREATE TABLE entry_lines (
    id         UUID           PRIMARY KEY,
    entry_id   UUID           NOT NULL REFERENCES journal_entries (id),
    line_no    SMALLINT       NOT NULL,
    account_id UUID           NOT NULL,
    direction  VARCHAR(6)     NOT NULL,
    amount     NUMERIC(19, 2) NOT NULL,
    CONSTRAINT uq_entry_lines_entry_line UNIQUE (entry_id, line_no),
    CONSTRAINT chk_entry_lines_direction CHECK (direction IN ('DEBIT', 'CREDIT')),
    CONSTRAINT chk_entry_lines_amount_positive CHECK (amount > 0)
);

CREATE INDEX idx_entry_lines_account ON entry_lines (account_id);

-- Zero-sum, enforced by the database too: at COMMIT every entry must have at least two lines and
-- its debits must equal its credits. DEFERRED, because the entry and its lines are inserted one
-- row at a time and only the finished set has to balance.
CREATE FUNCTION assert_entry_balanced() RETURNS trigger
    LANGUAGE plpgsql AS
$$
DECLARE
    v_entry UUID;
    v_lines INTEGER;
    v_net   NUMERIC;
BEGIN
    IF TG_TABLE_NAME = 'journal_entries' THEN
        v_entry := NEW.id;
    ELSE
        v_entry := NEW.entry_id;
    END IF;
    SELECT count(*), coalesce(sum(CASE direction WHEN 'CREDIT' THEN amount ELSE -amount END), 0)
      INTO v_lines, v_net
      FROM entry_lines
     WHERE entry_id = v_entry;
    IF v_lines < 2 OR v_net <> 0 THEN
        RAISE EXCEPTION 'journal entry % is not balanced (% lines, net %)', v_entry, v_lines, v_net
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NULL;
END;
$$;

CREATE CONSTRAINT TRIGGER journal_entries_balanced
    AFTER INSERT ON journal_entries
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION assert_entry_balanced();

CREATE CONSTRAINT TRIGGER entry_lines_balanced
    AFTER INSERT ON entry_lines
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION assert_entry_balanced();

-- Append-only, even for the owner role (which the app never uses): history is corrected with a
-- new entry, never by editing an old one.
CREATE FUNCTION reject_ledger_change() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    RAISE EXCEPTION 'ledger table % is append-only; % is not allowed', TG_TABLE_NAME, TG_OP
        USING ERRCODE = 'insufficient_privilege';
END;
$$;

CREATE TRIGGER journal_entries_append_only
    BEFORE UPDATE OR DELETE ON journal_entries
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER journal_entries_no_truncate
    BEFORE TRUNCATE ON journal_entries
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER entry_lines_append_only
    BEFORE UPDATE OR DELETE ON entry_lines
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER entry_lines_no_truncate
    BEFORE TRUNCATE ON entry_lines
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_change();

CREATE TABLE reconciliation_reports (
    id               UUID           PRIMARY KEY,
    status           VARCHAR(10)    NOT NULL,
    triggered_by     VARCHAR(100)   NOT NULL,
    started_at       TIMESTAMPTZ    NOT NULL,
    finished_at      TIMESTAMPTZ,
    accounts_checked INTEGER,
    mismatch_count   INTEGER,
    -- Sum of every ledger line (credits - debits); zero unless the ledger itself is broken.
    ledger_total     NUMERIC(19, 2),
    CONSTRAINT chk_reconciliation_reports_status CHECK (status IN ('RUNNING', 'COMPLETED', 'FAILED'))
);

CREATE INDEX idx_reconciliation_reports_started ON reconciliation_reports (started_at DESC);

CREATE TABLE reconciliation_mismatches (
    id              UUID           PRIMARY KEY,
    report_id       UUID           NOT NULL REFERENCES reconciliation_reports (id),
    account_id      UUID           NOT NULL,
    -- NULL when the ledger knows an account that account-service doesn't.
    account_number  VARCHAR(20),
    ledger_balance  NUMERIC(19, 2) NOT NULL,
    account_balance NUMERIC(19, 2),
    difference      NUMERIC(19, 2) NOT NULL
);

CREATE INDEX idx_reconciliation_mismatches_report ON reconciliation_mismatches (report_id);

-- The runtime role: read and append the journal; reports also need UPDATE (RUNNING -> COMPLETED).
GRANT USAGE ON SCHEMA public TO ${appRole};
GRANT SELECT, INSERT ON journal_entries, entry_lines TO ${appRole};
GRANT SELECT, INSERT, UPDATE ON reconciliation_reports TO ${appRole};
GRANT SELECT, INSERT ON reconciliation_mismatches TO ${appRole};
