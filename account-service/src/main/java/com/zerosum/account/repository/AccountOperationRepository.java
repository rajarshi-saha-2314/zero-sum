package com.zerosum.account.repository;

import com.zerosum.account.domain.AccountOperation;
import com.zerosum.account.domain.OperationType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountOperationRepository extends JpaRepository<AccountOperation, UUID> {

  Optional<AccountOperation> findByTransferIdAndType(UUID transferId, OperationType type);

  boolean existsByTransferIdAndType(UUID transferId, OperationType type);
}
