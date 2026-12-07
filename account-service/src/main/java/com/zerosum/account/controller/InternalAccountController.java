package com.zerosum.account.controller;

import com.zerosum.account.controller.dto.InternalDtos.AccountBalance;
import com.zerosum.account.controller.dto.InternalDtos.AccountLookupResponse;
import com.zerosum.account.controller.dto.InternalDtos.OperationRequest;
import com.zerosum.account.controller.dto.InternalDtos.OperationResponse;
import com.zerosum.account.service.AccountService;
import com.zerosum.account.service.TransferOperationService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Service-to-service API used by payment-service and ledger-service (SERVICE token required, see
 * SecurityConfig). The gateway never routes /internal/**. These calls map 1:1 to the Kafka commands
 * of Phase 4.
 */
@RestController
@RequestMapping("/internal/v1/accounts")
public class InternalAccountController {

  private final TransferOperationService operations;
  private final AccountService accounts;

  public InternalAccountController(TransferOperationService operations, AccountService accounts) {
    this.operations = operations;
    this.accounts = accounts;
  }

  /** Every account's balance, system accounts included (used by ledger reconciliation). */
  @GetMapping("/balances")
  public List<AccountBalance> balances() {
    return accounts.allBalances();
  }

  @GetMapping("/by-number/{accountNumber}")
  public AccountLookupResponse findByNumber(@PathVariable String accountNumber) {
    return operations.findByNumber(accountNumber);
  }

  @PostMapping("/{id}/debit")
  public OperationResponse debit(
      @PathVariable UUID id, @Valid @RequestBody OperationRequest request) {
    return operations.debit(id, request);
  }

  @PostMapping("/{id}/credit")
  public OperationResponse credit(
      @PathVariable UUID id, @Valid @RequestBody OperationRequest request) {
    return operations.credit(id, request);
  }

  @PostMapping("/{id}/reverse-debit")
  public OperationResponse reverseDebit(
      @PathVariable UUID id, @Valid @RequestBody OperationRequest request) {
    return operations.reverseDebit(id, request);
  }
}
