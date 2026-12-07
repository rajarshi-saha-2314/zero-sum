package com.zerosum.gateway;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;

final class GatewayTestSupport {

  static final String SECRET = "test-only-secret-that-is-at-least-32-bytes-long";

  static void backendProperties(DynamicPropertyRegistry registry) {
    registry.add("zerosum.security.jwt.secret", () -> SECRET);
    registry.add("management.server.port", () -> "0");
    registry.add("zerosum.gateway.routes.account-uri", StubBackend::url);
    registry.add("zerosum.gateway.routes.payment-uri", StubBackend::url);
    registry.add("zerosum.gateway.routes.ledger-uri", StubBackend::url);
    registry.add("zerosum.gateway.routes.notification-uri", StubBackend::url);
  }

  static String token(String role) {
    return token(role, "zerosum", Instant.now().plusSeconds(600));
  }

  static String token(String role, String issuer, Instant expiresAt) {
    NimbusJwtEncoder encoder =
        new NimbusJwtEncoder(
            new ImmutableSecret<>(
                new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256")));
    JwtClaimsSet claims =
        JwtClaimsSet.builder()
            .issuer(issuer)
            .subject(UUID.randomUUID().toString())
            .issuedAt(expiresAt.minusSeconds(3600))
            .expiresAt(expiresAt)
            .claim("role", role)
            .build();
    return encoder
        .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
        .getTokenValue();
  }

  private GatewayTestSupport() {}
}
