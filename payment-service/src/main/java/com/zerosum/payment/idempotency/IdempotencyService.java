package com.zerosum.payment.idempotency;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zerosum.common.exception.ErrorCode;
import com.zerosum.common.exception.ZeroSumException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Makes an operation safe to retry. Usage, inside one transaction:
 *
 * <ol>
 *   <li>{@link #claim}: empty means "first time, go ahead"; a value means "already done, return
 *       this".
 *   <li>do the work
 *   <li>{@link #complete}: store the response.
 * </ol>
 *
 * Because the claim, the money movement and the stored response share one transaction, either all
 * of them commit or none do. A failed attempt leaves no record, so the client can safely retry it.
 */
@Service
public class IdempotencyService {

  private static final Logger log = LoggerFactory.getLogger(IdempotencyService.class);

  private final IdempotencyRecordRepository repository;
  private final ObjectMapper objectMapper;
  private final Duration retention;

  public IdempotencyService(
      IdempotencyRecordRepository repository,
      ObjectMapper objectMapper,
      @Value("${zerosum.idempotency.retention:PT24H}") Duration retention) {
    this.repository = repository;
    this.objectMapper = objectMapper;
    this.retention = retention;
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public <T> Optional<T> claim(UUID key, UUID customerId, String requestHash, Class<T> type) {
    if (repository.tryClaim(key, customerId, requestHash) == 1) {
      return Optional.empty();
    }
    IdempotencyRecord existing =
        repository
            .findById(key)
            .orElseThrow(() -> new IllegalStateException("Claimed key vanished: " + key));
    if (!existing.getRequestHash().equals(requestHash)) {
      throw new ZeroSumException(
          ErrorCode.IDEMPOTENCY_CONFLICT,
          "Idempotency-Key was already used with a different request");
    }
    log.info("Replaying stored response for idempotency key {}", key);
    return Optional.of(read(existing.getResponseBody(), type));
  }

  /**
   * Read-only check for an already completed request, so a plain retry is answered without any
   * other work. Not a substitute for {@link #claim}: two first-time requests can both see "empty"
   * here, and only the claim's primary key decides which one wins.
   */
  @Transactional(readOnly = true)
  public <T> Optional<T> lookup(UUID key, String requestHash, Class<T> type) {
    return repository
        .findById(key)
        .filter(existing -> existing.getResponseBody() != null)
        .map(
            existing -> {
              if (!existing.getRequestHash().equals(requestHash)) {
                throw new ZeroSumException(
                    ErrorCode.IDEMPOTENCY_CONFLICT,
                    "Idempotency-Key was already used with a different request");
              }
              return read(existing.getResponseBody(), type);
            });
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public void complete(UUID key, int status, Object response) {
    IdempotencyRecord idempotencyRecord =
        repository
            .findById(key)
            .orElseThrow(() -> new IllegalStateException("Unclaimed key: " + key));
    idempotencyRecord.complete(status, write(response));
  }

  /** SHA-256 over the parts that define "the same request". */
  public static String hash(String... parts) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      byte[] bytes = digest.digest(String.join("|", parts).getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(bytes);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is always available", e);
    }
  }

  @Scheduled(cron = "${zerosum.idempotency.cleanup-cron:0 0 * * * *}")
  @Transactional
  public void purgeExpired() {
    int deleted = repository.deleteOlderThan(Instant.now().minus(retention));
    if (deleted > 0) {
      log.info("Purged {} expired idempotency records", deleted);
    }
  }

  private String write(Object value) {
    try {
      return objectMapper.writeValueAsString(value);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException("Cannot serialise idempotent response", e);
    }
  }

  private <T> T read(String json, Class<T> type) {
    try {
      return objectMapper.readValue(json, type);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException("Cannot read stored idempotent response", e);
    }
  }
}
