package com.zerosum.web.client;

import com.zerosum.common.ledger.JournalEntryRequest;
import java.util.UUID;

/**
 * Records journal entries in ledger-service. Idempotent by {@link JournalEntryRequest#reference()},
 * so a call whose outcome is unknown can simply be repeated. Throws {@link RemoteCallException}.
 */
public interface LedgerClient {

  RecordedEntry record(JournalEntryRequest entry);

  /**
   * @param replayed true if an entry with this reference already existed
   */
  record RecordedEntry(UUID entryId, String reference, boolean replayed) {}
}
