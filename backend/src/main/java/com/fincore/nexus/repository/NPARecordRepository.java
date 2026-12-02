package com.fincore.nexus.repository;

import com.fincore.nexus.entity.NPARecord;
import com.fincore.nexus.entity.NpaStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface NPARecordRepository extends JpaRepository<NPARecord, UUID> {

    @EntityGraph(attributePaths = {"loanApplication", "customer"})
    Optional<NPARecord> findByLoanApplicationId(UUID loanApplicationId);

    boolean existsByLoanApplicationId(UUID loanApplicationId);

    @EntityGraph(attributePaths = {"loanApplication", "customer"})
    List<NPARecord> findByStatusOrderByClassificationDateDesc(NpaStatus status);

    @EntityGraph(attributePaths = {"loanApplication", "customer"})
    List<NPARecord> findAllByOrderByClassificationDateDesc();
}

