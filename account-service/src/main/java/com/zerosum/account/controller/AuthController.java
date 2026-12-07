package com.zerosum.account.controller;

import com.zerosum.account.controller.dto.AuthDtos.LoginRequest;
import com.zerosum.account.controller.dto.AuthDtos.RegisterRequest;
import com.zerosum.account.controller.dto.AuthDtos.RegisterResponse;
import com.zerosum.account.controller.dto.AuthDtos.TokenResponse;
import com.zerosum.account.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

  private final AuthService authService;

  public AuthController(AuthService authService) {
    this.authService = authService;
  }

  @PostMapping("/register")
  @ResponseStatus(HttpStatus.CREATED)
  public RegisterResponse register(@Valid @RequestBody RegisterRequest request) {
    return authService.register(request.email(), request.password(), request.fullName());
  }

  @PostMapping("/login")
  public TokenResponse login(@Valid @RequestBody LoginRequest request) {
    return authService.login(request.email(), request.password());
  }
}
