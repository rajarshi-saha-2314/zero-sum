package com.zerosum.account.config;

import com.zerosum.web.security.ApiErrorSecurityHandler;
import com.zerosum.web.security.CurrentUser;
import com.zerosum.web.security.ZeroSumSecurity;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * account-service rules on top of the shared baseline (common-web): register/login are public, and
 * {@code /internal/**} (money movement on behalf of other services) needs a SERVICE token. JWT
 * issuing/validation beans come from common-web's auto-configuration.
 */
@Configuration
public class SecurityConfig {

  @Bean
  SecurityFilterChain securityFilterChain(
      HttpSecurity http, ApiErrorSecurityHandler errors, JwtAuthenticationConverter converter)
      throws Exception {
    return ZeroSumSecurity.build(
        http,
        errors,
        converter,
        auth -> {
          auth.requestMatchers(HttpMethod.POST, "/api/v1/auth/register", "/api/v1/auth/login")
              .permitAll();
          auth.requestMatchers("/internal/**").hasRole(CurrentUser.SERVICE);
        });
  }

  @Bean
  PasswordEncoder passwordEncoder() {
    return new BCryptPasswordEncoder();
  }
}
