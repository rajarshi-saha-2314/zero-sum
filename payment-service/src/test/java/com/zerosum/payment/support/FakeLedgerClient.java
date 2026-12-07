package com.zerosum.payment.support;

import com.zerosum.common.ledger.JournalEntryRequest;
import com.zerosum.web.client.LedgerClient;
import com.zerosum.web.client.RemoteCallException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/** Stands in for ledger-service: records entries, or is unreachable for the next N calls. */
public class FakeLedgerClient implements LedgerClient {

  private final List<JournalEntryRequest> received = new CopyOnWriteArrayList<>();
  private final AtomicInteger outages = new AtomicInteger();

  @Override
  public RecordedEntry record(JournalEntryRequest entry) {
    if (outages.getAndUpdate(n -> Math.max(0, n - 1)) > 0) {
      throw RemoteCallException.unavailable("ledger unreachable (test)", null);
    }
    received.add(entry);
    return new RecordedEntry(UUID.randomUUID(), entry.reference(), false);
  }

  public void failNext(int calls) {
    outages.set(calls);
  }

  public List<JournalEntryRequest> forTransfer(UUID transferId) {
    return received.stream().filter(e -> e.reference().equals("TRANSFER:" + transferId)).toList();
  }

  public void reset() {
    outages.set(0);
  }
}
