package com.zerosum.payment.support;

import com.zerosum.common.exception.ErrorCode;
import com.zerosum.common.money.Money;
import com.zerosum.payment.client.AccountClient;
import com.zerosum.web.client.RemoteCallException;
import com.zerosum.web.security.CurrentUser;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.security.oauth2.jwt.JwtDecoder;

/**
 * In-memory stand-in for account-service with the same contract: operations are idempotent by
 * operation id, a reversal leaves a tombstone that blocks a late debit, the fee goes to FEES.
 * Faults can be injected per step to simulate rejections, lost requests and lost responses.
 */
public class FakeAccountClient implements AccountClient {

  public enum Fault {
    /** 4xx: the step is definitely not applied. */
    REJECT,
    /** Timeout before the request arrived: not applied, outcome unknown to the caller. */
    LOSE_REQUEST,
    /** Applied, but the response never came back: outcome unknown to the caller. */
    LOSE_RESPONSE
  }

  public static final String DEBIT = "debit";
  public static final String CREDIT = "credit";
  public static final String REVERSE_DEBIT = "reverse-debit";

  private static final UUID FEES_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
  private static final AtomicLong NUMBERS = new AtomicLong(1_000_000_000L);

  public static final class FakeAccount {
    public final UUID id = UUID.randomUUID();
    public final String number = "ZS" + NUMBERS.incrementAndGet();
    public final UUID customerId;
    public final String type;
    public volatile String status = "ACTIVE";
    private Money balance;

    FakeAccount(UUID customerId, String type, Money balance) {
      this.customerId = customerId;
      this.type = type;
      this.balance = balance;
    }
  }

  private record Applied(UUID transferId, Money total) {}

  private final JwtDecoder jwtDecoder;
  private final Map<UUID, FakeAccount> accounts = new HashMap<>();
  private final Map<UUID, OperationResult> appliedOps = new HashMap<>();
  private final Map<UUID, Applied> debitsByTransfer = new HashMap<>();
  private final Set<UUID> reversedTransfers = new HashSet<>();
  private final Map<String, Deque<Fault>> faults = new HashMap<>();
  private final Map<String, Integer> calls = new HashMap<>();
  private final FakeAccount fees;

  public FakeAccountClient(JwtDecoder jwtDecoder) {
    this.jwtDecoder = jwtDecoder;
    this.fees = new FakeAccount(null, "SYSTEM", Money.inr("0.00"));
    accounts.put(FEES_ID, fees);
  }

  // ---- test controls ----

  public synchronized FakeAccount open(UUID customerId, String type, String balance) {
    FakeAccount account = new FakeAccount(customerId, type, Money.inr(balance));
    accounts.put(account.id, account);
    return account;
  }

  public synchronized FakeAccount feesAccount() {
    return fees;
  }

  public synchronized Money balanceOf(FakeAccount account) {
    return account.balance;
  }

  /** The next {@code times} calls of {@code step} hit {@code fault}. */
  public synchronized void inject(String step, Fault fault, int times) {
    Deque<Fault> queue = faults.computeIfAbsent(step, s -> new ArrayDeque<>());
    for (int i = 0; i < times; i++) {
      queue.add(fault);
    }
  }

  public synchronized int callsTo(String step) {
    return calls.getOrDefault(step, 0);
  }

  public synchronized void reset() {
    faults.clear();
    calls.clear();
  }

  // ---- AccountClient ----

  @Override
  public synchronized SourceAccount getOwnAccount(UUID accountId, String userToken) {
    UUID caller = CurrentUser.from(jwtDecoder.decode(userToken)).id();
    FakeAccount account = accounts.get(accountId);
    if (account == null || !caller.equals(account.customerId)) {
      throw RemoteCallException.rejected(ErrorCode.ACCOUNT_NOT_FOUND, "Account not found");
    }
    return new SourceAccount(account.id, account.number, account.type, account.status, "INR");
  }

  @Override
  public synchronized DestinationAccount findByNumber(String accountNumber) {
    if (accountNumber.equals("FEES-0000")) {
      return new DestinationAccount(fees.id, "FEES-0000", null, "SYSTEM", "ACTIVE", "INR");
    }
    return accounts.values().stream()
        .filter(a -> a.number.equals(accountNumber))
        .findFirst()
        .map(a -> new DestinationAccount(a.id, a.number, a.customerId, a.type, a.status, "INR"))
        .orElseThrow(
            () -> RemoteCallException.rejected(ErrorCode.ACCOUNT_NOT_FOUND, "Account not found"));
  }

  @Override
  public synchronized OperationResult debit(UUID accountId, OperationRequest request) {
    return step(
        DEBIT,
        request,
        () -> {
          if (reversedTransfers.contains(request.transferId())) {
            throw RemoteCallException.rejected(
                ErrorCode.OPERATION_ALREADY_REVERSED, "Debit was already reversed");
          }
          FakeAccount account = active(accountId);
          Money fee = Money.inr(request.fee() == null ? "0.00" : request.fee().toPlainString());
          Money total = Money.inr(request.amount().toPlainString()).plus(fee);
          if (account.balance.isLessThan(total)) {
            throw RemoteCallException.rejected(ErrorCode.INSUFFICIENT_FUNDS, "Insufficient funds");
          }
          account.balance = account.balance.minus(total);
          fees.balance = fees.balance.plus(fee);
          debitsByTransfer.put(request.transferId(), new Applied(request.transferId(), total));
          return result(request, accountId, "DEBIT");
        });
  }

  @Override
  public synchronized OperationResult credit(UUID accountId, OperationRequest request) {
    return step(
        CREDIT,
        request,
        () -> {
          FakeAccount account = active(accountId);
          account.balance = account.balance.plus(Money.inr(request.amount().toPlainString()));
          return result(request, accountId, "CREDIT");
        });
  }

  @Override
  public synchronized OperationResult reverseDebit(UUID accountId, OperationRequest request) {
    return step(
        REVERSE_DEBIT,
        request,
        () -> {
          // Tombstone first: whether or not the debit ever arrived, it can no longer apply.
          reversedTransfers.add(request.transferId());
          Applied debit = debitsByTransfer.remove(request.transferId());
          if (debit != null) {
            FakeAccount account = accounts.get(accountId);
            Money fee = Money.inr(request.fee() == null ? "0.00" : request.fee().toPlainString());
            account.balance = account.balance.plus(debit.total());
            fees.balance = fees.balance.minus(fee);
          }
          return result(request, accountId, "REVERSE_DEBIT");
        });
  }

  private OperationResult step(
      String step, OperationRequest request, java.util.function.Supplier<OperationResult> apply) {
    calls.merge(step, 1, Integer::sum);
    Fault fault = faults.getOrDefault(step, new ArrayDeque<>()).poll();
    if (fault == Fault.REJECT) {
      throw RemoteCallException.rejected(ErrorCode.ACCOUNT_NOT_ACTIVE, "Injected rejection");
    }
    if (fault == Fault.LOSE_REQUEST) {
      throw RemoteCallException.unavailable("Injected timeout before " + step, null);
    }
    OperationResult known = appliedOps.get(request.operationId());
    OperationResult result;
    if (known != null) {
      result = replayOf(known);
    } else {
      result = apply.get();
      appliedOps.put(request.operationId(), result);
    }
    if (fault == Fault.LOSE_RESPONSE) {
      throw RemoteCallException.unavailable("Injected timeout after " + step, null);
    }
    return result;
  }

  private FakeAccount active(UUID accountId) {
    FakeAccount account = accounts.get(accountId);
    if (account == null) {
      throw RemoteCallException.rejected(ErrorCode.ACCOUNT_NOT_FOUND, "Account not found");
    }
    if (!"ACTIVE".equals(account.status)) {
      throw RemoteCallException.rejected(ErrorCode.ACCOUNT_NOT_ACTIVE, "Account is not active");
    }
    return account;
  }

  private static OperationResult result(OperationRequest request, UUID accountId, String type) {
    return new OperationResult(
        request.operationId(), request.transferId(), accountId, type, request.amount(), false);
  }

  private static OperationResult replayOf(OperationResult r) {
    return new OperationResult(
        r.operationId(), r.transferId(), r.accountId(), r.type(), r.amount(), true);
  }
}
