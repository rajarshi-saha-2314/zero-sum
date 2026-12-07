# 0003: Append-only ledger enforced by the database

**Status:** accepted

**Decision.** ledger-service runs as `ledger_app` (SELECT/INSERT only); Flyway migrates as the owner
`ledger_user`. A trigger also blocks UPDATE/DELETE/TRUNCATE for every role, and a deferred
constraint trigger rejects any entry whose debits and credits differ at commit.

**Consequences.** Mistakes are corrected with new entries, never edits. Zero-sum is guaranteed even
if application code has a bug.
