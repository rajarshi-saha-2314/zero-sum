package com.zerosum.ledger.support;

import com.zerosum.common.exception.ErrorCode;
import com.zerosum.ledger.client.AccountClient;
import com.zerosum.ledger.repository.EntryLineRepository;
import com.zerosum.web.client.RemoteCallException;
import com.zerosum.web.security.CurrentUser;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Stands in for account-service. By default it reports exactly the balances the ledger implies (so
 * tests sharing the database don't disturb each other); tests then override single accounts to
 * create the discrepancies they want to see.
 */
public class FakeAccountClient implements AccountClient {

  private final EntryLineRepository lines;
  private final TransactionTemplate tx;
  private final JwtDecoder jwtDecoder;
  private final Map<UUID, BigDecimal> overrides = new ConcurrentHashMap<>();
  private final Map<UUID, BigDecimal> oneShotOverrides = new ConcurrentHashMap<>();
  private final Map<UUID, UUID> owners = new ConcurrentHashMap<>();
  private volatile boolean down;

  public FakeAccountClient(
      EntryLineRepository lines, TransactionTemplate tx, JwtDecoder jwtDecoder) {
    this.lines = lines;
    this.tx = tx;
    this.jwtDecoder = jwtDecoder;
  }

  /** account-service will report this balance for the account from now on. */
  public void reportBalance(UUID accountId, String balance) {
    overrides.put(accountId, new BigDecimal(balance));
  }

  /** Reported on the next balances call only (a transfer in flight). */
  public void reportBalanceOnce(UUID accountId, String balance) {
    oneShotOverrides.put(accountId, new BigDecimal(balance));
  }

  public void setOwner(UUID accountId, UUID customerId) {
    owners.put(accountId, customerId);
  }

  public void setDown(boolean down) {
    this.down = down;
  }

  public void reset() {
    overrides.clear();
    oneShotOverrides.clear();
    down = false;
  }

  @Override
  public List<AccountBalance> allBalances() {
    if (down) {
      throw RemoteCallException.unavailable("account-service unreachable (test)", null);
    }
    Map<UUID, BigDecimal> balances = new ConcurrentHashMap<>();
    tx.executeWithoutResult(
        s ->
            lines.balancesByAccount().forEach(b -> balances.put(b.getAccountId(), b.getBalance())));
    balances.putAll(overrides);
    balances.putAll(oneShotOverrides);
    oneShotOverrides.clear();
    List<AccountBalance> result = new ArrayList<>();
    balances.forEach(
        (id, balance) ->
            result.add(
                new AccountBalance(
                    id, "ZS" + id.toString().substring(0, 8), "SAVINGS", balance, "INR")));
    return result;
  }

  @Override
  public void requireOwnAccount(UUID accountId, String userToken) {
    UUID caller = CurrentUser.from(jwtDecoder.decode(userToken)).id();
    if (!caller.equals(owners.get(accountId))) {
      throw RemoteCallException.rejected(ErrorCode.ACCOUNT_NOT_FOUND, "Account not found");
    }
  }
}
