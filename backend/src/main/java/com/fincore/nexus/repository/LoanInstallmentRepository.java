package com.fincore.nexus.repository;

import com.fincore.nexus.entity.InstallmentStatus;
import com.fincore.nexus.entity.LoanInstallment;
import com.fincore.nexus.entity.LoanStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface LoanInstallmentRepository extends JpaRepository<LoanInstallment, UUID> {

    List<LoanInstallment> findByLoanApplicationIdOrderByInstallmentNumberAsc(UUID loanApplicationId);

    Optional<LoanInstallment> findByIdAndLoanApplicationId(UUID id, UUID loanApplicationId);

    Optional<LoanInstallment> findFirstByLoanApplicationIdAndStatusNotOrderByInstallmentNumberAsc(
            UUID loanApplicationId, InstallmentStatus status);

    @EntityGraph(attributePaths = {"loanApplication", "loanApplication.disbursementAccount", "loanApplication.customer"})
    @Query("SELECT i FROM LoanInstallment i WHERE i.dueDate <= :dueDate AND i.status IN :statuses AND i.loanApplication.status = :loanStatus ORDER BY i.dueDate ASC, i.installmentNumber ASC")
    List<LoanInstallment> findDueInstallments(@Param("dueDate") LocalDate dueDate,
                                              @Param("statuses") List<InstallmentStatus> statuses,
                                              @Param("loanStatus") LoanStatus loanStatus);

    @EntityGraph(attributePaths = {"loanApplication", "loanApplication.customer"})
    List<LoanInstallment> findByStatusOrderByDueDateAsc(InstallmentStatus status);

    @EntityGraph(attributePaths = {"loanApplication", "loanApplication.customer"})
    List<LoanInstallment> findByLoanApplicationIdAndStatusOrderByDueDateAsc(UUID loanApplicationId, InstallmentStatus status);

    long countByLoanApplicationIdAndStatusNot(UUID loanApplicationId, InstallmentStatus status);

    boolean existsByDebitReference(String debitReference);
}

