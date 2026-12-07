package com.zerosum.web.client;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Where ledger-service is, from {@code zerosum.clients.ledger.*}. */
@ConfigurationProperties(prefix = "zerosum.clients.ledger")
public record LedgerClientProperties(
    String baseUrl, Duration connectTimeout, Duration readTimeout) {}
