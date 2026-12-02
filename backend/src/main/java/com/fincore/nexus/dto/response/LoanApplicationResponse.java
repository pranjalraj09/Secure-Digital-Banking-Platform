package com.fincore.nexus.dto.response;

import com.fincore.nexus.entity.LoanApplication;
import com.fincore.nexus.entity.LoanStatus;
import com.fincore.nexus.entity.LoanType;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.UUID;

public record LoanApplicationResponse(
        UUID id,
        String applicationNumber,
        UUID customerId,
        String customerName,
        UUID disbursementAccountId,
        String disbursementAccountNumber,
        LoanType loanType,
        BigDecimal principalAmount,
        BigDecimal annualInterestRate,
        Integer tenureMonths,
        BigDecimal monthlyIncome,
        String purpose,
        LoanStatus status,
        BigDecimal outstandingBalance,
        String decisionReason,
        String decidedBy,
        Instant decidedAt,
        Instant disbursedAt,
        boolean npa,
        Instant createdAt,
        Instant updatedAt
) {
    public static LoanApplicationResponse fromEntity(LoanApplication loan) {
        return new LoanApplicationResponse(
                loan.getId(),
                loan.getApplicationNumber(),
                loan.getCustomer() != null ? loan.getCustomer().getId() : null,
                loan.getCustomer() != null ? loan.getCustomer().getFullName() : null,
                loan.getDisbursementAccount() != null ? loan.getDisbursementAccount().getId() : null,
                loan.getDisbursementAccount() != null ? loan.getDisbursementAccount().getAccountNumber() : null,
                loan.getLoanType(),
                loan.getPrincipalAmount().setScale(2, RoundingMode.HALF_EVEN),
                loan.getAnnualInterestRate().setScale(2, RoundingMode.HALF_EVEN),
                loan.getTenureMonths(),
                loan.getMonthlyIncome().setScale(2, RoundingMode.HALF_EVEN),
                loan.getPurpose(),
                loan.getStatus(),
                loan.getOutstandingBalance() != null ? loan.getOutstandingBalance().setScale(2, RoundingMode.HALF_EVEN) : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_EVEN),
                loan.getDecisionReason(),
                loan.getDecidedBy(),
                loan.getDecidedAt(),
                loan.getDisbursedAt(),
                loan.isNpa(),
                loan.getCreatedAt(),
                loan.getUpdatedAt()
        );
    }
}

