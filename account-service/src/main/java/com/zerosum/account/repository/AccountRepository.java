package com.zerosum.account.repository;

import com.zerosum.account.domain.Account;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AccountRepository extends JpaRepository<Account, UUID> {

  List<Account> findAllByOrderByAccountNumberAsc();

  List<Account> findByCustomerIdOrderByCreatedAtAsc(UUID customerId);

  boolean existsByAccountNumber(String accountNumber);

  Optional<Account> findByAccountNumber(String accountNumber);

  /**
   * {@code SELECT ... FOR UPDATE}: other transactions that want to move money on this row wait
   * until we commit. Used for every balance change, so concurrent withdrawals are serialised and
   * each one sees the balance left by the previous one.
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select a from Account a where a.id = :id")
  Optional<Account> findByIdForUpdate(@Param("id") UUID id);

  /** Always zero at rest: every deposit/withdrawal has an equal and opposite CASH-0000 movement. */
  @Query("select coalesce(sum(a.balance), 0) from Account a")
  BigDecimal sumOfAllBalances();
}
