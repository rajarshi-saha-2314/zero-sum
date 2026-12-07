package com.zerosum.web.client;

import com.zerosum.common.exception.ErrorCode;
import com.zerosum.common.exception.ZeroSumException;

/**
 * A call to another service failed. The distinction matters for money:
 *
 * <ul>
 *   <li>{@link #isRejected()}: the other service answered 4xx. It definitely did NOT apply the
 *       operation, so it's safe to give up or compensate.
 *   <li>otherwise (5xx, timeout, connection refused): the outcome is UNKNOWN. The operation may
 *       have been applied, so the caller must retry the same idempotent request, not assume
 *       failure.
 * </ul>
 */
public class RemoteCallException extends ZeroSumException {

  private final boolean rejected;

  private RemoteCallException(ErrorCode code, String message, boolean rejected, Throwable cause) {
    super(code, message);
    this.rejected = rejected;
    if (cause != null) {
      initCause(cause);
    }
  }

  public static RemoteCallException rejected(ErrorCode code, String message) {
    return new RemoteCallException(code, message, true, null);
  }

  public static RemoteCallException unavailable(String message, Throwable cause) {
    return new RemoteCallException(ErrorCode.DOWNSTREAM_UNAVAILABLE, message, false, cause);
  }

  public boolean isRejected() {
    return rejected;
  }
}
