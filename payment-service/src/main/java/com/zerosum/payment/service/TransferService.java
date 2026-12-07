package com.zerosum.payment.service;

import com.zerosum.common.exception.ErrorCode;
import com.zerosum.common.exception.ZeroSumException;
import com.zerosum.common.money.Money;
import com.zerosum.payment.client.AccountClient;
import com.zerosum.payment.client.AccountClient.DestinationAccount;
import com.zerosum.payment.client.AccountClient.SourceAccount;
import com.zerosum.payment.controller.dto.TransferDtos.CreateTransferRequest;
import com.zerosum.payment.controller.dto.TransferDtos.TransferRef;
import com.zerosum.payment.controller.dto.TransferDtos.TransferResponse;
import com.zerosum.payment.domain.Transfer;
import com.zerosum.payment.fee.FeeStrategyResolver;
import com.zerosum.payment.idempotency.IdempotencyService;
import com.zerosum.payment.repository.TransferRepository;
import com.zerosum.payment.saga.TransferSagaOrchestrator;
import com.zerosum.web.security.CurrentUser;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class TransferService {

  private static final int HISTORY_LIMIT = 100;

  /**
   * @param replayed true if this Idempotency-Key had already created the transfer
   */
  public record CreateResult(TransferResponse transfer, boolean replayed) {}

  private record Claim(UUID transferId, boolean replayed) {}

  private final AccountClient accounts;
  private final TransferRepository transfers;
  private final FeeStrategyResolver fees;
  private final IdempotencyService idempotency;
  private final TransferSagaOrchestrator saga;
  private final TransferProperties properties;
  private final TransactionTemplate tx;

  public TransferService(
      AccountClient accounts,
      TransferRepository transfers,
      FeeStrategyResolver fees,
      IdempotencyService idempotency,
      TransferSagaOrchestrator saga,
      TransferProperties properties,
      TransactionTemplate tx) {
    this.accounts = accounts;
    this.transfers = transfers;
    this.fees = fees;
    this.idempotency = idempotency;
    this.saga = saga;
    this.properties = properties;
    this.tx = tx;
  }

  /**
   * Validates, then records the transfer (PENDING), the idempotency key and the first saga command
   * in one transaction. The saga continues asynchronously; the response shows the current state. A
   * repeated key returns the transfer the first request created (in its current state) and never
   * runs it again.
   */
  public CreateResult create(
      CurrentUser user, String userToken, CreateTransferRequest request, UUID idempotencyKey) {
    Money amount = Money.inr(request.amount());
    String destinationNumber = request.destinationAccountNumber().trim();
    String requestHash =
        IdempotencyService.hash(
            user.id().toString(),
            request.sourceAccountId().toString(),
            destinationNumber,
            amount.toString(),
            request.type().name());

    // Cheap path for a plain retry: no remote calls needed.
    Optional<TransferRef> known =
        idempotency.lookup(idempotencyKey, requestHash, TransferRef.class);
    if (known.isPresent()) {
      return new CreateResult(view(known.get().transferId()), true);
    }

    if (amount.isGreaterThan(Money.inr(properties.maxAmount()))) {
      throw new ZeroSumException(
          ErrorCode.LIMIT_EXCEEDED,
          "Transfers are limited to " + Money.inr(properties.maxAmount()) + " per transfer");
    }
    // Reading the source with the user's own token makes account-service enforce ownership.
    SourceAccount source = accounts.getOwnAccount(request.sourceAccountId(), userToken);
    DestinationAccount destination = accounts.findByNumber(destinationNumber);
    if (destination.isSystem()) {
      throw new ZeroSumException(ErrorCode.ACCOUNT_NOT_FOUND, "Account not found");
    }
    if (destination.id().equals(source.id())) {
      throw new ZeroSumException(
          ErrorCode.VALIDATION_FAILED, "Source and destination accounts must be different");
    }
    // Fail fast for a clear message; account-service still enforces this on every step.
    requireActive(source.status(), source.accountNumber());
    requireActive(destination.status(), destination.accountNumber());
    Money fee = fees.resolve(source.type(), request.type()).calculate(amount, request.type());

    Claim claim =
        tx.execute(
            status -> {
              Optional<TransferRef> concurrent =
                  idempotency.claim(idempotencyKey, user.id(), requestHash, TransferRef.class);
              if (concurrent.isPresent()) {
                return new Claim(concurrent.get().transferId(), true);
              }
              Transfer transfer =
                  transfers.save(
                      new Transfer(
                          user.id(),
                          source.id(),
                          destination.id(),
                          destination.customerId(),
                          amount,
                          fee,
                          request.type()));
              saga.start(transfer); // DebitCommand via the outbox, same transaction
              idempotency.complete(idempotencyKey, 201, new TransferRef(transfer.getId()));
              return new Claim(transfer.getId(), false);
            });
    return new CreateResult(view(claim.transferId()), claim.replayed());
  }

  @Transactional(readOnly = true)
  public TransferResponse get(CurrentUser user, UUID transferId) {
    Transfer transfer = transfers.findById(transferId).orElseThrow(TransferService::notFound);
    if (!user.isAdmin() && !transfer.isVisibleTo(user.id())) {
      throw notFound();
    }
    return TransferResponse.from(transfer);
  }

  @Transactional(readOnly = true)
  public List<TransferResponse> listForAccount(CurrentUser user, UUID accountId) {
    return transfers
        .findVisibleForAccount(
            accountId, user.id(), user.isAdmin(), PageRequest.of(0, HISTORY_LIMIT))
        .stream()
        .map(TransferResponse::from)
        .toList();
  }

  private TransferResponse view(UUID transferId) {
    return TransferResponse.from(transfers.findById(transferId).orElseThrow());
  }

  private static void requireActive(String status, String accountNumber) {
    if (!"ACTIVE".equals(status)) {
      throw new ZeroSumException(
          ErrorCode.ACCOUNT_NOT_ACTIVE, "Account " + accountNumber + " is " + status);
    }
  }

  private static ZeroSumException notFound() {
    return new ZeroSumException(ErrorCode.TRANSFER_NOT_FOUND, "Transfer not found");
  }
}
