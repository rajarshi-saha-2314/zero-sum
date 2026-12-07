package com.zerosum.notification.domain;

import com.zerosum.notification.channel.NotificationChannel.Channel;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "notifications")
public class Notification {

  @Id private UUID id;

  @Column(name = "recipient_id", nullable = false)
  private UUID recipientId;

  @Column(name = "transfer_id", nullable = false)
  private UUID transferId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private Channel channel;

  @Column(name = "event_type", nullable = false)
  private String eventType;

  @Column(nullable = false)
  private String message;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  protected Notification() {}

  public Notification(
      UUID recipientId, UUID transferId, Channel channel, String eventType, String message) {
    this.id = UUID.randomUUID();
    this.recipientId = recipientId;
    this.transferId = transferId;
    this.channel = channel;
    this.eventType = eventType;
    this.message = message;
    this.createdAt = Instant.now();
  }

  public UUID id() {
    return id;
  }

  public UUID recipientId() {
    return recipientId;
  }

  public UUID transferId() {
    return transferId;
  }

  public Channel channel() {
    return channel;
  }

  public String eventType() {
    return eventType;
  }

  public String message() {
    return message;
  }

  public Instant createdAt() {
    return createdAt;
  }
}
