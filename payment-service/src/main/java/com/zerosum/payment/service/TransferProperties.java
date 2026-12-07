package com.zerosum.payment.service;

import java.math.BigDecimal;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param maxAmount largest single transfer, regardless of account type
 * @param stepRetry how often to retry a step whose outcome is unknown (timeout, 5xx)
 */
@ConfigurationProperties(prefix = "zerosum.transfers")
public record TransferProperties(BigDecimal maxAmount, StepRetry stepRetry) {

  public record StepRetry(int maxAttempts, Duration backoff) {}
}
