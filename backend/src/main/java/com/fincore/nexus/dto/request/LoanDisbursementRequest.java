package com.fincore.nexus.dto.request;

import jakarta.validation.constraints.Size;

import java.util.UUID;

public record LoanDisbursementRequest(
        UUID fundingAccountId,
        @Size(max = 255, message = "Remarks cannot exceed 255 characters")
        String remarks
) {
}

