package com.zerosum.account.support;

import com.zerosum.common.ledger.JournalEntryRequest;
import com.zerosum.web.client.LedgerClient;
import com.zerosum.web.client.RemoteCallException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/** Stands in for ledger-service: records what was sent, or fails on demand. */
public class RecordingLedgerClient implements LedgerClient {

  private final List<JournalEntryRequest> received = new CopyOnWriteArrayList<>();
  private volatile boolean down;

  @Override
  public RecordedEntry record(JournalEntryRequest entry) {
    if (down) {
      throw RemoteCallException.unavailable("ledger is down (test)", null);
    }
    received.add(entry);
    return new RecordedEntry(UUID.randomUUID(), entry.reference(), false);
  }

  public List<JournalEntryRequest> withReference(String reference) {
    return received.stream().filter(e -> e.reference().equals(reference)).toList();
  }

  public void setDown(boolean down) {
    this.down = down;
  }
}
