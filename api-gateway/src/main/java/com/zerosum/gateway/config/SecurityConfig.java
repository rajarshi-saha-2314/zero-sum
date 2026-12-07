package com.zerosum.gateway.config;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverterAdapter;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * First line of defence: a request needs a valid JWT (signature, expiry, issuer) before it reaches
 * any service, except register/login and the health probe. Services validate the token again
 * (defence in depth) and enforce ownership.
 */
@Configuration
public class SecurityConfig {

  @Bean
  SecurityWebFilterChain security(ServerHttpSecurity http, GatewayProperties properties) {
    return http.csrf(ServerHttpSecurity.CsrfSpec::disable)
        .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
        .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
        .cors(cors -> cors.configurationSource(cors(properties)))
        .authorizeExchange(
            auth ->
                auth.pathMatchers(HttpMethod.POST, "/api/v1/auth/register", "/api/v1/auth/login")
                    .permitAll()
                    .pathMatchers("/livez", "/readyz")
                    .permitAll()
                    // Only served on the internal management port.
                    .pathMatchers("/actuator/health", "/actuator/health/**", "/actuator/prometheus")
                    .permitAll()
                    .pathMatchers(HttpMethod.OPTIONS, "/**")
                    .permitAll()
                    .pathMatchers("/api/v1/admin/**")
                    .hasRole("ADMIN")
                    .pathMatchers("/api/**")
                    .authenticated()
                    .anyExchange()
                    .denyAll()) // /internal/**, other actuator endpoints, anything unknown
        .oauth2ResourceServer(
            oauth ->
                oauth
                    .jwt(jwt -> jwt.jwtAuthenticationConverter(roleConverter()))
                    .authenticationEntryPoint(
                        (exchange, e) ->
                            error(
                                exchange,
                                HttpStatus.UNAUTHORIZED,
                                "UNAUTHORIZED",
                                "Authentication required"))
                    .accessDeniedHandler(
                        (exchange, e) ->
                            error(exchange, HttpStatus.FORBIDDEN, "FORBIDDEN", "Access denied")))
        .exceptionHandling(
            ex ->
                ex.authenticationEntryPoint(
                        (exchange, e) ->
                            error(
                                exchange,
                                HttpStatus.UNAUTHORIZED,
                                "UNAUTHORIZED",
                                "Authentication required"))
                    .accessDeniedHandler(
                        (exchange, e) ->
                            error(exchange, HttpStatus.FORBIDDEN, "FORBIDDEN", "Access denied")))
        .build();
  }

  @Bean
  ReactiveJwtDecoder jwtDecoder(
      @Value("${zerosum.security.jwt.secret}") String secret,
      @Value("${zerosum.security.jwt.issuer}") String issuer) {
    byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
    if (bytes.length < 32) {
      throw new IllegalStateException("zerosum.security.jwt.secret must be at least 32 bytes");
    }
    SecretKey key = new SecretKeySpec(bytes, "HmacSHA256");
    NimbusReactiveJwtDecoder decoder =
        NimbusReactiveJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
    decoder.setJwtValidator(
        new DelegatingOAuth2TokenValidator<>(JwtValidators.createDefaultWithIssuer(issuer)));
    return decoder;
  }

  private static ReactiveJwtAuthenticationConverterAdapter roleConverter() {
    JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
    authorities.setAuthoritiesClaimName("role");
    authorities.setAuthorityPrefix("ROLE_");
    JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
    converter.setJwtGrantedAuthoritiesConverter(authorities);
    return new ReactiveJwtAuthenticationConverterAdapter(converter);
  }

  private static UrlBasedCorsConfigurationSource cors(GatewayProperties properties) {
    UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
    if (properties.corsAllowedOrigins() != null && !properties.corsAllowedOrigins().isEmpty()) {
      CorsConfiguration config = new CorsConfiguration();
      config.setAllowedOrigins(properties.corsAllowedOrigins());
      config.addAllowedMethod("*");
      config.addAllowedHeader("*");
      source.registerCorsConfiguration("/api/**", config);
    }
    return source;
  }

  /** Same {code, message, traceId, timestamp} body the services return. */
  public static Mono<Void> error(
      ServerWebExchange exchange, HttpStatus status, String code, String message) {
    var response = exchange.getResponse();
    if (response.isCommitted()) {
      return Mono.empty();
    }
    response.setStatusCode(status);
    response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
    String traceId = exchange.getRequest().getHeaders().getFirst("X-Correlation-Id");
    String body =
        "{\"code\":\"%s\",\"message\":\"%s\",\"traceId\":\"%s\",\"timestamp\":\"%s\"}"
            .formatted(code, message, traceId != null ? traceId : UUID.randomUUID(), Instant.now());
    DataBuffer buffer = response.bufferFactory().wrap(body.getBytes(StandardCharsets.UTF_8));
    return response.writeWith(Mono.just(buffer));
  }
}
