package com.fincore.nexus.dto.response;

import com.fincore.nexus.entity.CollectionStatus;
import com.fincore.nexus.entity.LoanCollection;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record LoanCollectionResponse(
        UUID id,
        UUID loanApplicationId,
        String applicationNumber,
        UUID loanInstallmentId,
        Integer installmentNumber,
        LocalDate dueDate,
        UUID customerId,
        String customerName,
        BigDecimal overdueAmount,
        Integer overdueDays,
        Integer missedInstallments,
        CollectionStatus status,
        String remarks,
        Instant lastAttemptAt,
        Instant resolvedAt,
        Instant createdAt
) {
    public static LoanCollectionResponse fromEntity(LoanCollection c) {
        return new LoanCollectionResponse(
                c.getId(),
                c.getLoanApplication() != null ? c.getLoanApplication().getId() : null,
                c.getLoanApplication() != null ? c.getLoanApplication().getApplicationNumber() : null,
                c.getLoanInstallment() != null ? c.getLoanInstallment().getId() : null,
                c.getLoanInstallment() != null ? c.getLoanInstallment().getInstallmentNumber() : null,
                c.getLoanInstallment() != null ? c.getLoanInstallment().getDueDate() : null,
                c.getCustomer() != null ? c.getCustomer().getId() : null,
                c.getCustomer() != null ? c.getCustomer().getFullName() : null,
                c.getOverdueAmount().setScale(2, RoundingMode.HALF_EVEN),
                c.getOverdueDays(),
                c.getMissedInstallments(),
                c.getStatus(),
                c.getRemarks(),
                c.getLastAttemptAt(),
                c.getResolvedAt(),
                c.getCreatedAt()
        );
    }
}

