package com.fincore.nexus.repository;

import com.fincore.nexus.entity.LoanApplication;
import com.fincore.nexus.entity.LoanStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface LoanApplicationRepository extends JpaRepository<LoanApplication, UUID> {

    @EntityGraph(attributePaths = {"customer", "disbursementAccount"})
    Optional<LoanApplication> findById(UUID id);

    @EntityGraph(attributePaths = {"customer", "disbursementAccount"})
    List<LoanApplication> findByCustomerIdOrderByCreatedAtDesc(UUID customerId);

    @EntityGraph(attributePaths = {"customer", "disbursementAccount"})
    Page<LoanApplication> findByCustomerIdOrderByCreatedAtDesc(UUID customerId, Pageable pageable);

    @EntityGraph(attributePaths = {"customer", "disbursementAccount"})
    Page<LoanApplication> findAllByOrderByCreatedAtDesc(Pageable pageable);

    List<LoanApplication> findByStatusAndNpaFalse(LoanStatus status);

    boolean existsByApplicationNumber(String applicationNumber);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT l FROM LoanApplication l WHERE l.id = :id")
    Optional<LoanApplication> findByIdWithLock(@Param("id") UUID id);
}

