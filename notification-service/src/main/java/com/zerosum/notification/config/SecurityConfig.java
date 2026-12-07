package com.zerosum.notification.config;

import com.zerosum.web.security.ApiErrorSecurityHandler;
import com.zerosum.web.security.ZeroSumSecurity;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfig {

  @Bean
  SecurityFilterChain securityFilterChain(
      HttpSecurity http, ApiErrorSecurityHandler errors, JwtAuthenticationConverter converter)
      throws Exception {
    return ZeroSumSecurity.build(http, errors, converter, auth -> {});
  }
}
