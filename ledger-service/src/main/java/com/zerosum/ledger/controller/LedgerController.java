package com.zerosum.ledger.controller;

import com.zerosum.ledger.controller.dto.LedgerDtos.LedgerLineResponse;
import com.zerosum.ledger.service.LedgerService;
import com.zerosum.web.security.CurrentUser;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Read-only: the ledger has no endpoint that changes or deletes an entry. */
@RestController
@RequestMapping("/api/v1/ledger")
public class LedgerController {

  private final LedgerService ledger;

  public LedgerController(LedgerService ledger) {
    this.ledger = ledger;
  }

  @GetMapping("/accounts/{id}/entries")
  public List<LedgerLineResponse> entries(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
    return ledger.entriesFor(CurrentUser.from(jwt), jwt.getTokenValue(), id);
  }
}
