package com.fincore.nexus.repository;

import com.fincore.nexus.entity.Payment;
import com.fincore.nexus.entity.PaymentMode;
import com.fincore.nexus.entity.PaymentStatus;
import com.fincore.nexus.entity.SettlementStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PaymentRepository extends JpaRepository<Payment, UUID> {

    @EntityGraph(attributePaths = {"customer", "senderAccount", "receiverAccount", "beneficiary"})
    Optional<Payment> findById(UUID id);

    @EntityGraph(attributePaths = {"customer", "senderAccount", "receiverAccount", "beneficiary"})
    Optional<Payment> findByIdempotencyKey(String idempotencyKey);

    @EntityGraph(attributePaths = {"customer", "senderAccount", "receiverAccount", "beneficiary"})
    Page<Payment> findByCustomerIdOrderByCreatedAtDesc(UUID customerId, Pageable pageable);

    @EntityGraph(attributePaths = {"customer", "senderAccount", "receiverAccount", "beneficiary"})
    Page<Payment> findBySenderAccountIdOrderByCreatedAtDesc(UUID senderAccountId, Pageable pageable);

    @EntityGraph(attributePaths = {"customer", "senderAccount", "receiverAccount", "beneficiary"})
    Page<Payment> findAllByOrderByCreatedAtDesc(Pageable pageable);

    @EntityGraph(attributePaths = {"customer", "senderAccount", "receiverAccount"})
    List<Payment> findByPaymentModeAndStatusOrderByCreatedAtAsc(PaymentMode paymentMode, PaymentStatus status);

    @EntityGraph(attributePaths = {"customer", "senderAccount", "receiverAccount"})
    List<Payment> findByStatusAndSettlementStatusAndCreatedAtBetween(
            PaymentStatus status, SettlementStatus settlementStatus, Instant start, Instant end);

    List<Payment> findByStatusAndCreatedAtBetween(PaymentStatus status, Instant start, Instant end);

    long countByCustomerIdAndCreatedAtAfter(UUID customerId, Instant since);

    @Query("SELECT COALESCE(AVG(p.amount), 0) FROM Payment p WHERE p.customer.id = :customerId AND p.status = :status")
    BigDecimal findAverageAmountByCustomerIdAndStatus(@Param("customerId") UUID customerId, @Param("status") PaymentStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @EntityGraph(attributePaths = {"customer", "senderAccount", "receiverAccount", "beneficiary"})
    @Query("SELECT p FROM Payment p WHERE p.id = :id")
    Optional<Payment> findByIdWithLock(@Param("id") UUID id);
}

