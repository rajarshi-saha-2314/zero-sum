package com.zerosum.web.security;

import java.util.UUID;
import org.springframework.security.oauth2.jwt.Jwt;

/** The authenticated end user, taken from a validated JWT ("sub" = customer id, "role"). */
public record CurrentUser(UUID id, String role) {

  public static final String CUSTOMER = "CUSTOMER";
  public static final String ADMIN = "ADMIN";

  /** Role carried by service-to-service tokens; never issued to people. */
  public static final String SERVICE = "SERVICE";

  public static CurrentUser from(Jwt jwt) {
    return new CurrentUser(UUID.fromString(jwt.getSubject()), jwt.getClaimAsString("role"));
  }

  public static CurrentUser customer(UUID id) {
    return new CurrentUser(id, CUSTOMER);
  }

  public boolean isAdmin() {
    return ADMIN.equals(role);
  }
}
