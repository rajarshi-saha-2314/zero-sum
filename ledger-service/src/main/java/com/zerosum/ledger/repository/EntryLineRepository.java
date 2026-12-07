package com.zerosum.ledger.repository;

import com.zerosum.ledger.domain.EntryLine;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EntryLineRepository extends JpaRepository<EntryLine, UUID> {

  /** An account's lines with their entries, newest first. */
  @Query(
      """
      select l from EntryLine l join fetch l.entry e
      where l.accountId = :accountId
      order by e.createdAt desc, l.lineNo
      """)
  List<EntryLine> findForAccount(@Param("accountId") UUID accountId, Pageable page);

  interface AccountBalance {
    UUID getAccountId();

    BigDecimal getBalance();
  }

  /** balance = credits - debits, per account, straight from the journal. */
  @Query(
      value =
          """
          select account_id as accountId,
                 sum(case direction when 'CREDIT' then amount else -amount end) as balance
          from entry_lines
          group by account_id
          """,
      nativeQuery = true)
  List<AccountBalance> balancesByAccount();
}
