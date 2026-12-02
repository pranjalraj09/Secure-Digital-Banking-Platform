package com.fincore.nexus.repository;

import com.fincore.nexus.entity.SettlementEntry;
import com.fincore.nexus.entity.SettlementEntryType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface SettlementEntryRepository extends JpaRepository<SettlementEntry, UUID> {

    boolean existsByPaymentId(UUID paymentId);

    boolean existsByPaymentIdAndEntryType(UUID paymentId, SettlementEntryType entryType);

    List<SettlementEntry> findBySettlementId(UUID settlementId);
}

