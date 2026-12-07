package com.zerosum.payment.client;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param readTimeout bounded on purpose: a hung account-service must not hold payment threads
 *     forever. A timeout is treated as "outcome unknown", never as "failed".
 */
@ConfigurationProperties(prefix = "zerosum.clients.account")
public record AccountClientProperties(
    String baseUrl, Duration connectTimeout, Duration readTimeout) {}
