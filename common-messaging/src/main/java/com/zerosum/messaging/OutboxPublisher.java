package com.zerosum.messaging;

import java.util.List;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Polls the outbox and publishes to Kafka, marking rows sent only after Kafka acknowledged them. A
 * crash between the two re-sends the row later: delivery is at-least-once, which is why every
 * consumer de-duplicates by message id.
 */
public class OutboxPublisher {

  private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);
  private static final int BATCH = 100;

  private final OutboxRepository repository;
  private final KafkaTemplate<String, String> kafka;
  private final TransactionTemplate tx;

  public OutboxPublisher(
      OutboxRepository repository, KafkaTemplate<String, String> kafka, TransactionTemplate tx) {
    this.repository = repository;
    this.kafka = kafka;
    this.tx = tx;
  }

  @Scheduled(fixedDelayString = "${zerosum.outbox.poll-interval:PT0.2S}")
  public void publish() {
    try {
      Integer sent;
      do {
        sent = tx.execute(status -> publishBatch());
      } while (sent != null && sent == BATCH);
    } catch (RuntimeException e) {
      // Nothing was marked sent in the failed batch; it is retried on the next poll.
      log.warn("Outbox publish failed, will retry: {}", e.getMessage());
    }
  }

  private int publishBatch() {
    List<OutboxEvent> batch = repository.lockUnsent(BATCH);
    for (OutboxEvent event : batch) {
      try {
        kafka
            .send(event.getTopic(), event.getMessageKey(), event.getPayload())
            .get(10, TimeUnit.SECONDS);
      } catch (Exception e) {
        throw new IllegalStateException("Kafka send failed for outbox row " + event.getId(), e);
      }
      event.markSent();
    }
    return batch.size();
  }
}
