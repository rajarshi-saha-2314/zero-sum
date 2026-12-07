package com.zerosum.messaging;

import java.util.UUID;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Transactional Outbox: instead of sending to Kafka directly (which could succeed while the DB
 * transaction rolls back, or the reverse), the message is inserted in the caller's transaction.
 * Either both the state change and the message are committed, or neither is. {@link
 * OutboxPublisher} delivers it afterwards.
 */
public class Outbox {

  private final OutboxRepository repository;
  private final JsonMessages json;

  public Outbox(OutboxRepository repository, JsonMessages json) {
    this.repository = repository;
    this.json = json;
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public void add(String topic, Object key, Object message) {
    repository.save(new OutboxEvent(UUID.randomUUID(), topic, key.toString(), json.write(message)));
  }
}
