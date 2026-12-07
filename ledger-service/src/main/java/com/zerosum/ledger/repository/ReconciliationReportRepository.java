package com.zerosum.ledger.repository;

import com.zerosum.ledger.domain.ReconciliationReport;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ReconciliationReportRepository extends JpaRepository<ReconciliationReport, UUID> {

  @Query("select r from ReconciliationReport r order by r.startedAt desc")
  List<ReconciliationReport> findLatest(Pageable page);
}
