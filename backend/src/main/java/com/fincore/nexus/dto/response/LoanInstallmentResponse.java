package com.fincore.nexus.dto.response;

import com.fincore.nexus.entity.InstallmentStatus;
import com.fincore.nexus.entity.LoanInstallment;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.UUID;

public record LoanInstallmentResponse(
        UUID id,
        Integer installmentNumber,
        LocalDate dueDate,
        BigDecimal emiAmount,
        BigDecimal principalComponent,
        BigDecimal interestComponent,
        BigDecimal remainingBalance,
        InstallmentStatus status,
        LocalDate paidDate,
        UUID paidTransactionId,
        Integer overdueDays,
        String failureReason
) {
    public static LoanInstallmentResponse fromEntity(LoanInstallment installment) {
        return new LoanInstallmentResponse(
                installment.getId(),
                installment.getInstallmentNumber(),
                installment.getDueDate(),
                installment.getEmiAmount().setScale(2, RoundingMode.HALF_EVEN),
                installment.getPrincipalComponent().setScale(2, RoundingMode.HALF_EVEN),
                installment.getInterestComponent().setScale(2, RoundingMode.HALF_EVEN),
                installment.getRemainingBalance().setScale(2, RoundingMode.HALF_EVEN),
                installment.getStatus(),
                installment.getPaidDate(),
                installment.getPaidTransactionId(),
                installment.getOverdueDays(),
                installment.getFailureReason()
        );
    }
}

