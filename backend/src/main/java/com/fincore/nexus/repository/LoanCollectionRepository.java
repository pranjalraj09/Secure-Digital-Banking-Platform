package com.fincore.nexus.repository;

import com.fincore.nexus.entity.CollectionStatus;
import com.fincore.nexus.entity.LoanCollection;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface LoanCollectionRepository extends JpaRepository<LoanCollection, UUID> {

    @EntityGraph(attributePaths = {"loanApplication", "loanInstallment", "customer"})
    Optional<LoanCollection> findByLoanInstallmentId(UUID loanInstallmentId);

    @EntityGraph(attributePaths = {"loanApplication", "loanInstallment", "customer"})
    List<LoanCollection> findByStatusInOrderByOverdueDaysDesc(List<CollectionStatus> statuses);

    @EntityGraph(attributePaths = {"loanApplication", "loanInstallment", "customer"})
    List<LoanCollection> findByCustomerIdAndStatusInOrderByOverdueDaysDesc(UUID customerId, List<CollectionStatus> statuses);

    @EntityGraph(attributePaths = {"loanApplication", "loanInstallment", "customer"})
    List<LoanCollection> findByLoanApplicationId(UUID loanApplicationId);

    long countByLoanApplicationIdAndStatusIn(UUID loanApplicationId, List<CollectionStatus> statuses);
}

