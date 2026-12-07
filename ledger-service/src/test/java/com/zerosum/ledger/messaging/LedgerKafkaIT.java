package com.zerosum.ledger.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import com.zerosum.common.events.RecordJournalEntry;
import com.zerosum.common.events.Topics;
import com.zerosum.common.ledger.JournalEntryRequest;
import com.zerosum.common.money.Money;
import com.zerosum.ledger.support.IntegrationTest;
import com.zerosum.messaging.JsonMessages;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.kafka.KafkaContainer;

/** Duplicate delivery through a real broker: the same message twice is recorded once. */
@Import(LedgerKafkaIT.Broker.class)
@TestPropertySource(
    properties = {"spring.kafka.listener.auto-startup=true", "spring.kafka.admin.auto-create=true"})
class LedgerKafkaIT extends IntegrationTest {

  @TestConfiguration(proxyBeanMethods = false)
  static class Broker {
    @Bean
    @ServiceConnection
    KafkaContainer kafka() {
      return new KafkaContainer("apache/kafka:4.3.2");
    }
  }

  @Autowired private KafkaTemplate<String, String> kafka;
  @Autowired private JsonMessages json;
  @Autowired private JdbcTemplate jdbc;

  private int count(String sql, Object arg) {
    return jdbc.queryForObject(sql, Integer.class, arg);
  }

  private void awaitEntry(String reference) throws InterruptedException {
    Instant deadline = Instant.now().plus(Duration.ofSeconds(60));
    while (count("select count(*) from journal_entries where reference = ?", reference) == 0) {
      assertThat(Instant.now()).as("entry %s recorded in time", reference).isBefore(deadline);
      Thread.sleep(200);
    }
  }

  @Test
  void sameMessageDeliveredTwiceIsRecordedOnce() throws Exception {
    UUID account = UUID.randomUUID();
    RecordJournalEntry command =
        new RecordJournalEntry(
            UUID.randomUUID(),
            JournalEntryRequest.deposit(UUID.randomUUID(), account, Money.inr("70.00")));
    RecordJournalEntry marker =
        new RecordJournalEntry(
            UUID.randomUUID(),
            JournalEntryRequest.deposit(UUID.randomUUID(), account, Money.inr("1.00")));

    // Same key -> same partition -> consumed in order; the marker proves both copies were read.
    kafka.send(Topics.LEDGER_COMMANDS, account.toString(), json.write(command)).get();
    kafka.send(Topics.LEDGER_COMMANDS, account.toString(), json.write(command)).get();
    kafka.send(Topics.LEDGER_COMMANDS, account.toString(), json.write(marker)).get();
    awaitEntry(marker.entry().reference());

    assertThat(
            count(
                "select count(*) from journal_entries where reference = ?",
                command.entry().reference()))
        .isEqualTo(1);
    assertThat(
            count(
                "select count(*) from processed_messages where message_id = ?",
                command.messageId()))
        .isEqualTo(1);
  }
}
