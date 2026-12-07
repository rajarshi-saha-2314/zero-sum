package com.zerosum.notification;

import static org.assertj.core.api.Assertions.assertThat;

import com.zerosum.common.events.Topics;
import com.zerosum.common.events.TransferEvent;
import com.zerosum.messaging.JsonMessages;
import com.zerosum.notification.repository.NotificationRepository;
import com.zerosum.notification.support.IntegrationTest;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.kafka.KafkaContainer;

/** End to end through a real broker, including a duplicate delivery. */
@Import(NotificationKafkaIT.Broker.class)
@TestPropertySource(
    properties = {"spring.kafka.listener.auto-startup=true", "spring.kafka.admin.auto-create=true"})
class NotificationKafkaIT extends IntegrationTest {

  @TestConfiguration(proxyBeanMethods = false)
  static class Broker {
    @Bean
    @ServiceConnection
    KafkaContainer kafka() {
      return new KafkaContainer("apache/kafka:4.3.2");
    }
  }

  @Autowired private KafkaTemplate<String, String> kafka;
  @Autowired private JsonMessages json;
  @Autowired private NotificationRepository notifications;

  @Test
  void transferEventFromKafkaBecomesAlertsOnce() throws Exception {
    TransferEvent event =
        event(TransferEvent.Type.TRANSFER_COMPLETED, UUID.randomUUID(), UUID.randomUUID(), null);
    String key = event.transferId().toString();
    kafka.send(Topics.TRANSFER_EVENTS, key, json.write(event)).get();
    kafka.send(Topics.TRANSFER_EVENTS, key, json.write(event)).get();

    Instant deadline = Instant.now().plus(Duration.ofSeconds(60));
    while (notifications.findByTransferId(event.transferId()).size() < 4) {
      assertThat(Instant.now()).as("alerts recorded in time").isBefore(deadline);
      Thread.sleep(200);
    }
    Thread.sleep(1000); // give the duplicate time to (not) add rows
    assertThat(notifications.findByTransferId(event.transferId())).hasSize(4);
  }
}
