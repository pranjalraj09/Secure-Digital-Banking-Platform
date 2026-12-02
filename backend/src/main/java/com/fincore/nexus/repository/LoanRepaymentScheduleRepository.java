package com.fincore.nexus.repository;

import com.fincore.nexus.entity.LoanRepaymentSchedule;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface LoanRepaymentScheduleRepository extends JpaRepository<LoanRepaymentSchedule, UUID> {

    @EntityGraph(attributePaths = {"loanApplication", "installments"})
    Optional<LoanRepaymentSchedule> findByLoanApplicationId(UUID loanApplicationId);

    boolean existsByLoanApplicationId(UUID loanApplicationId);
}

