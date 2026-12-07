package com.zerosum.ledger.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * A real Postgres with the production role split: Flyway migrates as the container's superuser (the
 * owner), while the application itself runs as the restricted {@code ledger_app} role. So the tests
 * also prove the service works without UPDATE/DELETE rights on the journal.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

  public static final String APP_USER = "ledger_app";
  public static final String APP_PASSWORD = "ledger_app_test";

  @Bean
  PostgreSQLContainer<?> postgres() {
    return new PostgreSQLContainer<>(DockerImageName.parse("postgres:17.12-alpine"))
        .withInitScript("ledger-test-init.sql");
  }

  @Bean
  DynamicPropertyRegistrar databaseProperties(PostgreSQLContainer<?> postgres) {
    return registry -> {
      registry.add("spring.datasource.url", postgres::getJdbcUrl);
      registry.add("spring.datasource.username", () -> APP_USER);
      registry.add("spring.datasource.password", () -> APP_PASSWORD);
      registry.add("spring.flyway.user", postgres::getUsername);
      registry.add("spring.flyway.password", postgres::getPassword);
    };
  }
}
