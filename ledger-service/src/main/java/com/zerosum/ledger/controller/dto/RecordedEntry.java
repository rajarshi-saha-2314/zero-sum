package com.zerosum.ledger.controller.dto;

import java.util.UUID;

/**
 * @param replayed true if an entry with this reference already existed
 */
public record RecordedEntry(UUID entryId, String reference, boolean replayed) {}
