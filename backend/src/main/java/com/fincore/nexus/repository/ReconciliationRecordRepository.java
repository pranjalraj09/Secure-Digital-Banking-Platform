package com.fincore.nexus.repository;

import com.fincore.nexus.entity.ReconciliationRecord;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Repository
public interface ReconciliationRecordRepository extends JpaRepository<ReconciliationRecord, UUID> {

    @EntityGraph(attributePaths = {"settlement"})
    Page<ReconciliationRecord> findAllByOrderByCreatedAtDesc(Pageable pageable);

    @EntityGraph(attributePaths = {"settlement"})
    List<ReconciliationRecord> findByReconciliationDateOrderByCreatedAtDesc(LocalDate date);
}

