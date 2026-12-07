package com.zerosum.common.exception;

import java.time.Instant;

/**
 * The single error body returned by every ZeroSum API.
 *
 * @param traceId the request's correlation id, so a user-reported error can be found in the logs
 */
public record ApiError(String code, String message, String traceId, Instant timestamp) {

  public static ApiError of(ErrorCode code, String message, String traceId) {
    return new ApiError(code.name(), message, traceId, Instant.now());
  }
}
