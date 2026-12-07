package com.zerosum.common.exception;

/**
 * Base for expected business failures; each service's exception handler maps it to {@link
 * ApiError}.
 */
public class ZeroSumException extends RuntimeException {

  private final ErrorCode errorCode;

  public ZeroSumException(ErrorCode errorCode, String message) {
    super(message);
    this.errorCode = errorCode;
  }

  public ErrorCode errorCode() {
    return errorCode;
  }
}
