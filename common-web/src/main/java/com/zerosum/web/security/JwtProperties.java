package com.zerosum.web.security;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param secret HS256 signing key shared with the gateway and other services; from JWT_SECRET
 * @param issuer value of the "iss" claim, checked on every incoming token
 * @param ttl access-token lifetime
 */
@ConfigurationProperties(prefix = "zerosum.security.jwt")
public record JwtProperties(String secret, String issuer, Duration ttl) {

  public JwtProperties {
    // HS256 needs a key of at least 256 bits; a short secret is brute-forceable.
    if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
      throw new IllegalArgumentException(
          "zerosum.security.jwt.secret (JWT_SECRET) must be at least 32 bytes");
    }
  }
}
