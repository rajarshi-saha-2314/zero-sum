package com.zerosum.account.service;

import com.zerosum.account.controller.dto.AccountDtos.AccountResponse;
import com.zerosum.account.controller.dto.InternalDtos.AccountBalance;
import com.zerosum.account.domain.Account;
import com.zerosum.account.domain.AccountStatus;
import com.zerosum.account.domain.AccountType;
import com.zerosum.account.factory.AccountFactory;
import com.zerosum.account.repository.AccountRepository;
import com.zerosum.common.exception.ErrorCode;
import com.zerosum.common.exception.ZeroSumException;
import com.zerosum.web.security.CurrentUser;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class AccountService {

  private final AccountRepository accounts;
  private final AccountFactory factory;
  private final OptimisticLockRetry retry;
  private final TransactionTemplate tx;

  public AccountService(
      AccountRepository accounts,
      AccountFactory factory,
      OptimisticLockRetry retry,
      TransactionTemplate tx) {
    this.accounts = accounts;
    this.factory = factory;
    this.retry = retry;
    this.tx = tx;
  }

  @Transactional
  public AccountResponse open(CurrentUser user, AccountType type) {
    Account account = accounts.save(factory.open(user.id(), type));
    return AccountResponse.from(account);
  }

  @Transactional(readOnly = true)
  public List<AccountResponse> listFor(CurrentUser user) {
    return accounts.findByCustomerIdOrderByCreatedAtAsc(user.id()).stream()
        .map(AccountResponse::from)
        .toList();
  }

  @Transactional(readOnly = true)
  public List<AccountBalance> allBalances() {
    return accounts.findAllByOrderByAccountNumberAsc().stream().map(AccountBalance::from).toList();
  }

  @Transactional(readOnly = true)
  public AccountResponse get(CurrentUser user, UUID accountId) {
    return AccountResponse.from(findVisible(user, accountId));
  }

  /**
   * Freeze/close/reactivate. This path does NOT take a row lock, so it relies on {@code @Version}:
   * if a deposit commits between our read and our write, the update fails and we retry with fresh
   * data instead of silently overwriting the newer balance.
   */
  public AccountResponse changeStatus(UUID accountId, AccountStatus status) {
    return retry.execute(
        () ->
            tx.execute(
                txStatus -> {
                  Account account = accounts.findById(accountId).orElseThrow(() -> notFound());
                  account.changeStatus(status);
                  return AccountResponse.from(accounts.saveAndFlush(account));
                }));
  }

  /**
   * Customers see only their own accounts; admins see all. Someone else's account is reported as
   * "not found" rather than "forbidden", so ids can't be probed for existence.
   */
  Account findVisible(CurrentUser user, UUID accountId) {
    Account account = accounts.findById(accountId).orElseThrow(AccountService::notFound);
    if (!user.isAdmin() && !account.isOwnedBy(user.id())) {
      throw notFound();
    }
    return account;
  }

  static ZeroSumException notFound() {
    return new ZeroSumException(ErrorCode.ACCOUNT_NOT_FOUND, "Account not found");
  }
}
