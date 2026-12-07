package com.zerosum.web;

import com.zerosum.common.exception.ApiError;
import com.zerosum.common.exception.ErrorCode;
import com.zerosum.common.exception.ZeroSumException;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** Turns every exception into the shared {@link ApiError} body. Never leaks internal details. */
@RestControllerAdvice
public class GlobalExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

  @ExceptionHandler(ZeroSumException.class)
  ResponseEntity<ApiError> handleBusiness(ZeroSumException ex) {
    if (ex.errorCode() == ErrorCode.DOWNSTREAM_UNAVAILABLE) {
      // The detail names internal hosts and URLs: log it, don't hand it to the client.
      log.warn("Downstream unavailable: {}", ex.getMessage());
      return respond(ex.errorCode(), "A required service is temporarily unavailable; try again");
    }
    log.info("Request rejected: {} - {}", ex.errorCode(), ex.getMessage());
    return respond(ex.errorCode(), ex.getMessage());
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  ResponseEntity<ApiError> handleInvalidBody(MethodArgumentNotValidException ex) {
    String details =
        ex.getBindingResult().getFieldErrors().stream()
            .map(error -> error.getField() + " " + error.getDefaultMessage())
            .sorted()
            .collect(Collectors.joining("; "));
    return respond(ErrorCode.VALIDATION_FAILED, details);
  }

  @ExceptionHandler(HandlerMethodValidationException.class)
  ResponseEntity<ApiError> handleInvalidParameter(HandlerMethodValidationException ex) {
    return respond(ErrorCode.VALIDATION_FAILED, "Invalid request parameter");
  }

  @ExceptionHandler(MissingRequestHeaderException.class)
  ResponseEntity<ApiError> handleMissingHeader(MissingRequestHeaderException ex) {
    return respond(ErrorCode.VALIDATION_FAILED, "Missing required header " + ex.getHeaderName());
  }

  @ExceptionHandler(MethodArgumentTypeMismatchException.class)
  ResponseEntity<ApiError> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
    return respond(ErrorCode.VALIDATION_FAILED, "Invalid value for " + ex.getName());
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  ResponseEntity<ApiError> handleUnreadable(HttpMessageNotReadableException ex) {
    return respond(ErrorCode.VALIDATION_FAILED, "Malformed request body");
  }

  /** Only reached if every retry lost the race (see OptimisticLockRetry). */
  @ExceptionHandler(OptimisticLockingFailureException.class)
  ResponseEntity<ApiError> handleOptimisticLock(OptimisticLockingFailureException ex) {
    return respond(ErrorCode.CONCURRENT_MODIFICATION, "Concurrent update; please retry");
  }

  @ExceptionHandler(Exception.class)
  ResponseEntity<ApiError> handleUnexpected(Exception ex) {
    // Spring MVC's own exceptions (404 no route, 405 wrong method, ...) carry their status.
    if (ex instanceof ErrorResponse errorResponse) {
      HttpStatusCode status = errorResponse.getStatusCode();
      ErrorCode code =
          switch (status.value()) {
            case 404 -> ErrorCode.NOT_FOUND;
            case 405 -> ErrorCode.METHOD_NOT_ALLOWED;
            default ->
                status.is4xxClientError() ? ErrorCode.VALIDATION_FAILED : ErrorCode.INTERNAL_ERROR;
          };
      return ResponseEntity.status(status)
          .body(ApiError.of(code, errorResponse.getBody().getDetail(), traceId()));
    }
    log.error("Unexpected error", ex);
    return respond(ErrorCode.INTERNAL_ERROR, "An unexpected error occurred");
  }

  private ResponseEntity<ApiError> respond(ErrorCode code, String message) {
    return ResponseEntity.status(code.httpStatus()).body(ApiError.of(code, message, traceId()));
  }

  private String traceId() {
    return MDC.get(CorrelationIdFilter.MDC_KEY);
  }
}
