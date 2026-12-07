package com.zerosum.ledger.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zerosum.common.exception.ErrorCode;
import com.zerosum.common.exception.ZeroSumException;
import com.zerosum.ledger.controller.dto.LedgerDtos.MismatchResponse;
import com.zerosum.ledger.controller.dto.LedgerDtos.ReportResponse;
import com.zerosum.ledger.domain.ReconciliationStatus;
import com.zerosum.ledger.support.IntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class ReconciliationIT extends IntegrationTest {

  @Autowired private ReconciliationService reconciliation;

  @Test
  void agreeingBooksProduceACleanReport() {
    deposit(UUID.randomUUID(), "100.00");

    ReportResponse report = reconciliation.run("test");

    assertThat(report.status()).isEqualTo(ReconciliationStatus.COMPLETED);
    assertThat(report.mismatchCount()).isZero();
    assertThat(report.ledgerTotal()).isEqualByComparingTo("0"); // double entry sums to zero
    assertThat(report.accountsChecked()).isGreaterThanOrEqualTo(2);
  }

  @Test
  void persistentDifferenceIsReported() {
    UUID account = UUID.randomUUID();
    deposit(account, "100.00");
    accounts.reportBalance(account, "90.00"); // account-service lost 10 somewhere

    ReportResponse report = reconciliation.run("test");

    assertThat(report.mismatchCount()).isEqualTo(1);
    MismatchResponse mismatch = report.mismatches().get(0);
    assertThat(mismatch.accountId()).isEqualTo(account);
    assertThat(mismatch.ledgerBalance()).isEqualByComparingTo("100.00");
    assertThat(mismatch.accountBalance()).isEqualByComparingTo("90.00");
    assertThat(mismatch.difference()).isEqualByComparingTo("10.00");
    assertThat(reconciliation.latest().get(0).id()).isEqualTo(report.id());
  }

  @Test
  void moneyWithoutALedgerEntryIsReported() {
    UUID account = UUID.randomUUID();
    accounts.reportBalance(account, "50.00");

    ReportResponse report = reconciliation.run("test");

    assertThat(report.mismatches())
        .singleElement()
        .satisfies(
            m -> {
              assertThat(m.accountId()).isEqualTo(account);
              assertThat(m.ledgerBalance()).isEqualByComparingTo("0");
              assertThat(m.difference()).isEqualByComparingTo("-50.00");
            });
  }

  @Test
  void transferInFlightIsNotReportedAsAMismatch() {
    UUID account = UUID.randomUUID();
    deposit(account, "100.00");
    // First pass: account-service already debited 40, the ledger entry hasn't arrived yet.
    accounts.reportBalanceOnce(account, "60.00");

    ReportResponse report = reconciliation.run("test");

    assertThat(report.mismatchCount()).isZero();
  }

  @Test
  void accountServiceOutageFailsTheRunVisibly() {
    accounts.setDown(true);

    assertThatThrownBy(() -> reconciliation.run("test"))
        .isInstanceOfSatisfying(
            ZeroSumException.class,
            e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.DOWNSTREAM_UNAVAILABLE));
    assertThat(reconciliation.latest().get(0).status()).isEqualTo(ReconciliationStatus.FAILED);
  }
}
