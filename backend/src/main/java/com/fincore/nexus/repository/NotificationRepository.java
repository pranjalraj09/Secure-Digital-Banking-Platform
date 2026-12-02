package com.fincore.nexus.repository;

import com.fincore.nexus.entity.Notification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface NotificationRepository extends JpaRepository<Notification, UUID> {

    @EntityGraph(attributePaths = {"payment", "customer"})
    Optional<Notification> findById(UUID id);

    @EntityGraph(attributePaths = {"payment", "customer"})
    Page<Notification> findAllByOrderByCreatedAtDesc(Pageable pageable);

    @EntityGraph(attributePaths = {"payment", "customer"})
    Page<Notification> findByCustomerIdOrderByCreatedAtDesc(UUID customerId, Pageable pageable);

    @EntityGraph(attributePaths = {"payment", "customer"})
    List<Notification> findByPaymentIdOrderByCreatedAtDesc(UUID paymentId);
}
