package com.zerosum.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.zerosum.web.client.ServiceCallInterceptor;
import com.zerosum.web.security.ApiErrorSecurityHandler;
import com.zerosum.web.security.JwtProperties;
import com.zerosum.web.security.ServiceTokenProvider;
import com.zerosum.web.security.ZeroSumSecurity;
import java.nio.charset.StandardCharsets;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.security.ConditionalOnDefaultWebSecurity;
import org.springframework.boot.autoconfigure.security.oauth2.resource.servlet.OAuth2ResourceServerAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Applied automatically to every servlet service that depends on common-web. Runs before Spring
 * Boot's own security auto-configuration so our JWT decoder and default filter chain win.
 */
@AutoConfiguration(
    before = {
      SecurityAutoConfiguration.class,
      OAuth2ResourceServerAutoConfiguration.class,
      UserDetailsServiceAutoConfiguration.class
    })
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableConfigurationProperties(JwtProperties.class)
public class ZeroSumWebAutoConfiguration {

  @Bean
  FilterRegistrationBean<CorrelationIdFilter> correlationIdFilter() {
    FilterRegistrationBean<CorrelationIdFilter> registration =
        new FilterRegistrationBean<>(new CorrelationIdFilter());
    // Before Spring Security, so even 401 responses carry the correlation id.
    registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
    return registration;
  }

  @Bean
  @ConditionalOnMissingBean
  GlobalExceptionHandler globalExceptionHandler() {
    return new GlobalExceptionHandler();
  }

  @Bean
  ApiErrorSecurityHandler apiErrorSecurityHandler(ObjectMapper objectMapper) {
    return new ApiErrorSecurityHandler(objectMapper);
  }

  @Bean
  SecretKey zeroSumJwtSigningKey(JwtProperties properties) {
    return new SecretKeySpec(properties.secret().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
  }

  @Bean
  @ConditionalOnMissingBean
  JwtDecoder jwtDecoder(SecretKey zeroSumJwtSigningKey, JwtProperties properties) {
    NimbusJwtDecoder decoder =
        NimbusJwtDecoder.withSecretKey(zeroSumJwtSigningKey)
            .macAlgorithm(MacAlgorithm.HS256)
            .build();
    // Signature (above) + expiry/not-before + issued by us.
    decoder.setJwtValidator(
        new DelegatingOAuth2TokenValidator<>(
            JwtValidators.createDefaultWithIssuer(properties.issuer())));
    return decoder;
  }

  @Bean
  @ConditionalOnMissingBean
  JwtEncoder jwtEncoder(SecretKey zeroSumJwtSigningKey) {
    return new NimbusJwtEncoder(new ImmutableSecret<>(zeroSumJwtSigningKey));
  }

  /** Maps the "role" claim (e.g. ADMIN) to the Spring authority ROLE_ADMIN. */
  @Bean
  JwtAuthenticationConverter jwtAuthenticationConverter() {
    JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
    authorities.setAuthoritiesClaimName("role");
    authorities.setAuthorityPrefix("ROLE_");
    JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
    converter.setJwtGrantedAuthoritiesConverter(authorities);
    return converter;
  }

  @Bean
  ServiceTokenProvider serviceTokenProvider(
      JwtEncoder jwtEncoder,
      JwtProperties properties,
      @Value("${spring.application.name}") String serviceName) {
    return new ServiceTokenProvider(jwtEncoder, properties.issuer(), serviceName);
  }

  @Bean
  ServiceCallInterceptor serviceCallInterceptor(ServiceTokenProvider serviceTokenProvider) {
    return new ServiceCallInterceptor(serviceTokenProvider);
  }

  /** Used only by a service that doesn't define its own filter chain: everything needs a JWT. */
  @Bean
  @ConditionalOnDefaultWebSecurity
  SecurityFilterChain zeroSumDefaultSecurityFilterChain(
      HttpSecurity http, ApiErrorSecurityHandler errors, JwtAuthenticationConverter converter)
      throws Exception {
    return ZeroSumSecurity.build(http, errors, converter, auth -> {});
  }
}
