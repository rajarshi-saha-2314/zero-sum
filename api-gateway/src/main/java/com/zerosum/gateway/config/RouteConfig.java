package com.zerosum.gateway.config;

import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Public API only: each /api/v1 prefix goes to the service that owns it. /internal/** has no route,
 * so service-to-service endpoints are unreachable from outside.
 */
@Configuration
public class RouteConfig {

  @Bean
  RouteLocator routes(RouteLocatorBuilder builder, GatewayProperties properties) {
    GatewayProperties.Routes uris = properties.routes();
    return builder
        .routes()
        .route(
            "account", r -> r.path("/api/v1/auth/**", "/api/v1/accounts/**").uri(uris.accountUri()))
        .route("payment", r -> r.path("/api/v1/transfers/**").uri(uris.paymentUri()))
        .route(
            "ledger",
            r ->
                r.path("/api/v1/ledger/**", "/api/v1/admin/reconciliation/**")
                    .uri(uris.ledgerUri()))
        .route("notification", r -> r.path("/api/v1/notifications/**").uri(uris.notificationUri()))
        .build();
  }
}
