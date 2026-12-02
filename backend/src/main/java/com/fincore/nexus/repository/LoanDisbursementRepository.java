package com.fincore.nexus.repository;

import com.fincore.nexus.entity.LoanDisbursement;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface LoanDisbursementRepository extends JpaRepository<LoanDisbursement, UUID> {

    @EntityGraph(attributePaths = {"loanApplication", "customerAccount"})
    Optional<LoanDisbursement> findByLoanApplicationId(UUID loanApplicationId);

    @EntityGraph(attributePaths = {"loanApplication", "customerAccount"})
    Optional<LoanDisbursement> findByIdempotencyKey(String idempotencyKey);
}

