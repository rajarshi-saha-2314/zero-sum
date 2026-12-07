package com.zerosum.ledger.support;

import com.zerosum.common.ledger.JournalEntryRequest;
import com.zerosum.common.money.Money;
import com.zerosum.ledger.repository.EntryLineRepository;
import com.zerosum.ledger.service.LedgerService;
import com.zerosum.web.client.LedgerClient.RecordedEntry;
import com.zerosum.web.security.CurrentUser;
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
import org.springframework.transaction.support.TransactionTemplate;

/** Full Spring context against a real Postgres, with account-service faked. */
@SpringBootTest
@Import({TestcontainersConfiguration.class, IntegrationTest.FakeAccounts.class})
@ActiveProfiles("test")
public abstract class IntegrationTest {

  @TestConfiguration(proxyBeanMethods = false)
  static class FakeAccounts {
    @Bean
    @Primary
    FakeAccountClient fakeAccountClient(
        EntryLineRepository lines, TransactionTemplate tx, JwtDecoder jwtDecoder) {
      return new FakeAccountClient(lines, tx, jwtDecoder);
    }
  }

  @Autowired protected FakeAccountClient accounts;
  @Autowired protected LedgerService ledgerService;
  @Autowired private JwtEncoder jwtEncoder;

  @BeforeEach
  void resetFake() {
    accounts.reset();
  }

  protected RecordedEntry deposit(UUID accountId, String amount) {
    return ledgerService.record(
        JournalEntryRequest.deposit(UUID.randomUUID(), accountId, Money.inr(amount)));
  }

  protected String tokenFor(UUID subject, String role) {
    Instant now = Instant.now();
    JwtClaimsSet claims =
        JwtClaimsSet.builder()
            .issuer("zerosum")
            .subject(subject.toString())
            .issuedAt(now)
            .expiresAt(now.plusSeconds(600))
            .claim("role", role)
            .build();
    return jwtEncoder
        .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
        .getTokenValue();
  }

  protected String tokenFor(CurrentUser user) {
    return tokenFor(user.id(), user.role());
  }
}
