package com.zerosum.ledger.controller;

import com.zerosum.common.ledger.JournalEntryRequest;
import com.zerosum.ledger.service.LedgerService;
import com.zerosum.web.client.LedgerClient.RecordedEntry;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Service-to-service only (SERVICE token); the gateway never routes /internal/**. */
@RestController
@RequestMapping("/internal/v1/journal-entries")
public class InternalJournalController {

  private final LedgerService ledger;

  public InternalJournalController(LedgerService ledger) {
    this.ledger = ledger;
  }

  /** 201 for a new entry, 200 if this reference was already recorded. */
  @PostMapping
  public ResponseEntity<RecordedEntry> record(@RequestBody JournalEntryRequest request) {
    RecordedEntry recorded = ledger.record(request);
    return ResponseEntity.status(recorded.replayed() ? HttpStatus.OK : HttpStatus.CREATED)
        .body(recorded);
  }
}
