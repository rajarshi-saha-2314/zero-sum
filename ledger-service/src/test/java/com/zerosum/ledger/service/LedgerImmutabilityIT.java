package com.zerosum.ledger.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zerosum.ledger.support.IntegrationTest;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.testcontainers.containers.PostgreSQLContainer;

/** The append-only and zero-sum rules hold in the database itself, not just in Java. */
class LedgerImmutabilityIT extends IntegrationTest {

  @Autowired private DataSource appDataSource; // connects as ledger_app
  @Autowired private PostgreSQLContainer<?> postgres;

  private UUID entryId;

  @BeforeEach
  void recordAnEntry() {
    entryId = deposit(UUID.randomUUID(), "25.00").entryId();
  }

  private Connection asOwner() throws SQLException {
    return DriverManager.getConnection(
        postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
  }

  private static void execute(Connection connection, String sql) throws SQLException {
    try (Statement statement = connection.createStatement()) {
      statement.execute(sql);
    }
  }

  @Test
  void appRoleHasNoUpdateOrDeleteRights() throws SQLException {
    try (Connection app = appDataSource.getConnection()) {
      assertThatThrownBy(
              () ->
                  execute(
                      app,
                      "update journal_entries set description = 'x' where id = '" + entryId + "'"))
          .hasMessageContaining("permission denied");
      assertThatThrownBy(
              () -> execute(app, "delete from entry_lines where entry_id = '" + entryId + "'"))
          .hasMessageContaining("permission denied");
    }
  }

  @Test
  void evenTheOwnerCannotRewriteHistory() throws SQLException {
    try (Connection owner = asOwner()) {
      assertThatThrownBy(
              () ->
                  execute(
                      owner,
                      "update entry_lines set amount = 1 where entry_id = '" + entryId + "'"))
          .hasMessageContaining("append-only");
      assertThatThrownBy(
              () -> execute(owner, "delete from journal_entries where id = '" + entryId + "'"))
          .hasMessageContaining("append-only");
      assertThatThrownBy(() -> execute(owner, "truncate entry_lines cascade"))
          .hasMessageContaining("append-only");
    }
  }

  @Test
  void databaseRejectsAnUnbalancedEntryAtCommit() throws SQLException {
    UUID id = UUID.randomUUID();
    try (Connection app = appDataSource.getConnection()) {
      app.setAutoCommit(false);
      execute(
          app,
          "insert into journal_entries (id, reference, type, currency, created_at) values ('"
              + id
              + "', 'RAW:"
              + id
              + "', 'DEPOSIT', 'INR', now())");
      execute(
          app,
          "insert into entry_lines (id, entry_id, line_no, account_id, direction, amount) values ('"
              + UUID.randomUUID()
              + "', '"
              + id
              + "', 1, '"
              + UUID.randomUUID()
              + "', 'CREDIT', 10)");
      execute(
          app,
          "insert into entry_lines (id, entry_id, line_no, account_id, direction, amount) values ('"
              + UUID.randomUUID()
              + "', '"
              + id
              + "', 2, '"
              + UUID.randomUUID()
              + "', 'DEBIT', 9)");

      // Each insert is accepted; the deferred check fires when the whole entry is committed.
      assertThatThrownBy(app::commit).hasMessageContaining("not balanced");
      app.rollback();
    }
    try (Connection owner = asOwner();
        Statement statement = owner.createStatement();
        var rows =
            statement.executeQuery(
                "select count(*) from journal_entries where id = '" + id + "'")) {
      rows.next();
      assertThat(rows.getInt(1)).isZero();
    }
  }
}
