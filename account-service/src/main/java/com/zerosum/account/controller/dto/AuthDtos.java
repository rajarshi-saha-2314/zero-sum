package com.zerosum.account.controller.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** Request/response bodies for /api/v1/auth. */
public final class AuthDtos {

  private AuthDtos() {}

  /** Password max 72: BCrypt silently ignores bytes beyond 72, so longer would be misleading. */
  public record RegisterRequest(
      @NotBlank @Email @Size(max = 254) String email,
      @NotBlank @Size(min = 8, max = 72) String password,
      @NotBlank @Size(max = 100) String fullName) {

    @Override
    public String toString() {
      return "RegisterRequest[email=" + email + ", fullName=" + fullName + "]";
    }
  }

  public record RegisterResponse(UUID customerId, String email) {}

  public record LoginRequest(@NotBlank String email, @NotBlank String password) {

    @Override
    public String toString() {
      return "LoginRequest[email=" + email + "]";
    }
  }

  public record TokenResponse(String accessToken, String tokenType, long expiresIn) {}
}
