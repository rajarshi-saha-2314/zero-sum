package com.zerosum.ledger.service;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param recheckDelay wait before confirming mismatches (in-flight transfers settle meanwhile)
 * @param reportsShown how many recent reports the admin endpoint returns
 */
@ConfigurationProperties(prefix = "zerosum.reconciliation")
public record ReconciliationProperties(
    String cron, String zone, Duration recheckDelay, int reportsShown) {}
