package com.fincore.nexus.dto.response;

import com.fincore.nexus.entity.ReconciliationRecord;
import com.fincore.nexus.entity.ReconciliationStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record ReconciliationRecordResponse(
        UUID id,
        LocalDate reconciliationDate,
        UUID settlementId,
        BigDecimal totalPaymentAmount,
        BigDecimal totalSettlementDebit,
        BigDecimal totalSettlementCredit,
        Integer expectedPaymentCount,
        Integer settledEntryCount,
        Integer mismatchCount,
        ReconciliationStatus status,
        String mismatchDetails,
        String reconciledBy,
        Instant createdAt
) {
    public static ReconciliationRecordResponse fromEntity(ReconciliationRecord r) {
        return new ReconciliationRecordResponse(
                r.getId(),
                r.getReconciliationDate(),
                r.getSettlement() != null ? r.getSettlement().getId() : null,
                r.getTotalPaymentAmount().setScale(2, RoundingMode.HALF_EVEN),
                r.getTotalSettlementDebit().setScale(2, RoundingMode.HALF_EVEN),
                r.getTotalSettlementCredit().setScale(2, RoundingMode.HALF_EVEN),
                r.getExpectedPaymentCount(),
                r.getSettledEntryCount(),
                r.getMismatchCount(),
                r.getStatus(),
                r.getMismatchDetails(),
                r.getReconciledBy(),
                r.getCreatedAt()
        );
    }
}

