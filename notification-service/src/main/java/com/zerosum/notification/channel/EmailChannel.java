package com.zerosum.notification.channel;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Mock: logs instead of calling an email provider. */
@Component
public class EmailChannel implements NotificationChannel {

  private static final Logger log = LoggerFactory.getLogger(EmailChannel.class);

  @Override
  public Channel type() {
    return Channel.EMAIL;
  }

  @Override
  public void send(UUID recipientId, String message) {
    log.info("[EMAIL] to customer {}: {}", recipientId, message);
  }
}
