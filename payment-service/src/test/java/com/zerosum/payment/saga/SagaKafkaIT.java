package com.zerosum.payment.saga;

import static org.assertj.core.api.Assertions.assertThat;

import com.zerosum.common.account.SystemAccounts;
import com.zerosum.common.events.AccountCommand;
import com.zerosum.common.events.AccountEvent;
import com.zerosum.common.events.Topics;
import com.zerosum.messaging.JsonMessages;
import com.zerosum.payment.domain.Transfer;
import com.zerosum.payment.domain.TransferStatus;
import com.zerosum.payment.domain.TransferType;
import com.zerosum.payment.support.FakeAccountClient.FakeAccount;
import com.zerosum.payment.support.IntegrationTest;
import com.zerosum.web.security.CurrentUser;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.kafka.KafkaContainer;

/**
 * The whole saga through a real broker: outbox -> Kafka -> (fake) account-service -> Kafka ->
 * orchestrator. Includes the required failure case: the credit fails, the debit is reversed.
 */
@Import({SagaKafkaIT.Broker.class, SagaKafkaIT.FakeAccountService.class})
@TestPropertySource(
    properties = {
      "spring.kafka.listener.auto-startup=true",
      "spring.kafka.admin.auto-create=true",
      "zerosum.outbox.enabled=true",
      "zerosum.outbox.poll-interval=PT0.1S"
    })
class SagaKafkaIT extends IntegrationTest {

  @TestConfiguration(proxyBeanMethods = false)
  static class Broker {
    @Bean
    @ServiceConnection
    KafkaContainer kafka() {
      return new KafkaContainer("apache/kafka:4.3.2");
    }
  }

  /** Minimal account-service: in-memory balances, credit refused for frozen accounts. */
  static class FakeAccountService {
    final Map<UUID, BigDecimal> balances = new ConcurrentHashMap<>();
    final Set<UUID> frozen = ConcurrentHashMap.newKeySet();
    private final Set<UUID> applied = ConcurrentHashMap.newKeySet();
    private final KafkaTemplate<String, String> kafka;
    private final JsonMessages json;

    FakeAccountService(KafkaTemplate<String, String> kafka, JsonMessages json) {
      this.kafka = kafka;
      this.json = json;
    }

    @KafkaListener(topics = Topics.ACCOUNT_COMMANDS, groupId = "fake-account-service")
    public void on(String payload) {
      AccountCommand c = json.read(payload, AccountCommand.class);
      BigDecimal fee = c.fee() == null ? BigDecimal.ZERO : c.fee();
      AccountEvent.Type result;
      if (!applied.add(c.operationId())) {
        return; // duplicate command
      }
      switch (c.type()) {
        case DEBIT -> {
          BigDecimal total = c.amount().add(fee);
          if (balances.getOrDefault(c.accountId(), BigDecimal.ZERO).compareTo(total) < 0) {
            reply(c, AccountEvent.Type.DEBIT_FAILED, "INSUFFICIENT_FUNDS");
            return;
          }
          balances.merge(c.accountId(), total.negate(), BigDecimal::add);
          balances.merge(SystemAccounts.FEES_ID, fee, BigDecimal::add);
          result = AccountEvent.Type.DEBITED;
        }
        case CREDIT -> {
          if (frozen.contains(c.accountId())) {
            reply(c, AccountEvent.Type.CREDIT_FAILED, "ACCOUNT_NOT_ACTIVE");
            return;
          }
          balances.merge(c.accountId(), c.amount(), BigDecimal::add);
          result = AccountEvent.Type.CREDITED;
        }
        default -> {
          balances.merge(c.accountId(), c.amount().add(fee), BigDecimal::add);
          balances.merge(SystemAccounts.FEES_ID, fee.negate(), BigDecimal::add);
          result = AccountEvent.Type.DEBIT_REVERSED;
        }
      }
      reply(c, result, null);
    }

    private void reply(AccountCommand c, AccountEvent.Type type, String code) {
      AccountEvent event =
          new AccountEvent(
              AccountEvent.replyIdFor(c.messageId()), type, c.transferId(), c.accountId(), code);
      kafka.send(Topics.ACCOUNT_EVENTS, c.transferId().toString(), json.write(event));
    }

    BigDecimal balance(UUID id) {
      return balances.getOrDefault(id, BigDecimal.ZERO);
    }
  }

  @Autowired private FakeAccountService accountService;

  private Transfer awaitFinal(UUID id) throws InterruptedException {
    Instant deadline = Instant.now().plus(Duration.ofSeconds(60));
    while (true) {
      Transfer t = transferRepository.findById(id).orElseThrow();
      if (t.getStatus().isFinal()) {
        return t;
      }
      assertThat(Instant.now()).as("transfer %s finished in time", id).isBefore(deadline);
      Thread.sleep(100);
    }
  }

  @Test
  void transferCompletesThroughKafka() throws Exception {
    CurrentUser alice = newCustomer();
    FakeAccount from = openAccount(alice);
    FakeAccount to = openAccount(newCustomer());
    accountService.balances.put(from.id, new BigDecimal("5000.00"));

    UUID id = send(alice, request(from, to, "1000.00", TransferType.DOMESTIC)).transfer().id();

    assertThat(awaitFinal(id).getStatus()).isEqualTo(TransferStatus.COMPLETED);
    assertThat(accountService.balance(from.id)).isEqualByComparingTo("3998.00");
    assertThat(accountService.balance(to.id)).isEqualByComparingTo("1000.00");
    assertThat(ledgerCommandsFor(id)).hasSize(1);
  }

  @Test
  void failedCreditIsReversedAndBalancesAreUnchanged() throws Exception {
    CurrentUser alice = newCustomer();
    FakeAccount from = openAccount(alice);
    FakeAccount to = openAccount(newCustomer());
    accountService.balances.put(from.id, new BigDecimal("5000.00"));
    accountService.frozen.add(to.id); // the credit step will fail

    UUID id = send(alice, request(from, to, "1000.00", TransferType.DOMESTIC)).transfer().id();

    Transfer transfer = awaitFinal(id);
    assertThat(transfer.getStatus()).isEqualTo(TransferStatus.FAILED);
    assertThat(transfer.getFailureCode()).isEqualTo("ACCOUNT_NOT_ACTIVE");
    assertThat(accountService.balance(from.id)).isEqualByComparingTo("5000.00");
    assertThat(accountService.balance(to.id)).isEqualByComparingTo("0");
    assertThat(ledgerCommandsFor(id)).isEmpty(); // no completed journal entry
  }
}
