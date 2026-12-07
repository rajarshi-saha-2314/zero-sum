package com.zerosum.payment.service;

import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param maxAmount largest single transfer, regardless of account type
 */
@ConfigurationProperties(prefix = "zerosum.transfers")
public record TransferProperties(BigDecimal maxAmount) {}
