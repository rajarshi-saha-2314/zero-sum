package com.zerosum.payment.controller;

import com.zerosum.payment.controller.dto.TransferDtos.CreateTransferRequest;
import com.zerosum.payment.controller.dto.TransferDtos.TransferResponse;
import com.zerosum.payment.service.TransferService;
import com.zerosum.payment.service.TransferService.CreateResult;
import com.zerosum.web.security.CurrentUser;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/transfers")
public class TransferController {

  private final TransferService transferService;

  public TransferController(TransferService transferService) {
    this.transferService = transferService;
  }

  /**
   * 201 with the transfer in its current state; a failed transfer is still a created resource
   * (status FAILED + failureCode). The same Idempotency-Key returns the same transfer.
   */
  @PostMapping
  public ResponseEntity<TransferResponse> create(
      @AuthenticationPrincipal Jwt jwt,
      @RequestHeader("Idempotency-Key") UUID idempotencyKey,
      @Valid @RequestBody CreateTransferRequest request) {
    CreateResult result =
        transferService.create(CurrentUser.from(jwt), jwt.getTokenValue(), request, idempotencyKey);
    return ResponseEntity.created(URI.create("/api/v1/transfers/" + result.transfer().id()))
        .body(result.transfer());
  }

  @GetMapping("/{id}")
  public TransferResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
    return transferService.get(CurrentUser.from(jwt), id);
  }

  @GetMapping
  public List<TransferResponse> listForAccount(
      @AuthenticationPrincipal Jwt jwt, @RequestParam UUID accountId) {
    return transferService.listForAccount(CurrentUser.from(jwt), accountId);
  }
}
