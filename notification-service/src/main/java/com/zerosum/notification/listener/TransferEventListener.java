package com.zerosum.notification.listener;

import com.zerosum.common.events.Topics;
import com.zerosum.common.events.TransferEvent;
import com.zerosum.messaging.JsonMessages;
import com.zerosum.notification.service.NotificationService;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Subscribes to final transfer states published by payment-service. */
@Component
public class TransferEventListener {

  private final NotificationService notifications;
  private final JsonMessages json;

  public TransferEventListener(NotificationService notifications, JsonMessages json) {
    this.notifications = notifications;
    this.json = json;
  }

  @KafkaListener(topics = Topics.TRANSFER_EVENTS)
  public void onMessage(String payload) {
    TransferEvent event = json.read(payload, TransferEvent.class);
    try (var ignored = MDC.putCloseable("correlationId", event.transferId().toString())) {
      notifications.handle(event);
    }
  }
}
