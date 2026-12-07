package com.zerosum.common.events;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** account-service's reply to an {@link AccountCommand} (topic {@code zerosum.account.events}). */
public record AccountEvent(
    UUID messageId, Type type, UUID transferId, UUID accountId, String errorCode) {

  public enum Type {
    DEBITED,
    DEBIT_FAILED,
    CREDITED,
    CREDIT_FAILED,
    DEBIT_REVERSED,
    REVERSE_FAILED
  }

  /** Same command, same reply id: a re-sent reply is recognised as a duplicate by the consumer. */
  public static UUID replyIdFor(UUID commandMessageId) {
    return UUID.nameUUIDFromBytes((commandMessageId + ":reply").getBytes(StandardCharsets.UTF_8));
  }
}
