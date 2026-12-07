package com.zerosum.account.idempotency;

import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IdempotencyRecordRepository extends JpaRepository<IdempotencyRecord, UUID> {

  /**
   * Atomically claims a key. Returns 1 if this transaction inserted the row, 0 if it already
   * existed. If another in-flight transaction holds the same key, Postgres makes this statement
   * wait until that transaction commits (then 0) or rolls back (then 1). That wait is what stops
   * two concurrent duplicates from both moving money.
   */
  @Modifying
  @Query(
      value =
          """
          INSERT INTO idempotency_records (idempotency_key, customer_id, request_hash, created_at)
          VALUES (:key, :customerId, :requestHash, now())
          ON CONFLICT (idempotency_key) DO NOTHING
          """,
      nativeQuery = true)
  int tryClaim(
      @Param("key") UUID key,
      @Param("customerId") UUID customerId,
      @Param("requestHash") String requestHash);

  @Modifying
  @Query("delete from IdempotencyRecord r where r.createdAt < :cutoff")
  int deleteOlderThan(@Param("cutoff") Instant cutoff);
}
