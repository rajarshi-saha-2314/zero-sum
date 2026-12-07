package com.zerosum.notification.support;

import com.zerosum.common.events.TransferEvent;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.PostgreSQLContainer;

@SpringBootTest
@Import(IntegrationTest.Database.class)
@ActiveProfiles("test")
public abstract class IntegrationTest {

  @TestConfiguration(proxyBeanMethods = false)
  static class Database {
    @Bean
    @ServiceConnection
    PostgreSQLContainer<?> postgres() {
      return new PostgreSQLContainer<>("postgres:17.12-alpine");
    }
  }

  protected static TransferEvent event(
      TransferEvent.Type type, UUID sender, UUID receiver, String failureCode) {
    return new TransferEvent(
        UUID.randomUUID(),
        type,
        UUID.randomUUID(),
        sender,
        UUID.randomUUID(),
        UUID.randomUUID(),
        receiver,
        new BigDecimal("1500.00"),
        new BigDecimal("5.00"),
        "INR",
        failureCode,
        Instant.now());
  }
}
