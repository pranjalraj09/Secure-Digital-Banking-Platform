package com.fincore.nexus.dto.request;

import jakarta.validation.constraints.Size;

public record VerifyBeneficiaryRequest(
        boolean approved,
        @Size(max = 500, message = "Notes cannot exceed 500 characters")
        String notes
) {
}

