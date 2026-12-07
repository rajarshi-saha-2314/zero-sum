package com.zerosum.messaging;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** A message waiting to be published, stored in the same transaction as the change it reports. */
@Entity
@Table(name = "outbox_events")
public class OutboxEvent {

  @Id private UUID id;

  @Column(nullable = false, updatable = false)
  private String topic;

  @Column(name = "message_key", nullable = false, updatable = false)
  private String messageKey;

  @Column(nullable = false, updatable = false, columnDefinition = "text")
  private String payload;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Column(name = "sent_at")
  private Instant sentAt;

  protected OutboxEvent() {}

  OutboxEvent(UUID id, String topic, String messageKey, String payload) {
    this.id = id;
    this.topic = topic;
    this.messageKey = messageKey;
    this.payload = payload;
    this.createdAt = Instant.now();
  }

  void markSent() {
    this.sentAt = Instant.now();
  }

  public UUID getId() {
    return id;
  }

  public String getTopic() {
    return topic;
  }

  public String getMessageKey() {
    return messageKey;
  }

  public String getPayload() {
    return payload;
  }

  public Instant getSentAt() {
    return sentAt;
  }
}
