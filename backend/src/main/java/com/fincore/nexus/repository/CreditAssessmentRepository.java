package com.fincore.nexus.repository;

import com.fincore.nexus.entity.CreditAssessment;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface CreditAssessmentRepository extends JpaRepository<CreditAssessment, UUID> {

    @EntityGraph(attributePaths = {"loanApplication", "customer"})
    Optional<CreditAssessment> findByLoanApplicationId(UUID loanApplicationId);
}

