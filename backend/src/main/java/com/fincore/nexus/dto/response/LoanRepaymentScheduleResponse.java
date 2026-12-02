package com.fincore.nexus.dto.response;

import com.fincore.nexus.entity.LoanRepaymentSchedule;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record LoanRepaymentScheduleResponse(
        UUID scheduleId,
        UUID loanApplicationId,
        String applicationNumber,
        BigDecimal principalAmount,
        BigDecimal annualInterestRate,
        Integer tenureMonths,
        BigDecimal monthlyEmi,
        BigDecimal totalInterest,
        BigDecimal totalRepayment,
        LocalDate startDate,
        List<LoanInstallmentResponse> installments,
        Instant createdAt
) {
    public static LoanRepaymentScheduleResponse fromEntity(LoanRepaymentSchedule schedule) {
        List<LoanInstallmentResponse> installmentResponses = schedule.getInstallments().stream()
                .map(LoanInstallmentResponse::fromEntity)
                .toList();
        return new LoanRepaymentScheduleResponse(
                schedule.getId(),
                schedule.getLoanApplication() != null ? schedule.getLoanApplication().getId() : null,
                schedule.getLoanApplication() != null ? schedule.getLoanApplication().getApplicationNumber() : null,
                schedule.getPrincipalAmount().setScale(2, RoundingMode.HALF_EVEN),
                schedule.getAnnualInterestRate().setScale(2, RoundingMode.HALF_EVEN),
                schedule.getTenureMonths(),
                schedule.getMonthlyEmi().setScale(2, RoundingMode.HALF_EVEN),
                schedule.getTotalInterest().setScale(2, RoundingMode.HALF_EVEN),
                schedule.getTotalRepayment().setScale(2, RoundingMode.HALF_EVEN),
                schedule.getStartDate(),
                installmentResponses,
                schedule.getCreatedAt()
        );
    }
}

