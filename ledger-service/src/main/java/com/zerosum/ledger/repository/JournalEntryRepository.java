package com.zerosum.ledger.repository;

import com.zerosum.ledger.domain.JournalEntry;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JournalEntryRepository extends JpaRepository<JournalEntry, UUID> {

  @EntityGraph(attributePaths = "lines")
  Optional<JournalEntry> findByReference(String reference);
}
