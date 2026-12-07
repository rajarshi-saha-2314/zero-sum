package com.zerosum.payment.support;

import com.zerosum.payment.controller.dto.TransferDtos.CreateTransferRequest;
import com.zerosum.payment.domain.TransferType;
import com.zerosum.payment.repository.TransferRepository;
import com.zerosum.payment.service.TransferService;
import com.zerosum.payment.support.FakeAccountClient.FakeAccount;
import com.zerosum.web.security.CurrentUser;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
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
 * Full Spring context against a real Postgres, with account-service and ledger-service replaced by
 * {@link FakeAccountClient} and {@link FakeLedgerClient}. Tests share one database and one fake, so
 * each creates its own customers and accounts.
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

    @Bean
    @Primary
    FakeLedgerClient fakeLedgerClient() {
      return new FakeLedgerClient();
    }
  }

  @Autowired protected FakeAccountClient accounts;
  @Autowired protected FakeLedgerClient ledger;
  @Autowired protected TransferService transferService;
  @Autowired protected TransferRepository transferRepository;
  @Autowired private JwtEncoder jwtEncoder;

  @BeforeEach
  void resetFaults() {
    accounts.reset();
    ledger.reset();
  }

  protected static CurrentUser newCustomer() {
    return CurrentUser.customer(UUID.randomUUID());
  }

  protected FakeAccount openAccount(CurrentUser owner, String balance) {
    return accounts.open(owner.id(), "SAVINGS", balance);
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
}
