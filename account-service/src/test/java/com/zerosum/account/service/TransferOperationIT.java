package com.zerosum.account.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.zerosum.account.controller.dto.InternalDtos.OperationRequest;
import com.zerosum.account.controller.dto.InternalDtos.OperationResponse;
import com.zerosum.account.domain.AccountStatus;
import com.zerosum.account.support.IntegrationTest;
import com.zerosum.common.account.SystemAccounts;
import com.zerosum.common.exception.ErrorCode;
import com.zerosum.common.exception.ZeroSumException;
import com.zerosum.common.money.Money;
import com.zerosum.web.security.CurrentUser;
import com.zerosum.web.security.ServiceTokenProvider;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;

@AutoConfigureMockMvc
class TransferOperationIT extends IntegrationTest {

  @Autowired private TransferOperationService operations;
  @Autowired private ServiceTokenProvider serviceTokens;
  @Autowired private MockMvc mvc;

  @Test
  void debitTakesAmountPlusFee_feeGoesToFees_creditPaysDestination() {
    CurrentUser alice = newCustomer();
    UUID aliceAccount = openAccount(alice, "1000.00").id();
    UUID bobAccount = openAccount(newCustomer(), null).id();
    BigDecimal sumBefore = accountRepository.sumOfAllBalances();
    Money feesBefore = balanceOf(SystemAccounts.FEES_ID);
    UUID transferId = UUID.randomUUID();

    operations.debit(aliceAccount, request(transferId, "100.00", "2.00", alice.id()));
    operations.credit(bobAccount, request(transferId, "100.00", null, null));

    assertThat(balanceOf(aliceAccount)).isEqualTo(Money.inr("898.00"));
    assertThat(balanceOf(bobAccount)).isEqualTo(Money.inr("100.00"));
    assertThat(balanceOf(SystemAccounts.FEES_ID)).isEqualTo(feesBefore.plus(Money.inr("2.00")));
    // A completed transfer moves money around but never creates or destroys it.
    assertThat(accountRepository.sumOfAllBalances()).isEqualByComparingTo(sumBefore);
  }

  @Test
  void retriedStepWithSameOperationIdIsAppliedOnce() {
    CurrentUser alice = newCustomer();
    UUID aliceAccount = openAccount(alice, "500.00").id();
    OperationRequest debit = request(UUID.randomUUID(), "100.00", "0", alice.id());

    OperationResponse first = operations.debit(aliceAccount, debit);
    OperationResponse retried = operations.debit(aliceAccount, debit);

    assertThat(first.replayed()).isFalse();
    assertThat(retried.replayed()).isTrue();
    assertThat(balanceOf(aliceAccount)).isEqualTo(Money.inr("400.00"));
  }

  @Test
  void secondDebitForTheSameTransferIsRejectedEvenWithANewOperationId() {
    CurrentUser alice = newCustomer();
    UUID aliceAccount = openAccount(alice, "500.00").id();
    UUID transferId = UUID.randomUUID();
    operations.debit(aliceAccount, request(transferId, "100.00", "0", alice.id()));

    assertErrorCode(
        () -> operations.debit(aliceAccount, request(transferId, "100.00", "0", alice.id())),
        ErrorCode.IDEMPOTENCY_CONFLICT);
    assertThat(balanceOf(aliceAccount)).isEqualTo(Money.inr("400.00"));
  }

  @Test
  void onlyTheOwnerCanBeDebited() {
    UUID aliceAccount = openAccount(newCustomer(), "500.00").id();
    CurrentUser mallory = newCustomer();
    assertErrorCode(
        () ->
            operations.debit(aliceAccount, request(UUID.randomUUID(), "10.00", "0", mallory.id())),
        ErrorCode.ACCOUNT_NOT_FOUND);
  }

  @Test
  void reversalRefundsSourceAndFees_evenIfTheSourceWasFrozenMeanwhile() {
    CurrentUser alice = newCustomer();
    UUID aliceAccount = openAccount(alice, "1000.00").id();
    Money feesBefore = balanceOf(SystemAccounts.FEES_ID);
    UUID transferId = UUID.randomUUID();
    operations.debit(aliceAccount, request(transferId, "100.00", "5.00", alice.id()));
    accountService.changeStatus(aliceAccount, AccountStatus.FROZEN);

    operations.reverseDebit(aliceAccount, request(transferId, "100.00", "5.00", null));

    assertThat(balanceOf(aliceAccount)).isEqualTo(Money.inr("1000.00"));
    assertThat(balanceOf(SystemAccounts.FEES_ID)).isEqualTo(feesBefore);
  }

  @Test
  void reversalBeforeDebitLeavesATombstoneThatBlocksTheLateDebit() {
    CurrentUser alice = newCustomer();
    UUID aliceAccount = openAccount(alice, "300.00").id();
    UUID transferId = UUID.randomUUID();

    OperationResponse reversal =
        operations.reverseDebit(aliceAccount, request(transferId, "100.00", "0", null));
    assertThat(reversal.replayed()).isFalse();
    assertThat(balanceOf(aliceAccount)).isEqualTo(Money.inr("300.00"));

    assertErrorCode(
        () -> operations.debit(aliceAccount, request(transferId, "100.00", "0", alice.id())),
        ErrorCode.OPERATION_ALREADY_REVERSED);
    assertThat(balanceOf(aliceAccount)).isEqualTo(Money.inr("300.00"));
  }

  @Test
  void creditIsRefusedForFrozenOrSystemAccounts() {
    UUID bobAccount = openAccount(newCustomer(), null).id();
    accountService.changeStatus(bobAccount, AccountStatus.FROZEN);

    assertErrorCode(
        () -> operations.credit(bobAccount, request(UUID.randomUUID(), "10.00", null, null)),
        ErrorCode.ACCOUNT_NOT_ACTIVE);
    assertErrorCode(
        () ->
            operations.credit(
                SystemAccounts.CASH_ID, request(UUID.randomUUID(), "10.00", null, null)),
        ErrorCode.VALIDATION_FAILED);
  }

  @Test
  void internalApiAcceptsServiceTokensAndRejectsCustomerTokens() throws Exception {
    String accountNumber =
        accountService
            .open(newCustomer(), com.zerosum.account.domain.AccountType.SAVINGS)
            .accountNumber();

    mvc.perform(
            get("/internal/v1/accounts/by-number/{n}", accountNumber)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + serviceTokens.token()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.accountNumber").value(accountNumber));

    String customerToken = authService.login(registerCustomerEmail(), PASSWORD).accessToken();
    mvc.perform(
            get("/internal/v1/accounts/by-number/{n}", accountNumber)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));
  }

  private String registerCustomerEmail() {
    String email = randomEmail();
    authService.register(email, PASSWORD, "Customer");
    return email;
  }

  private static OperationRequest request(
      UUID transferId, String amount, String fee, UUID requestedBy) {
    return new OperationRequest(
        UUID.randomUUID(),
        transferId,
        new BigDecimal(amount),
        fee == null ? null : new BigDecimal(fee),
        requestedBy);
  }

  private static void assertErrorCode(Runnable action, ErrorCode expected) {
    assertThatThrownBy(action::run)
        .isInstanceOf(ZeroSumException.class)
        .extracting(e -> ((ZeroSumException) e).errorCode())
        .isEqualTo(expected);
  }
}
