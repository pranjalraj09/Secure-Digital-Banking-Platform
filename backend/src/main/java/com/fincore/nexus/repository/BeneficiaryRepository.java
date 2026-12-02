package com.fincore.nexus.repository;

import com.fincore.nexus.entity.Beneficiary;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface BeneficiaryRepository extends JpaRepository<Beneficiary, UUID> {

    @EntityGraph(attributePaths = {"customer"})
    Optional<Beneficiary> findById(UUID id);

    @EntityGraph(attributePaths = {"customer"})
    List<Beneficiary> findByCustomerIdOrderByCreatedAtDesc(UUID customerId);

    boolean existsByCustomerIdAndAccountNumberAndIfscCode(UUID customerId, String accountNumber, String ifscCode);

    boolean existsByCustomerIdAndUpiId(UUID customerId, String upiId);
}

