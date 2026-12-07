package com.zerosum.account.service;

import com.zerosum.account.domain.Account;
import com.zerosum.account.repository.AccountRepository;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Row-locks accounts ({@code SELECT ... FOR UPDATE}) in a fixed global order: ascending id. If
 * every code path locks in the same order, two transactions can never each hold one lock while
 * waiting for the other's, so deadlocks are impossible.
 */
@Component
public class AccountLocks {

  private final AccountRepository accounts;

  public AccountLocks(AccountRepository accounts) {
    this.accounts = accounts;
  }

  /** Null ids are skipped; unknown ids fail with ACCOUNT_NOT_FOUND. Locks last until commit. */
  @Transactional(propagation = Propagation.MANDATORY)
  public Map<UUID, Account> lockInIdOrder(UUID... ids) {
    Map<UUID, Account> locked = new HashMap<>();
    for (UUID id : Stream.of(ids).filter(Objects::nonNull).distinct().sorted().toList()) {
      locked.put(id, accounts.findByIdForUpdate(id).orElseThrow(AccountService::notFound));
    }
    return locked;
  }
}
