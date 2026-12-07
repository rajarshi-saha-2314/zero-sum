package com.zerosum.account.factory;

import com.zerosum.account.domain.AccountType;
import java.math.BigDecimal;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Per-type product rules, from {@code zerosum.accounts.*} in application.yml.
 *
 * @param perTransactionLimit the largest single deposit or withdrawal allowed, per account type
 */
@ConfigurationProperties(prefix = "zerosum.accounts")
public record AccountProperties(Map<AccountType, BigDecimal> perTransactionLimit) {}
