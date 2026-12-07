package com.zerosum.messaging;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Ids of consumed messages, so a redelivered message is recognised and ignored. */
@Entity
@Table(name = "processed_messages")
public class ProcessedMessage {

  @Id
  @Column(name = "message_id")
  private UUID messageId;

  @Column(name = "processed_at", nullable = false)
  private Instant processedAt;

  protected ProcessedMessage() {}
}
