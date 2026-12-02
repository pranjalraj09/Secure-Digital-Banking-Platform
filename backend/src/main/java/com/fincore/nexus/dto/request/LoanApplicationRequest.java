package com.fincore.nexus.dto.request;

import com.fincore.nexus.entity.LoanType;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.UUID;

public record LoanApplicationRequest(
        @NotNull(message = "Customer ID is required")
        UUID customerId,

        @NotNull(message = "Disbursement account ID is required")
        UUID disbursementAccountId,

        @NotNull(message = "Loan type is required")
        LoanType loanType,

        @NotNull(message = "Principal amount is required")
        @DecimalMin(value = "100.00", message = "Principal amount must be at least 100.00")
        @DecimalMax(value = "10000000.00", message = "Principal amount exceeds maximum allowed limit")
        BigDecimal principalAmount,

        @DecimalMin(value = "0.00", message = "Interest rate cannot be negative")
        @DecimalMax(value = "40.00", message = "Interest rate cannot exceed 40%")
        BigDecimal annualInterestRate,

        @NotNull(message = "Tenure in months is required")
        @Min(value = 1, message = "Tenure must be at least 1 month")
        @Max(value = 360, message = "Tenure cannot exceed 360 months")
        Integer tenureMonths,

        @NotNull(message = "Monthly income is required")
        @DecimalMin(value = "1.00", message = "Monthly income must be greater than zero")
        BigDecimal monthlyIncome,

        @Size(max = 500, message = "Purpose cannot exceed 500 characters")
        String purpose
) {
}

