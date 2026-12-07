package com.zerosum.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GatewayRoutingTest {

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    GatewayTestSupport.backendProperties(registry);
  }

  @Autowired private WebTestClient web;

  private WebTestClient.ResponseSpec get(String path, String token) {
    WebTestClient.RequestHeadersSpec<?> request = web.get().uri(path);
    if (token != null) {
      request = request.header("Authorization", "Bearer " + token);
    }
    return request.exchange();
  }

  @Test
  void routesEachPrefixAndForwardsTokenAndCorrelationId() {
    String token = GatewayTestSupport.token("CUSTOMER");

    get("/api/v1/transfers/123", token)
        .expectStatus()
        .isOk()
        .expectHeader()
        .exists("X-Correlation-Id")
        .expectBody()
        .jsonPath("$.path")
        .isEqualTo("/api/v1/transfers/123");
    assertThat(StubBackend.LAST_HEADERS.get("authorization")).isEqualTo("Bearer " + token);
    assertThat(StubBackend.LAST_HEADERS).containsKey("x-correlation-id");

    get("/api/v1/accounts", token).expectStatus().isOk();
    get("/api/v1/ledger/accounts/1/entries", token).expectStatus().isOk();
    get("/api/v1/notifications", token).expectStatus().isOk();
  }

  @Test
  void keepsAWellFormedCorrelationIdFromTheClient() {
    web.get()
        .uri("/api/v1/accounts")
        .header("Authorization", "Bearer " + GatewayTestSupport.token("CUSTOMER"))
        .header("X-Correlation-Id", "client-trace-42")
        .exchange()
        .expectHeader()
        .valueEquals("X-Correlation-Id", "client-trace-42");
  }

  @Test
  void registerAndLoginNeedNoToken() {
    web.post()
        .uri("/api/v1/auth/login")
        .contentType(MediaType.APPLICATION_JSON)
        .bodyValue("{}")
        .exchange()
        .expectStatus()
        .isOk();
  }

  @Test
  void everythingElseNeedsAValidToken() {
    get("/api/v1/accounts", null)
        .expectStatus()
        .isUnauthorized()
        .expectBody()
        .jsonPath("$.code")
        .isEqualTo("UNAUTHORIZED");
    get("/api/v1/accounts", "not-a-jwt").expectStatus().isUnauthorized();
    get(
            "/api/v1/accounts",
            GatewayTestSupport.token("CUSTOMER", "someone-else", Instant.now().plusSeconds(60)))
        .expectStatus()
        .isUnauthorized();
    get(
            "/api/v1/accounts",
            GatewayTestSupport.token("CUSTOMER", "zerosum", Instant.now().minusSeconds(60)))
        .expectStatus()
        .isUnauthorized();
  }

  @Test
  void adminApiNeedsTheAdminRole() {
    get("/api/v1/admin/reconciliation/reports", GatewayTestSupport.token("CUSTOMER"))
        .expectStatus()
        .isForbidden()
        .expectBody()
        .jsonPath("$.code")
        .isEqualTo("FORBIDDEN");
    get("/api/v1/admin/reconciliation/reports", GatewayTestSupport.token("ADMIN"))
        .expectStatus()
        .isOk();
  }

  @Test
  void internalAndActuatorEndpointsAreNotExposed() {
    String admin = GatewayTestSupport.token("ADMIN");
    get("/internal/v1/accounts/balances", admin).expectStatus().isForbidden();
    get("/actuator/env", admin).expectStatus().isForbidden();
    get("/actuator/health", null).expectStatus().isNotFound(); // management port only
    get("/readyz", null).expectStatus().isOk();
    get("/livez", null).expectStatus().isOk();
  }

  @Test
  void oversizedBodyIsRejected() {
    web.post()
        .uri("/api/v1/transfers")
        .header("Authorization", "Bearer " + GatewayTestSupport.token("CUSTOMER"))
        .contentType(MediaType.APPLICATION_JSON)
        .bodyValue("x".repeat(70_000))
        .exchange()
        .expectStatus()
        .isEqualTo(413);
  }
}
