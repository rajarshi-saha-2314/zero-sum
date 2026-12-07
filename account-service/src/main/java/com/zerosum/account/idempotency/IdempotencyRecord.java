package com.zerosum.account.idempotency;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Rows are inserted by {@link IdempotencyRecordRepository#tryClaim}; this entity completes them.
 */
@Entity
@Table(name = "idempotency_records")
public class IdempotencyRecord {

  @Id
  @Column(name = "idempotency_key")
  private UUID key;

  @Column(name = "customer_id", nullable = false)
  private UUID customerId;

  @JdbcTypeCode(SqlTypes.CHAR)
  @Column(name = "request_hash", nullable = false, length = 64)
  private String requestHash;

  @Column(name = "response_status")
  private Integer responseStatus;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "response_body")
  private String responseBody;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  protected IdempotencyRecord() {}

  void complete(int status, String body) {
    this.responseStatus = status;
    this.responseBody = body;
  }

  public UUID getKey() {
    return key;
  }

  public UUID getCustomerId() {
    return customerId;
  }

  public String getRequestHash() {
    return requestHash;
  }

  public Integer getResponseStatus() {
    return responseStatus;
  }

  public String getResponseBody() {
    return responseBody;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }
}
