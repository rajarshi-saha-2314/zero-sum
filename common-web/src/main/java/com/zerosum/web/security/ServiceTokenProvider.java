package com.zerosum.web.security;

import java.time.Duration;
import java.time.Instant;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

/**
 * Issues this service's own short-lived token (role SERVICE, subject = service name) for calls to
 * other services' {@code /internal/**} endpoints. Cached and renewed a minute before expiry.
 */
public class ServiceTokenProvider {

  private static final Duration TTL = Duration.ofMinutes(5);
  private static final Duration RENEW_BEFORE_EXPIRY = Duration.ofMinutes(1);

  private final JwtEncoder encoder;
  private final String issuer;
  private final String serviceName;
  private Jwt current;

  public ServiceTokenProvider(JwtEncoder encoder, String issuer, String serviceName) {
    this.encoder = encoder;
    this.issuer = issuer;
    this.serviceName = serviceName;
  }

  public synchronized String token() {
    Instant now = Instant.now();
    if (current == null || current.getExpiresAt().isBefore(now.plus(RENEW_BEFORE_EXPIRY))) {
      JwtClaimsSet claims =
          JwtClaimsSet.builder()
              .issuer(issuer)
              .subject(serviceName)
              .issuedAt(now)
              .expiresAt(now.plus(TTL))
              .claim("role", CurrentUser.SERVICE)
              .build();
      current =
          encoder.encode(
              JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims));
    }
    return current.getTokenValue();
  }
}
