package com.zerosum.account.service;

import com.zerosum.account.controller.dto.AccountDtos.BalanceChangeResponse;
import com.zerosum.account.controller.dto.AccountDtos.BalanceOperation;
import com.zerosum.account.domain.Account;
import com.zerosum.account.factory.AccountFactory;
import com.zerosum.account.idempotency.IdempotencyService;
import com.zerosum.common.account.SystemAccounts;
import com.zerosum.common.events.RecordJournalEntry;
import com.zerosum.common.events.Topics;
import com.zerosum.common.ledger.JournalEntryRequest;
import com.zerosum.common.money.Money;
import com.zerosum.messaging.Outbox;
import com.zerosum.web.security.CurrentUser;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Deposits and withdrawals. Each one moves money between the customer's account and CASH-0000, so
 * the sum of all balances stays zero.
 *
 * <p>Correctness, layer by layer:
 *
 * <ul>
 *   <li><b>Row locks</b> ({@code SELECT ... FOR UPDATE}) serialise concurrent changes to the same
 *       account, so two withdrawals can't both pass the balance check.
 *   <li><b>Lock ordering</b>: rows are always locked in id order, so two transactions can never
 *       each hold one lock and wait for the other (deadlock).
 *   <li><b>Idempotency</b>: the claim, the money movement and the stored response commit together.
 *   <li><b>{@code @Version}</b> stays as a safety net for paths that don't lock (status changes).
 *   <li><b>DB CHECK constraint</b> rejects a negative customer balance even if code had a bug.
 * </ul>
 */
@Service
public class BalanceService {

  private static final Logger log = LoggerFactory.getLogger(BalanceService.class);

  private final AccountLocks locks;
  private final AccountFactory factory;
  private final IdempotencyService idempotency;
  private final OptimisticLockRetry retry;
  private final TransactionTemplate tx;
  private final Outbox outbox;

  public BalanceService(
      AccountLocks locks,
      AccountFactory factory,
      IdempotencyService idempotency,
      OptimisticLockRetry retry,
      TransactionTemplate tx,
      Outbox outbox) {
    this.locks = locks;
    this.factory = factory;
    this.idempotency = idempotency;
    this.retry = retry;
    this.tx = tx;
    this.outbox = outbox;
  }

  public BalanceChangeResponse deposit(
      CurrentUser user, UUID accountId, Money amount, UUID idempotencyKey) {
    return change(BalanceOperation.DEPOSIT, user, accountId, amount, idempotencyKey);
  }

  public BalanceChangeResponse withdraw(
      CurrentUser user, UUID accountId, Money amount, UUID idempotencyKey) {
    return change(BalanceOperation.WITHDRAWAL, user, accountId, amount, idempotencyKey);
  }

  private BalanceChangeResponse change(
      BalanceOperation operation,
      CurrentUser user,
      UUID accountId,
      Money amount,
      UUID idempotencyKey) {
    String requestHash =
        IdempotencyService.hash(
            operation.name(), accountId.toString(), amount.toString(), user.id().toString());

    // Each retry attempt is a fresh transaction (see OptimisticLockRetry).
    BalanceChangeResponse response =
        retry.execute(
            () ->
                tx.execute(
                    status -> {
                      Optional<BalanceChangeResponse> replay =
                          idempotency.claim(
                              idempotencyKey, user.id(), requestHash, BalanceChangeResponse.class);
                      if (replay.isPresent()) {
                        return replay.get();
                      }
                      BalanceChangeResponse applied = apply(operation, user, accountId, amount);
                      idempotency.complete(idempotencyKey, 200, applied);
                      // Outbox: the ledger entry commits with the balance change, or not at all.
                      outbox.add(
                          Topics.LEDGER_COMMANDS,
                          accountId,
                          new RecordJournalEntry(
                              UUID.randomUUID(),
                              ledgerEntry(operation, idempotencyKey, accountId, amount)));
                      return applied;
                    }));

    return response;
  }

  private static JournalEntryRequest ledgerEntry(
      BalanceOperation operation, UUID idempotencyKey, UUID accountId, Money amount) {
    return operation == BalanceOperation.DEPOSIT
        ? JournalEntryRequest.deposit(idempotencyKey, accountId, amount)
        : JournalEntryRequest.withdrawal(idempotencyKey, accountId, amount);
  }

  private BalanceChangeResponse apply(
      BalanceOperation operation, CurrentUser user, UUID accountId, Money amount) {
    Map<UUID, Account> locked = locks.lockInIdOrder(accountId, SystemAccounts.CASH_ID);
    Account account = locked.get(accountId);
    Account cash = locked.get(SystemAccounts.CASH_ID);

    if (!account.isOwnedBy(user.id())) {
      throw AccountService.notFound();
    }
    factory.checkTransactionLimit(account.getType(), amount);

    switch (operation) {
      case DEPOSIT -> {
        cash.debit(amount);
        account.credit(amount);
      }
      case WITHDRAWAL -> {
        account.debit(amount);
        cash.credit(amount);
      }
    }
    log.info(
        "{} of {} on account {} (balance now {})",
        operation,
        amount,
        account.getAccountNumber(),
        account.getBalance());
    return new BalanceChangeResponse(
        account.getId(),
        operation,
        amount.amount(),
        account.getBalance().amount(),
        amount.currency().getCurrencyCode(),
        Instant.now());
  }
}
