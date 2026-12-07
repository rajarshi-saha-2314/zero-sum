package com.zerosum.notification.channel;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Mock: logs instead of calling an SMS gateway. */
@Component
public class SmsChannel implements NotificationChannel {

  private static final Logger log = LoggerFactory.getLogger(SmsChannel.class);

  @Override
  public Channel type() {
    return Channel.SMS;
  }

  @Override
  public void send(UUID recipientId, String message) {
    log.info("[SMS] to customer {}: {}", recipientId, message);
  }
}
