package com.zerosum.payment.repository;

import com.zerosum.payment.domain.Transfer;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TransferRepository extends JpaRepository<Transfer, UUID> {

  /**
   * Transfers into or out of an account, newest first. A customer sees a transfer on the side they
   * own (sent from or received into their account); an admin sees every transfer on the account.
   */
  @Query(
      """
      select t from Transfer t
      where (t.sourceAccountId = :accountId and (:admin = true or t.sourceCustomerId = :customerId))
         or (t.destinationAccountId = :accountId
             and (:admin = true or t.destinationCustomerId = :customerId))
      order by t.createdAt desc
      """)
  List<Transfer> findVisibleForAccount(
      @Param("accountId") UUID accountId,
      @Param("customerId") UUID customerId,
      @Param("admin") boolean admin,
      Pageable page);
}
