package com.zerosum.ledger.client;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "zerosum.clients.account")
public record AccountClientProperties(
    String baseUrl, Duration connectTimeout, Duration readTimeout) {}
