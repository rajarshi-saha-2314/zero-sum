package com.zerosum.notification.service;

import com.zerosum.common.events.TransferEvent;
import com.zerosum.common.money.Money;
import com.zerosum.messaging.ProcessedMessageRepository;
import com.zerosum.notification.channel.NotificationChannel;
import com.zerosum.notification.domain.Notification;
import com.zerosum.notification.repository.NotificationRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Turns a final transfer state into customer messages on every channel. */
@Service
public class NotificationService {

  private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

  private final List<NotificationChannel> channels;
  private final NotificationRepository notifications;
  private final ProcessedMessageRepository processed;
  private final TransactionTemplate tx;

  public NotificationService(
      List<NotificationChannel> channels,
      NotificationRepository notifications,
      ProcessedMessageRepository processed,
      TransactionTemplate tx) {
    this.channels = channels;
    this.notifications = notifications;
    this.processed = processed;
    this.tx = tx;
  }

  public void handle(TransferEvent event) {
    // Record first, send after commit: a redelivered event is dropped by message id, so no customer
    // gets the same alert twice. (A crash between commit and send loses the alert; a real provider
    // would get its own outbox.)
    List<Notification> toSend =
        tx.execute(
            status -> {
              if (processed.markProcessed(event.messageId()) == 0) {
                log.info("Duplicate transfer event {} ignored", event.messageId());
                return List.<Notification>of();
              }
              return notifications.saveAll(build(event));
            });
    for (Notification n : toSend) {
      channels.stream()
          .filter(c -> c.type() == n.channel())
          .forEach(c -> c.send(n.recipientId(), n.message()));
    }
  }

  private List<Notification> build(TransferEvent event) {
    String amount =
        Money.of(event.amount(), java.util.Currency.getInstance(event.currency())).toString();
    String ref = event.transferId().toString().substring(0, 8);
    List<Notification> out = new ArrayList<>();
    if (event.type() == TransferEvent.Type.TRANSFER_COMPLETED) {
      addForAllChannels(
          out, event, event.initiatedBy(), "Transfer " + ref + " of " + amount + " completed.");
      UUID receiver = event.destinationCustomerId();
      if (receiver != null && !receiver.equals(event.initiatedBy())) {
        addForAllChannels(out, event, receiver, "You received " + amount + " (ref " + ref + ").");
      }
    } else {
      addForAllChannels(
          out,
          event,
          event.initiatedBy(),
          "Transfer "
              + ref
              + " of "
              + amount
              + " failed ("
              + event.failureCode()
              + "). No money moved.");
    }
    return out;
  }

  private void addForAllChannels(
      List<Notification> out, TransferEvent event, UUID recipient, String message) {
    for (NotificationChannel channel : channels) {
      out.add(
          new Notification(
              recipient, event.transferId(), channel.type(), event.type().name(), message));
    }
  }
}
