package com.zerosum.web.security;

import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * The security baseline every ZeroSum service shares; each service only adds its own rules.
 *
 * <ul>
 *   <li>Stateless: no sessions, every request carries a JWT.
 *   <li>CSRF off: there are no cookies, so a forged cross-site request has no credentials.
 *   <li>Health and API docs are public; everything not explicitly opened requires a valid token.
 *   <li>401/403 use the shared ApiError body.
 * </ul>
 */
public final class ZeroSumSecurity {

  private ZeroSumSecurity() {}

  public static SecurityFilterChain build(
      HttpSecurity http,
      ApiErrorSecurityHandler errors,
      JwtAuthenticationConverter jwtConverter,
      Customizer<
              AuthorizeHttpRequestsConfigurer<HttpSecurity>
                  .AuthorizationManagerRequestMatcherRegistry>
          serviceRules)
      throws Exception {
    return http.csrf(AbstractHttpConfigurer::disable)
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(
            auth -> {
              // Services are reachable only inside the Docker network; Prometheus scrapes them
              // there.
              auth.requestMatchers("/actuator/health/**", "/actuator/info", "/actuator/prometheus")
                  .permitAll();
              auth.requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html")
                  .permitAll();
              serviceRules.customize(auth);
              auth.anyRequest().authenticated();
            })
        .oauth2ResourceServer(
            oauth ->
                oauth
                    .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtConverter))
                    .authenticationEntryPoint(errors)
                    .accessDeniedHandler(errors))
        .exceptionHandling(e -> e.authenticationEntryPoint(errors).accessDeniedHandler(errors))
        .build();
  }
}
