package com.zerosum.messaging;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProcessedMessageRepository extends JpaRepository<ProcessedMessage, UUID> {

  /**
   * 1 if this is the first time the message is seen, 0 if it was already processed. Run in the same
   * transaction as the message's effects, so "processed" and "applied" commit together.
   */
  @Modifying
  @Query(
      value =
          "insert into processed_messages (message_id, processed_at) values (:id, now())"
              + " on conflict do nothing",
      nativeQuery = true)
  int markProcessed(@Param("id") UUID messageId);
}
