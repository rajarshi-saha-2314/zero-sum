package com.zerosum.web.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zerosum.common.exception.ApiError;
import com.zerosum.common.exception.ErrorCode;
import com.zerosum.web.CorrelationIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;

/**
 * Security failures happen in the filter chain, before any controller, so {@code
 * GlobalExceptionHandler} never sees them. This writes the same {@link ApiError} body for 401/403.
 */
public class ApiErrorSecurityHandler implements AuthenticationEntryPoint, AccessDeniedHandler {

  private final ObjectMapper objectMapper;

  public ApiErrorSecurityHandler(ObjectMapper objectMapper) {
    this.objectMapper = objectMapper;
  }

  @Override
  public void commence(
      HttpServletRequest request, HttpServletResponse response, AuthenticationException ex)
      throws IOException {
    write(response, ErrorCode.UNAUTHORIZED, "Missing, invalid or expired access token");
  }

  @Override
  public void handle(
      HttpServletRequest request, HttpServletResponse response, AccessDeniedException ex)
      throws IOException {
    write(response, ErrorCode.FORBIDDEN, "You are not allowed to perform this action");
  }

  private void write(HttpServletResponse response, ErrorCode code, String message)
      throws IOException {
    response.setStatus(code.httpStatus());
    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
    ApiError body = ApiError.of(code, message, MDC.get(CorrelationIdFilter.MDC_KEY));
    objectMapper.writeValue(response.getOutputStream(), body);
  }
}
