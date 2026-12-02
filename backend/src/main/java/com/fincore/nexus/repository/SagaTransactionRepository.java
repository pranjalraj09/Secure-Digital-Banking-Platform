package com.fincore.nexus.repository;

import com.fincore.nexus.entity.SagaTransaction;
import com.fincore.nexus.entity.SagaType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface SagaTransactionRepository extends JpaRepository<SagaTransaction, UUID> {

    Optional<SagaTransaction> findTopBySagaTypeAndReferenceIdOrderByCreatedAtDesc(SagaType sagaType, UUID referenceId);

    List<SagaTransaction> findBySagaTypeAndReferenceIdOrderByCreatedAtDesc(SagaType sagaType, UUID referenceId);
}

