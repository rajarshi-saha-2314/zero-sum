package com.zerosum.account.service;

import com.zerosum.account.controller.dto.InternalDtos.AccountLookupResponse;
import com.zerosum.account.controller.dto.InternalDtos.OperationRequest;
import com.zerosum.account.controller.dto.InternalDtos.OperationResponse;
import com.zerosum.account.domain.Account;
import com.zerosum.account.domain.AccountOperation;
import com.zerosum.account.domain.OperationType;
import com.zerosum.account.factory.AccountFactory;
import com.zerosum.account.repository.AccountOperationRepository;
import com.zerosum.account.repository.AccountRepository;
import com.zerosum.common.account.SystemAccounts;
import com.zerosum.common.exception.ErrorCode;
import com.zerosum.common.exception.ZeroSumException;
import com.zerosum.common.money.Money;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The account side of a transfer, called by payment-service. Each step is idempotent per operation
 * id, and at most one of each step type can ever apply to a transfer.
 *
 * <p>Order inside every step: lock rows first, then check what was already processed. Checking
 * before locking would let two concurrent copies of the same step both see "not yet processed".
 */
@Service
public class TransferOperationService {

  private static final Logger log = LoggerFactory.getLogger(TransferOperationService.class);

  private final AccountRepository accounts;
  private final AccountOperationRepository operations;
  private final AccountLocks locks;
  private final AccountFactory factory;
  private final OptimisticLockRetry retry;
  private final TransactionTemplate tx;

  public TransferOperationService(
      AccountRepository accounts,
      AccountOperationRepository operations,
      AccountLocks locks,
      AccountFactory factory,
      OptimisticLockRetry retry,
      TransactionTemplate tx) {
    this.accounts = accounts;
    this.operations = operations;
    this.locks = locks;
    this.factory = factory;
    this.retry = retry;
    this.tx = tx;
  }

  @Transactional(readOnly = true)
  public AccountLookupResponse findByNumber(String accountNumber) {
    return accounts
        .findByAccountNumber(accountNumber)
        .map(AccountLookupResponse::from)
        .orElseThrow(AccountService::notFound);
  }

  /** Takes amount + fee from the source account; the fee goes to FEES-0000 in the same commit. */
  public OperationResponse debit(UUID accountId, OperationRequest request) {
    if (request.requestedBy() == null) {
      throw new ZeroSumException(ErrorCode.VALIDATION_FAILED, "requestedBy is required for debit");
    }
    Money amount = Money.inr(request.amount());
    Money fee = Money.inr(request.feeOrZero());
    Money total = amount.plus(fee);
    return inTransaction(
        () -> {
          Map<UUID, Account> locked =
              locks.lockInIdOrder(accountId, fee.isPositive() ? SystemAccounts.FEES_ID : null);
          Optional<OperationResponse> replay =
              replay(request, accountId, OperationType.DEBIT, total);
          if (replay.isPresent()) {
            return replay.get();
          }
          Account source = locked.get(accountId);
          if (!source.isOwnedBy(request.requestedBy())) {
            throw AccountService.notFound();
          }
          if (operations.existsByTransferIdAndType(
              request.transferId(), OperationType.REVERSE_DEBIT)) {
            throw new ZeroSumException(
                ErrorCode.OPERATION_ALREADY_REVERSED,
                "Transfer " + request.transferId() + " was already compensated");
          }
          factory.checkTransactionLimit(source.getType(), amount);
          source.debit(total);
          if (fee.isPositive()) {
            locked.get(SystemAccounts.FEES_ID).credit(fee);
          }
          return record(request, accountId, OperationType.DEBIT, total);
        });
  }

  /** Pays the amount into the destination account. */
  public OperationResponse credit(UUID accountId, OperationRequest request) {
    Money amount = Money.inr(request.amount());
    return inTransaction(
        () -> {
          Map<UUID, Account> locked = locks.lockInIdOrder(accountId);
          Optional<OperationResponse> replay =
              replay(request, accountId, OperationType.CREDIT, amount);
          if (replay.isPresent()) {
            return replay.get();
          }
          Account destination = locked.get(accountId);
          if (destination.isSystem()) {
            throw new ZeroSumException(
                ErrorCode.VALIDATION_FAILED, "Transfers cannot be paid into system accounts");
          }
          destination.credit(amount);
          return record(request, accountId, OperationType.CREDIT, amount);
        });
  }

  /**
   * Compensation: undoes the transfer's debit (amount + fee back to the source, fee out of
   * FEES-0000). If no debit exists, nothing is moved but the reversal is still recorded as a
   * tombstone, so a late copy of the debit can never apply afterwards.
   */
  public OperationResponse reverseDebit(UUID accountId, OperationRequest request) {
    Money fee = Money.inr(request.feeOrZero());
    Money total = Money.inr(request.amount()).plus(fee);
    return inTransaction(
        () -> {
          Map<UUID, Account> locked =
              locks.lockInIdOrder(accountId, fee.isPositive() ? SystemAccounts.FEES_ID : null);
          Optional<OperationResponse> replay =
              replay(request, accountId, OperationType.REVERSE_DEBIT, total);
          if (replay.isPresent()) {
            return replay.get();
          }
          Optional<AccountOperation> debit =
              operations.findByTransferIdAndType(request.transferId(), OperationType.DEBIT);
          if (debit.isPresent()) {
            if (!debit.get().matches(accountId, OperationType.DEBIT, total.amount())) {
              throw new ZeroSumException(
                  ErrorCode.VALIDATION_FAILED, "Reversal does not match the original debit");
            }
            locked.get(accountId).refundReversal(total);
            if (fee.isPositive()) {
              locked.get(SystemAccounts.FEES_ID).debit(fee);
            }
          } else {
            log.warn(
                "Reversal for transfer {} found no debit; recording tombstone",
                request.transferId());
          }
          return record(request, accountId, OperationType.REVERSE_DEBIT, total);
        });
  }

  private Optional<OperationResponse> replay(
      OperationRequest request, UUID accountId, OperationType type, Money total) {
    return operations
        .findById(request.operationId())
        .map(
            existing -> {
              if (!existing.matches(accountId, type, total.amount())) {
                throw conflict(request);
              }
              return response(existing, true);
            });
  }

  private OperationResponse record(
      OperationRequest request, UUID accountId, OperationType type, Money total) {
    AccountOperation operation =
        operations.saveAndFlush(
            new AccountOperation(
                request.operationId(), request.transferId(), accountId, type, total.amount()));
    log.info(
        "{} of {} on account {} for transfer {}", type, total, accountId, request.transferId());
    return response(operation, false);
  }

  /** One fresh transaction per attempt; a unique-key clash means a conflicting duplicate step. */
  private OperationResponse inTransaction(Supplier<OperationResponse> work) {
    try {
      return retry.execute(() -> tx.execute(status -> work.get()));
    } catch (DataIntegrityViolationException e) {
      throw new ZeroSumException(
          ErrorCode.IDEMPOTENCY_CONFLICT, "This transfer step was already applied differently");
    }
  }

  private static OperationResponse response(AccountOperation operation, boolean replayed) {
    return new OperationResponse(
        operation.getId(),
        operation.getTransferId(),
        operation.getAccountId(),
        operation.getType(),
        operation.getAmount(),
        replayed);
  }

  private static ZeroSumException conflict(OperationRequest request) {
    return new ZeroSumException(
        ErrorCode.IDEMPOTENCY_CONFLICT,
        "Operation " + request.operationId() + " was already used for a different step");
  }
}
