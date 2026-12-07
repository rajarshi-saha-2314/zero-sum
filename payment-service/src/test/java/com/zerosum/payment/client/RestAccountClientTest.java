package com.zerosum.payment.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.zerosum.common.exception.ErrorCode;
import com.zerosum.payment.client.AccountClient.OperationRequest;
import com.zerosum.web.client.RemoteCallException;
import com.zerosum.web.client.ServiceCallInterceptor;
import com.zerosum.web.security.ServiceTokenProvider;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.web.client.RestClient;

/**
 * Talks to a real local HTTP server, so status mapping, headers and the read timeout are exercised
 * through the actual JDK HTTP client rather than a mock.
 */
class RestAccountClientTest {

  private static final SecretKey KEY =
      new SecretKeySpec(
          "unit-test-secret-that-is-at-least-32-bytes".getBytes(StandardCharsets.UTF_8),
          "HmacSHA256");

  private final ObjectMapper objectMapper = new ObjectMapper();
  private final AtomicReference<HttpExchange> lastRequest = new AtomicReference<>();
  private volatile int status = 200;
  private volatile String body = "{}";
  private volatile Duration delay = Duration.ZERO;

  private HttpServer server;
  private RestAccountClient client;

  @BeforeEach
  void startServer() throws IOException {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/",
        exchange -> {
          lastRequest.set(exchange);
          exchange.getRequestBody().readAllBytes();
          try {
            Thread.sleep(delay);
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
          }
          byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().add("Content-Type", "application/json");
          exchange.sendResponseHeaders(status, bytes.length);
          exchange.getResponseBody().write(bytes);
          exchange.close();
        });
    server.start();
    client = clientFor("http://127.0.0.1:" + server.getAddress().getPort());
  }

  @AfterEach
  void stopServer() {
    server.stop(0);
    MDC.clear();
  }

  private RestAccountClient clientFor(String baseUrl) {
    ServiceTokenProvider tokens =
        new ServiceTokenProvider(
            new NimbusJwtEncoder(new ImmutableSecret<>(KEY)), "zerosum", "payment-service");
    return new RestAccountClient(
        RestClient.builder(),
        new AccountClientProperties(baseUrl, Duration.ofSeconds(1), Duration.ofMillis(500)),
        new ServiceCallInterceptor(tokens),
        objectMapper);
  }

  private static OperationRequest anOperation() {
    return new OperationRequest(
        UUID.randomUUID(), UUID.randomUUID(), new java.math.BigDecimal("10.00"), null, null);
  }

  @Test
  void internalCallsCarryAServiceTokenAndTheCorrelationId() {
    body =
        """
        {"operationId":"%s","transferId":"%s","accountId":"%s","type":"DEBIT",
         "amount":10.00,"replayed":false}
        """
            .formatted(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
    MDC.put("correlationId", "corr-123");

    client.debit(UUID.randomUUID(), anOperation());

    HttpExchange request = lastRequest.get();
    assertThat(request.getRequestMethod()).isEqualTo("POST");
    assertThat(request.getRequestURI().getPath()).matches("/internal/v1/accounts/.+/debit");
    assertThat(request.getRequestHeaders().getFirst("X-Correlation-Id")).isEqualTo("corr-123");
    String authorization = request.getRequestHeaders().getFirst("Authorization");
    assertThat(authorization).startsWith("Bearer ");
    Jwt token =
        NimbusJwtDecoder.withSecretKey(KEY)
            .macAlgorithm(MacAlgorithm.HS256)
            .build()
            .decode(authorization.substring("Bearer ".length()));
    assertThat(token.getSubject()).isEqualTo("payment-service");
    assertThat(token.getClaimAsString("role")).isEqualTo("SERVICE");
  }

  @Test
  void ownAccountReadForwardsTheUsersToken() {
    UUID accountId = UUID.randomUUID();
    body =
        """
        {"id":"%s","accountNumber":"ZS0000000001","type":"SAVINGS","status":"ACTIVE",
         "currency":"INR","balance":5.00}
        """
            .formatted(accountId);

    AccountClient.SourceAccount account = client.getOwnAccount(accountId, "the-users-jwt");

    assertThat(account.id()).isEqualTo(accountId);
    assertThat(account.type()).isEqualTo("SAVINGS");
    assertThat(lastRequest.get().getRequestURI().getPath())
        .isEqualTo("/api/v1/accounts/" + accountId);
    assertThat(lastRequest.get().getRequestHeaders().getFirst("Authorization"))
        .isEqualTo("Bearer the-users-jwt");
  }

  @Test
  void clientErrorIsARejectionWithTheRemoteErrorCode() {
    status = 422;
    body =
        """
        {"code":"INSUFFICIENT_FUNDS","message":"Insufficient funds","traceId":"t",
         "timestamp":"2026-01-01T00:00:00Z"}
        """;

    assertThatThrownBy(() -> client.debit(UUID.randomUUID(), anOperation()))
        .isInstanceOfSatisfying(
            RemoteCallException.class,
            e -> {
              assertThat(e.isRejected()).isTrue();
              assertThat(e.errorCode()).isEqualTo(ErrorCode.INSUFFICIENT_FUNDS);
            });
  }

  @Test
  void serverErrorMeansOutcomeUnknown() {
    status = 503;

    assertThatThrownBy(() -> client.credit(UUID.randomUUID(), anOperation()))
        .isInstanceOfSatisfying(
            RemoteCallException.class,
            e -> {
              assertThat(e.isRejected()).isFalse();
              assertThat(e.errorCode()).isEqualTo(ErrorCode.DOWNSTREAM_UNAVAILABLE);
            });
  }

  @Test
  void readTimeoutMeansOutcomeUnknown() {
    delay = Duration.ofSeconds(2); // read timeout is 500 ms

    assertThatThrownBy(() -> client.debit(UUID.randomUUID(), anOperation()))
        .isInstanceOfSatisfying(
            RemoteCallException.class, e -> assertThat(e.isRejected()).isFalse());
  }

  @Test
  void connectionRefusedMeansOutcomeUnknown() throws IOException {
    int closedPort;
    try (ServerSocket socket = new ServerSocket(0)) {
      closedPort = socket.getLocalPort();
    }
    RestAccountClient unreachable = clientFor("http://127.0.0.1:" + closedPort);

    assertThatThrownBy(() -> unreachable.findByNumber("ZS0000000001"))
        .isInstanceOfSatisfying(
            RemoteCallException.class, e -> assertThat(e.isRejected()).isFalse());
  }
}
