package com.zerosum.account.config;

import com.zerosum.account.domain.Customer;
import com.zerosum.account.domain.Role;
import com.zerosum.account.repository.CustomerRepository;
import com.zerosum.account.service.AuthService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Creates the admin user from ZEROSUM_ADMIN_EMAIL / ZEROSUM_ADMIN_PASSWORD on startup, if set and
 * not already present. Credentials come from the environment, never from a migration file.
 */
@Component
public class AdminBootstrap implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

  private final CustomerRepository customers;
  private final AuthService authService;
  private final String email;
  private final String password;

  public AdminBootstrap(
      CustomerRepository customers,
      AuthService authService,
      @Value("${zerosum.admin.email:}") String email,
      @Value("${zerosum.admin.password:}") String password) {
    this.customers = customers;
    this.authService = authService;
    this.email = email;
    this.password = password;
  }

  @Override
  public void run(ApplicationArguments args) {
    if (email.isBlank() || password.isBlank()) {
      log.info("No admin credentials configured; skipping admin bootstrap");
      return;
    }
    if (customers.existsByEmail(Customer.normaliseEmail(email))) {
      return;
    }
    authService.createCustomer(email, password, "ZeroSum Admin", Role.ADMIN);
    log.info("Created admin user {}", Customer.normaliseEmail(email));
  }
}
