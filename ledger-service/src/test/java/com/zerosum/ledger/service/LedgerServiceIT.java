package com.zerosum.ledger.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zerosum.common.exception.ErrorCode;
import com.zerosum.common.exception.ZeroSumException;
import com.zerosum.common.ledger.Direction;
import com.zerosum.common.ledger.EntryType;
import com.zerosum.common.ledger.JournalEntryRequest;
import com.zerosum.common.ledger.JournalEntryRequest.Line;
import com.zerosum.common.money.Money;
import com.zerosum.ledger.controller.dto.LedgerDtos.LedgerLineResponse;
import com.zerosum.ledger.support.IntegrationTest;
import com.zerosum.web.client.LedgerClient.RecordedEntry;
import com.zerosum.web.security.CurrentUser;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class LedgerServiceIT extends IntegrationTest {

  @Autowired private JdbcTemplate jdbc;

  private final CurrentUser admin = new CurrentUser(UUID.randomUUID(), CurrentUser.ADMIN);

  private int entriesWithReference(String reference) {
    return jdbc.queryForObject(
        "select count(*) from journal_entries where reference = ?", Integer.class, reference);
  }

  @Test
  void recordsATransferWithItsThreeLines() {
    UUID source = UUID.randomUUID();
    UUID destination = UUID.randomUUID();
    JournalEntryRequest transfer =
        JournalEntryRequest.transfer(
            UUID.randomUUID(), source, destination, Money.inr("1000.00"), Money.inr("2.00"));

    RecordedEntry recorded = ledgerService.record(transfer);

    assertThat(recorded.replayed()).isFalse();
    List<LedgerLineResponse> sourceLines = ledgerService.entriesFor(admin, "unused", source);
    assertThat(sourceLines)
        .singleElement()
        .satisfies(
            line -> {
              assertThat(line.entryId()).isEqualTo(recorded.entryId());
              assertThat(line.direction()).isEqualTo(Direction.DEBIT);
              assertThat(line.amount()).isEqualByComparingTo("1002.00");
              assertThat(line.type()).isEqualTo(EntryType.TRANSFER);
            });
    assertThat(ledgerService.entriesFor(admin, "unused", destination))
        .singleElement()
        .satisfies(line -> assertThat(line.direction()).isEqualTo(Direction.CREDIT));
  }

  @Test
  void sameReferenceTwiceIsRecordedOnce() {
    JournalEntryRequest deposit =
        JournalEntryRequest.deposit(UUID.randomUUID(), UUID.randomUUID(), Money.inr("50.00"));

    RecordedEntry first = ledgerService.record(deposit);
    RecordedEntry second = ledgerService.record(deposit);

    assertThat(second.replayed()).isTrue();
    assertThat(second.entryId()).isEqualTo(first.entryId());
    assertThat(entriesWithReference(deposit.reference())).isEqualTo(1);
  }

  @Test
  void sameReferenceWithDifferentLinesIsAConflict() {
    UUID key = UUID.randomUUID();
    UUID account = UUID.randomUUID();
    ledgerService.record(JournalEntryRequest.deposit(key, account, Money.inr("50.00")));

    assertThatThrownBy(
            () ->
                ledgerService.record(JournalEntryRequest.deposit(key, account, Money.inr("60.00"))))
        .isInstanceOfSatisfying(
            ZeroSumException.class,
            e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.IDEMPOTENCY_CONFLICT));
  }

  @Test
  void unbalancedEntryIsRejectedAndNothingIsStored() {
    String reference = "TRANSFER:" + UUID.randomUUID();
    JournalEntryRequest unbalanced =
        new JournalEntryRequest(
            reference,
            EntryType.TRANSFER,
            "INR",
            "broken",
            List.of(
                new Line(UUID.randomUUID(), Direction.DEBIT, new BigDecimal("100.00")),
                new Line(UUID.randomUUID(), Direction.CREDIT, new BigDecimal("98.00"))));

    assertThatThrownBy(() -> ledgerService.record(unbalanced))
        .isInstanceOfSatisfying(
            ZeroSumException.class,
            e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.UNBALANCED_ENTRY));
    assertThat(entriesWithReference(reference)).isZero();
  }

  @Test
  void concurrentDuplicatesCreateOneEntry() throws Exception {
    JournalEntryRequest deposit =
        JournalEntryRequest.deposit(UUID.randomUUID(), UUID.randomUUID(), Money.inr("10.00"));
    int threads = 10;
    CountDownLatch start = new CountDownLatch(1);
    List<Future<RecordedEntry>> futures = new ArrayList<>();
    try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
      for (int i = 0; i < threads; i++) {
        futures.add(
            pool.submit(
                () -> {
                  start.await();
                  return ledgerService.record(deposit);
                }));
      }
      start.countDown();
      List<RecordedEntry> results = new ArrayList<>();
      for (Future<RecordedEntry> f : futures) {
        results.add(f.get());
      }
      assertThat(results).extracting(RecordedEntry::entryId).containsOnly(results.get(0).entryId());
      assertThat(results).filteredOn(r -> !r.replayed()).hasSize(1);
    }
    assertThat(entriesWithReference(deposit.reference())).isEqualTo(1);
  }
}
