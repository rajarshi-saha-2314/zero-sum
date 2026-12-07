package com.zerosum.ledger.controller;

import com.zerosum.ledger.controller.dto.LedgerDtos.ReportResponse;
import com.zerosum.ledger.service.ReconciliationService;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** ADMIN only (see SecurityConfig). */
@RestController
@RequestMapping("/api/v1/admin/reconciliation")
public class ReconciliationController {

  private final ReconciliationService reconciliation;

  public ReconciliationController(ReconciliationService reconciliation) {
    this.reconciliation = reconciliation;
  }

  /** Runs a reconciliation now and returns its report. */
  @PostMapping("/run")
  public ReportResponse run(@AuthenticationPrincipal Jwt jwt) {
    return reconciliation.run("admin:" + jwt.getSubject());
  }

  /** Most recent reports first, with their mismatches. */
  @GetMapping("/reports")
  public List<ReportResponse> reports() {
    return reconciliation.latest();
  }
}
