package com.fincore.nexus.dto.request;

import com.fincore.nexus.entity.BeneficiaryType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record CreateBeneficiaryRequest(
        @NotNull(message = "Customer ID is required")
        UUID customerId,

        @NotBlank(message = "Beneficiary name is required")
        @Size(max = 150, message = "Beneficiary name cannot exceed 150 characters")
        String beneficiaryName,

        @NotNull(message = "Beneficiary type is required")
        BeneficiaryType beneficiaryType,

        @Size(max = 30, message = "Account number cannot exceed 30 characters")
        String accountNumber,

        @Size(max = 11, message = "IFSC code cannot exceed 11 characters")
        String ifscCode,

        @Size(max = 100, message = "Bank name cannot exceed 100 characters")
        String bankName,

        @Size(max = 100, message = "UPI ID cannot exceed 100 characters")
        String upiId
) {
}

