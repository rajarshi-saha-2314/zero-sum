package com.zerosum.notification.channel;

import java.util.UUID;

/**
 * One way of reaching a customer. Every channel bean is notified of every message (Observer):
 * adding push notifications means adding a bean, not changing the listener.
 */
public interface NotificationChannel {

  Channel type();

  void send(UUID recipientId, String message);

  enum Channel {
    EMAIL,
    SMS
  }
}
