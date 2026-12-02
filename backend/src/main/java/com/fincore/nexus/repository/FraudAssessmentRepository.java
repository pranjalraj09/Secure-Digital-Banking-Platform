package com.fincore.nexus.repository;

import com.fincore.nexus.entity.FraudAssessment;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface FraudAssessmentRepository extends JpaRepository<FraudAssessment, UUID> {

    @EntityGraph(attributePaths = {"payment", "customer"})
    Optional<FraudAssessment> findByPaymentId(UUID paymentId);
}

