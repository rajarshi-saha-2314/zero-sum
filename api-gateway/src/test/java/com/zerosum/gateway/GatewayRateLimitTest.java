package com.zerosum.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "zerosum.gateway.rate-limit.requests-per-minute=5")
class GatewayRateLimitTest {

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    GatewayTestSupport.backendProperties(registry);
  }

  @Autowired private WebTestClient web;

  @Test
  void sixthRequestInAMinuteIsRejected() {
    String token = GatewayTestSupport.token("CUSTOMER");
    for (int i = 0; i < 5; i++) {
      web.get()
          .uri("/api/v1/accounts")
          .header("Authorization", "Bearer " + token)
          .exchange()
          .expectStatus()
          .isOk();
    }
    web.get()
        .uri("/api/v1/accounts")
        .header("Authorization", "Bearer " + token)
        .exchange()
        .expectStatus()
        .isEqualTo(429)
        .expectHeader()
        .valueEquals("Retry-After", "60")
        .expectBody()
        .jsonPath("$.code")
        .isEqualTo("RATE_LIMITED");
  }
}
