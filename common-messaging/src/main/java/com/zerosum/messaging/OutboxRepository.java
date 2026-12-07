package com.zerosum.messaging;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OutboxRepository extends JpaRepository<OutboxEvent, UUID> {

  /**
   * Oldest unsent rows. SKIP LOCKED lets several instances poll at once without sending the same
   * row twice concurrently.
   */
  @Query(
      value =
          """
          select * from outbox_events where sent_at is null
          order by created_at limit :limit for update skip locked
          """,
      nativeQuery = true)
  List<OutboxEvent> lockUnsent(@Param("limit") int limit);

  List<OutboxEvent> findByTopicOrderByCreatedAt(String topic);
}
