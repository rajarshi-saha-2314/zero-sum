package com.zerosum.common.exception;

/**
 * Stable, machine-readable error codes shared by all services. Clients branch on the code, never on
 * the human-readable message. The HTTP status lives here so every service maps a code the same way.
 */
public enum ErrorCode {
  VALIDATION_FAILED(400),
  INVALID_CREDENTIALS(401),
  UNAUTHORIZED(401),
  FORBIDDEN(403),
  NOT_FOUND(404),
  ACCOUNT_NOT_FOUND(404),
  TRANSFER_NOT_FOUND(404),
  METHOD_NOT_ALLOWED(405),
  EMAIL_ALREADY_REGISTERED(409),
  IDEMPOTENCY_CONFLICT(409),
  CONCURRENT_MODIFICATION(409),
  /** A debit arrived after its transfer was already compensated; it must not apply. */
  OPERATION_ALREADY_REVERSED(409),
  INSUFFICIENT_FUNDS(422),
  ACCOUNT_NOT_ACTIVE(422),
  LIMIT_EXCEEDED(422),
  CURRENCY_MISMATCH(422),
  /** Too many requests from one client (gateway rate limit). */
  RATE_LIMITED(429),
  /** A journal entry whose debits and credits differ, or with fewer than two lines. */
  UNBALANCED_ENTRY(422),
  INTERNAL_ERROR(500),
  /** Another service failed or timed out; the outcome of the call is unknown. */
  DOWNSTREAM_UNAVAILABLE(503);

  private final int httpStatus;

  ErrorCode(int httpStatus) {
    this.httpStatus = httpStatus;
  }

  public int httpStatus() {
    return httpStatus;
  }
}
