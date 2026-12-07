package com.zerosum.account.service;

import com.zerosum.account.controller.dto.AuthDtos.RegisterResponse;
import com.zerosum.account.controller.dto.AuthDtos.TokenResponse;
import com.zerosum.account.domain.Customer;
import com.zerosum.account.domain.Role;
import com.zerosum.account.repository.CustomerRepository;
import com.zerosum.common.exception.ErrorCode;
import com.zerosum.common.exception.ZeroSumException;
import com.zerosum.web.security.JwtProperties;
import java.time.Instant;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

  private final CustomerRepository customers;
  private final PasswordEncoder passwordEncoder;
  private final JwtEncoder jwtEncoder;
  private final JwtProperties jwtProperties;

  /**
   * Compared against when the email is unknown, so "unknown email" and "wrong password" take the
   * same time and an attacker can't probe which emails are registered.
   */
  private final String dummyHash;

  public AuthService(
      CustomerRepository customers,
      PasswordEncoder passwordEncoder,
      JwtEncoder jwtEncoder,
      JwtProperties jwtProperties) {
    this.customers = customers;
    this.passwordEncoder = passwordEncoder;
    this.jwtEncoder = jwtEncoder;
    this.jwtProperties = jwtProperties;
    this.dummyHash = passwordEncoder.encode("timing-equaliser");
  }

  @Transactional
  public RegisterResponse register(String email, String password, String fullName) {
    return createCustomer(email, password, fullName, Role.CUSTOMER);
  }

  @Transactional
  public RegisterResponse createCustomer(
      String email, String password, String fullName, Role role) {
    String normalised = Customer.normaliseEmail(email);
    if (customers.existsByEmail(normalised)) {
      throw emailTaken();
    }
    Customer customer =
        new Customer(normalised, passwordEncoder.encode(password), fullName.trim(), role);
    try {
      customers.saveAndFlush(customer);
    } catch (DataIntegrityViolationException e) {
      // Two registrations raced past the exists check; the UNIQUE constraint caught the second.
      throw emailTaken();
    }
    return new RegisterResponse(customer.getId(), customer.getEmail());
  }

  @Transactional(readOnly = true)
  public TokenResponse login(String email, String password) {
    Optional<Customer> customer = customers.findByEmail(Customer.normaliseEmail(email));
    String hash = customer.map(Customer::getPasswordHash).orElse(dummyHash);
    boolean matches = passwordEncoder.matches(password, hash);
    if (customer.isEmpty() || !matches) {
      throw new ZeroSumException(ErrorCode.INVALID_CREDENTIALS, "Invalid email or password");
    }
    return issueToken(customer.get());
  }

  private TokenResponse issueToken(Customer customer) {
    Instant now = Instant.now();
    JwtClaimsSet claims =
        JwtClaimsSet.builder()
            .issuer(jwtProperties.issuer())
            .subject(customer.getId().toString())
            .issuedAt(now)
            .expiresAt(now.plus(jwtProperties.ttl()))
            .claim("role", customer.getRole().name())
            .claim("email", customer.getEmail())
            .build();
    JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
    String token = jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    return new TokenResponse(token, "Bearer", jwtProperties.ttl().toSeconds());
  }

  private static ZeroSumException emailTaken() {
    return new ZeroSumException(ErrorCode.EMAIL_ALREADY_REGISTERED, "Email is already registered");
  }
}
