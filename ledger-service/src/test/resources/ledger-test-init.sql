-- Same split as production: the container's superuser plays the owner (Flyway), the app connects
-- as ledger_app, which the migration grants SELECT/INSERT only.
CREATE ROLE ledger_app LOGIN PASSWORD 'ledger_app_test';
