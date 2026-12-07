package com.zerosum.common.events;

import com.zerosum.common.ledger.JournalEntryRequest;
import java.util.UUID;

/** Command to ledger-service (topic {@code zerosum.ledger.commands}). */
public record RecordJournalEntry(UUID messageId, JournalEntryRequest entry) {}
