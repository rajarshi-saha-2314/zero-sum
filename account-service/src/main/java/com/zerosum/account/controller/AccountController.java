package com.zerosum.account.controller;

import com.zerosum.account.controller.dto.AccountDtos.AccountResponse;
import com.zerosum.account.controller.dto.AccountDtos.AmountRequest;
import com.zerosum.account.controller.dto.AccountDtos.BalanceChangeResponse;
import com.zerosum.account.controller.dto.AccountDtos.OpenAccountRequest;
import com.zerosum.account.service.AccountService;
import com.zerosum.account.service.BalanceService;
import com.zerosum.common.money.Money;
import com.zerosum.web.security.CurrentUser;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/accounts")
public class AccountController {

  static final String IDEMPOTENCY_KEY = "Idempotency-Key";

  private final AccountService accountService;
  private final BalanceService balanceService;

  public AccountController(AccountService accountService, BalanceService balanceService) {
    this.accountService = accountService;
    this.balanceService = balanceService;
  }

  @PostMapping
  public ResponseEntity<AccountResponse> open(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody OpenAccountRequest request) {
    AccountResponse account = accountService.open(CurrentUser.from(jwt), request.type());
    return ResponseEntity.created(URI.create("/api/v1/accounts/" + account.id())).body(account);
  }

  @GetMapping
  public List<AccountResponse> list(@AuthenticationPrincipal Jwt jwt) {
    return accountService.listFor(CurrentUser.from(jwt));
  }

  @GetMapping("/{id}")
  public AccountResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
    return accountService.get(CurrentUser.from(jwt), id);
  }

  @PostMapping("/{id}/deposit")
  public BalanceChangeResponse deposit(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID id,
      @RequestHeader(IDEMPOTENCY_KEY) UUID idempotencyKey,
      @Valid @RequestBody AmountRequest request) {
    return balanceService.deposit(
        CurrentUser.from(jwt), id, Money.inr(request.amount()), idempotencyKey);
  }

  @PostMapping("/{id}/withdraw")
  public BalanceChangeResponse withdraw(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID id,
      @RequestHeader(IDEMPOTENCY_KEY) UUID idempotencyKey,
      @Valid @RequestBody AmountRequest request) {
    return balanceService.withdraw(
        CurrentUser.from(jwt), id, Money.inr(request.amount()), idempotencyKey);
  }
}
