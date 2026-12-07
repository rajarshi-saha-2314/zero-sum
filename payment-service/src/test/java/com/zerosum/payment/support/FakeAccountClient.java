package com.zerosum.payment.support;

import com.zerosum.common.account.SystemAccounts;
import com.zerosum.common.exception.ErrorCode;
import com.zerosum.payment.client.AccountClient;
import com.zerosum.web.client.RemoteCallException;
import com.zerosum.web.security.CurrentUser;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.security.oauth2.jwt.JwtDecoder;

/** In-memory account-service for the REST reads done while validating a transfer. */
public class FakeAccountClient implements AccountClient {

  private static final AtomicLong NUMBERS = new AtomicLong(1_000_000_000L);

  public static final class FakeAccount {
    public final UUID id;
    public final String number;
    public final UUID customerId;
    public final String type;
    public volatile String status = "ACTIVE";

    FakeAccount(UUID id, String number, UUID customerId, String type) {
      this.id = id;
      this.number = number;
      this.customerId = customerId;
      this.type = type;
    }
  }

  private final JwtDecoder jwtDecoder;
  private final Map<UUID, FakeAccount> accounts = new ConcurrentHashMap<>();

  public FakeAccountClient(JwtDecoder jwtDecoder) {
    this.jwtDecoder = jwtDecoder;
    accounts.put(
        SystemAccounts.FEES_ID,
        new FakeAccount(SystemAccounts.FEES_ID, "FEES-0000", null, "SYSTEM"));
  }

  public FakeAccount open(UUID customerId, String type) {
    FakeAccount account =
        new FakeAccount(UUID.randomUUID(), "ZS" + NUMBERS.incrementAndGet(), customerId, type);
    accounts.put(account.id, account);
    return account;
  }

  @Override
  public SourceAccount getOwnAccount(UUID accountId, String userToken) {
    UUID caller = CurrentUser.from(jwtDecoder.decode(userToken)).id();
    FakeAccount account = accounts.get(accountId);
    if (account == null || !caller.equals(account.customerId)) {
      throw RemoteCallException.rejected(ErrorCode.ACCOUNT_NOT_FOUND, "Account not found");
    }
    return new SourceAccount(account.id, account.number, account.type, account.status, "INR");
  }

  @Override
  public DestinationAccount findByNumber(String accountNumber) {
    return accounts.values().stream()
        .filter(a -> a.number.equals(accountNumber))
        .findFirst()
        .map(a -> new DestinationAccount(a.id, a.number, a.customerId, a.type, a.status, "INR"))
        .orElseThrow(
            () -> RemoteCallException.rejected(ErrorCode.ACCOUNT_NOT_FOUND, "Account not found"));
  }
}
