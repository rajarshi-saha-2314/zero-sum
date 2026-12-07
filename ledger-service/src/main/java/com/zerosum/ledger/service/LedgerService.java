package com.zerosum.ledger.service;

import com.zerosum.common.exception.ErrorCode;
import com.zerosum.common.exception.ZeroSumException;
import com.zerosum.common.ledger.JournalEntryRequest;
import com.zerosum.ledger.client.AccountClient;
import com.zerosum.ledger.controller.dto.LedgerDtos.LedgerLineResponse;
import com.zerosum.ledger.domain.JournalEntry;
import com.zerosum.ledger.repository.EntryLineRepository;
import com.zerosum.ledger.repository.JournalEntryRepository;
import com.zerosum.web.client.LedgerClient.RecordedEntry;
import com.zerosum.web.security.CurrentUser;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Records journal entries (zero-sum enforced by {@link JournalEntry#create} and again by the
 * database) and serves an account's history.
 */
@Service
public class LedgerService {

  private static final Logger log = LoggerFactory.getLogger(LedgerService.class);
  private static final int HISTORY_LIMIT = 100;

  private final JournalEntryRepository entries;
  private final EntryLineRepository lines;
  private final AccountClient accounts;
  private final TransactionTemplate tx;
  private final TransactionTemplate readOnly;

  public LedgerService(
      JournalEntryRepository entries,
      EntryLineRepository lines,
      AccountClient accounts,
      TransactionTemplate tx) {
    this.entries = entries;
    this.lines = lines;
    this.accounts = accounts;
    this.tx = tx;
    this.readOnly = new TransactionTemplate(tx.getTransactionManager());
    this.readOnly.setReadOnly(true);
  }

  /**
   * Idempotent by reference: recording the same event again returns the existing entry; the same
   * reference with different lines is a conflict (two events must never share a reference).
   */
  public RecordedEntry record(JournalEntryRequest request) {
    JournalEntry entry = JournalEntry.create(request); // throws if it doesn't balance

    Optional<RecordedEntry> existing = existing(request);
    if (existing.isPresent()) {
      return existing.get();
    }
    try {
      tx.executeWithoutResult(status -> entries.saveAndFlush(entry));
    } catch (DataIntegrityViolationException raced) {
      // Another request recorded the same reference between our check and insert.
      return existing(request).orElseThrow(() -> raced);
    }
    log.info(
        "Recorded {} entry {} ({} lines)",
        entry.getType(),
        entry.getReference(),
        request.lines().size());
    return new RecordedEntry(entry.getId(), entry.getReference(), false);
  }

  private Optional<RecordedEntry> existing(JournalEntryRequest request) {
    return readOnly.execute(
        status ->
            entries
                .findByReference(request.reference().trim())
                .map(
                    stored -> {
                      if (!stored.matches(request)) {
                        throw new ZeroSumException(
                            ErrorCode.IDEMPOTENCY_CONFLICT,
                            "Reference "
                                + stored.getReference()
                                + " is already recorded with different lines");
                      }
                      return new RecordedEntry(stored.getId(), stored.getReference(), true);
                    }));
  }

  /** An account's lines, newest first. Customers only see their own accounts. */
  public List<LedgerLineResponse> entriesFor(CurrentUser user, String userToken, UUID accountId) {
    if (!user.isAdmin()) {
      accounts.requireOwnAccount(accountId, userToken);
    }
    return readOnly.execute(
        status ->
            lines.findForAccount(accountId, PageRequest.of(0, HISTORY_LIMIT)).stream()
                .map(LedgerLineResponse::from)
                .toList());
  }
}
