package com.fincore.nexus.repository;

import com.fincore.nexus.entity.Settlement;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface SettlementRepository extends JpaRepository<Settlement, UUID> {

    @EntityGraph(attributePaths = {"entries"})
    Optional<Settlement> findById(UUID id);

    Page<Settlement> findAllByOrderBySettlementDateDescCreatedAtDesc(Pageable pageable);

    List<Settlement> findBySettlementDate(LocalDate settlementDate);
}

