package com.zerosum.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zerosum.common.events.Topics;
import org.apache.kafka.clients.admin.NewTopic;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.backoff.FixedBackOff;

/**
 * Outbox + idempotent consumers for every service that includes this module. The package is
 * registered for entity and repository scanning, so services get the two tables' entities without
 * extra configuration (each service's Flyway migration creates the tables).
 */
// Before JPA, so this package is registered before entities and repositories are scanned.
@AutoConfiguration(
    beforeName = {
      "org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration",
      "org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration"
    })
@AutoConfigurationPackage
public class MessagingAutoConfiguration {

  private static final Logger log = LoggerFactory.getLogger(MessagingAutoConfiguration.class);
  private static final int PARTITIONS = 3;

  @Bean
  JsonMessages jsonMessages(ObjectMapper objectMapper) {
    return new JsonMessages(objectMapper);
  }

  @Bean
  Outbox outbox(OutboxRepository repository, JsonMessages json) {
    return new Outbox(repository, json);
  }

  @Bean
  @ConditionalOnProperty(
      name = "zerosum.outbox.enabled",
      havingValue = "true",
      matchIfMissing = true)
  OutboxPublisher outboxPublisher(
      OutboxRepository repository, KafkaTemplate<String, String> kafka, TransactionTemplate tx) {
    return new OutboxPublisher(repository, kafka, tx);
  }

  /** Created on startup if missing (broker auto-creation is off on purpose). */
  @Bean
  KafkaAdmin.NewTopics zeroSumTopics() {
    return new KafkaAdmin.NewTopics(
        topic(Topics.ACCOUNT_COMMANDS),
        topic(Topics.ACCOUNT_EVENTS),
        topic(Topics.LEDGER_COMMANDS),
        topic(Topics.TRANSFER_EVENTS));
  }

  /**
   * Listener failures (e.g. database down) are retried in place, keeping per-key order; a message
   * that still fails is logged and skipped so one poison message can't block its partition.
   */
  @Bean
  CommonErrorHandler kafkaErrorHandler() {
    return new DefaultErrorHandler(
        (record, e) ->
            log.error(
                "Giving up on {} key={} after retries: {}",
                record.topic(),
                record.key(),
                e.getMessage()),
        new FixedBackOff(1000L, 10));
  }

  private static NewTopic topic(String name) {
    return TopicBuilder.name(name).partitions(PARTITIONS).replicas(1).build();
  }
}
