package com.zerosum.payment.support;

import com.zerosum.common.events.AccountCommand;
import com.zerosum.common.events.AccountEvent;
import com.zerosum.common.events.RecordJournalEntry;
import com.zerosum.common.events.Topics;
import com.zerosum.common.events.TransferEvent;
import com.zerosum.messaging.JsonMessages;
import com.zerosum.messaging.OutboxRepository;
import com.zerosum.payment.controller.dto.TransferDtos.CreateTransferRequest;
import com.zerosum.payment.domain.TransferStatus;
import com.zerosum.payment.domain.TransferType;
import com.zerosum.payment.repository.TransferRepository;
import com.zerosum.payment.saga.TransferSagaOrchestrator;
import com.zerosum.payment.service.TransferService;
import com.zerosum.payment.support.FakeAccountClient.FakeAccount;
import com.zerosum.web.security.CurrentUser;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.ActiveProfiles;

/**
 * Full Spring context against a real Postgres; account-service's REST reads are faked, and the
 * saga's Kafka traffic is observed through the outbox table (no broker needed).
 */
@SpringBootTest
@Import({TestcontainersConfiguration.class, IntegrationTest.FakeAccounts.class})
@ActiveProfiles("test")
public abstract class IntegrationTest {

  @TestConfiguration(proxyBeanMethods = false)
  static class FakeAccounts {
    @Bean
    @Primary
    FakeAccountClient fakeAccountClient(JwtDecoder jwtDecoder) {
      return new FakeAccountClient(jwtDecoder);
    }
  }

  @Autowired protected FakeAccountClient accounts;
  @Autowired protected TransferService transferService;
  @Autowired protected TransferRepository transferRepository;
  @Autowired protected TransferSagaOrchestrator saga;
  @Autowired protected OutboxRepository outbox;
  @Autowired protected JsonMessages json;
  @Autowired private JwtEncoder jwtEncoder;

  protected static CurrentUser newCustomer() {
    return CurrentUser.customer(UUID.randomUUID());
  }

  protected FakeAccount openAccount(CurrentUser owner) {
    return accounts.open(owner.id(), "SAVINGS");
  }

  /** A real signed JWT, as account-service would issue at login. */
  protected String tokenFor(CurrentUser user) {
    Instant now = Instant.now();
    JwtClaimsSet claims =
        JwtClaimsSet.builder()
            .issuer("zerosum")
            .subject(user.id().toString())
            .issuedAt(now)
            .expiresAt(now.plusSeconds(600))
            .claim("role", user.role())
            .build();
    return jwtEncoder
        .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
        .getTokenValue();
  }

  protected static CreateTransferRequest request(
      FakeAccount from, FakeAccount to, String amount, TransferType type) {
    return new CreateTransferRequest(from.id, to.number, new BigDecimal(amount), type);
  }

  protected TransferService.CreateResult send(
      CurrentUser user, CreateTransferRequest request, UUID idempotencyKey) {
    return transferService.create(user, tokenFor(user), request, idempotencyKey);
  }

  protected TransferService.CreateResult send(CurrentUser user, CreateTransferRequest request) {
    return send(user, request, UUID.randomUUID());
  }

  protected List<AccountCommand> commandsFor(UUID transferId) {
    return outbox.findByTopicOrderByCreatedAt(Topics.ACCOUNT_COMMANDS).stream()
        .filter(e -> e.getMessageKey().equals(transferId.toString()))
        .map(e -> json.read(e.getPayload(), AccountCommand.class))
        .toList();
  }

  protected List<RecordJournalEntry> ledgerCommandsFor(UUID transferId) {
    return outbox.findByTopicOrderByCreatedAt(Topics.LEDGER_COMMANDS).stream()
        .filter(e -> e.getMessageKey().equals(transferId.toString()))
        .map(e -> json.read(e.getPayload(), RecordJournalEntry.class))
        .toList();
  }

  protected List<TransferEvent> transferEventsFor(UUID transferId) {
    return outbox.findByTopicOrderByCreatedAt(Topics.TRANSFER_EVENTS).stream()
        .filter(e -> e.getMessageKey().equals(transferId.toString()))
        .map(e -> json.read(e.getPayload(), TransferEvent.class))
        .toList();
  }

  /** Delivers account-service's reply as the Kafka listener would. */
  protected AccountEvent reply(UUID transferId, AccountEvent.Type type, String errorCode) {
    AccountEvent event = new AccountEvent(UUID.randomUUID(), type, transferId, null, errorCode);
    saga.handle(event);
    return event;
  }

  protected TransferStatus statusOf(UUID transferId) {
    return transferRepository.findById(transferId).orElseThrow().getStatus();
  }
}
