package com.zerosum.payment.controller.dto;

import com.zerosum.payment.domain.Transfer;
import com.zerosum.payment.domain.TransferStatus;
import com.zerosum.payment.domain.TransferType;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Request/response bodies for /api/v1/transfers. */
public final class TransferDtos {

  private TransferDtos() {}

  /**
   * The source is one of the caller's own accounts (by id, as listed by GET /accounts); the
   * destination is whoever they're paying, by the account number they were given.
   */
  public record CreateTransferRequest(
      @NotNull UUID sourceAccountId,
      @NotBlank @Size(max = 20) String destinationAccountNumber,
      @NotNull @Positive @Digits(integer = 17, fraction = 2) BigDecimal amount,
      @NotNull TransferType type) {}

  public record TransferResponse(
      UUID id,
      UUID sourceAccountId,
      UUID destinationAccountId,
      BigDecimal amount,
      BigDecimal fee,
      BigDecimal totalDebited,
      String currency,
      TransferType type,
      TransferStatus status,
      String failureCode,
      Instant createdAt,
      Instant updatedAt) {

    public static TransferResponse from(Transfer transfer) {
      return new TransferResponse(
          transfer.getId(),
          transfer.getSourceAccountId(),
          transfer.getDestinationAccountId(),
          transfer.getAmount().amount(),
          transfer.getFee().amount(),
          transfer.getAmount().plus(transfer.getFee()).amount(),
          transfer.getAmount().currency().getCurrencyCode(),
          transfer.getType(),
          transfer.getStatus(),
          transfer.getFailureCode(),
          transfer.getCreatedAt(),
          transfer.getUpdatedAt());
    }
  }

  /** What the idempotency record stores: a pointer to the transfer the original request made. */
  public record TransferRef(UUID transferId) {}
}
