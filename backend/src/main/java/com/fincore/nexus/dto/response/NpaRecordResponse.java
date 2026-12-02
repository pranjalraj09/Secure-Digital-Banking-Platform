package com.fincore.nexus.dto.response;

import com.fincore.nexus.entity.NPARecord;
import com.fincore.nexus.entity.NpaStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record NpaRecordResponse(
        UUID id,
        UUID loanApplicationId,
        String applicationNumber,
        UUID customerId,
        String customerName,
        Integer overdueDays,
        BigDecimal overdueAmount,
        LocalDate classificationDate,
        NpaStatus status,
        String reason,
        Instant createdAt
) {
    public static NpaRecordResponse fromEntity(NPARecord npa) {
        return new NpaRecordResponse(
                npa.getId(),
                npa.getLoanApplication() != null ? npa.getLoanApplication().getId() : null,
                npa.getLoanApplication() != null ? npa.getLoanApplication().getApplicationNumber() : null,
                npa.getCustomer() != null ? npa.getCustomer().getId() : null,
                npa.getCustomer() != null ? npa.getCustomer().getFullName() : null,
                npa.getOverdueDays(),
                npa.getOverdueAmount().setScale(2, RoundingMode.HALF_EVEN),
                npa.getClassificationDate(),
                npa.getStatus(),
                npa.getReason(),
                npa.getCreatedAt()
        );
    }
}

