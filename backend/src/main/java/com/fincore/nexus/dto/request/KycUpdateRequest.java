package com.fincore.nexus.dto.request;

import com.fincore.nexus.entity.KycStatus;
import com.fincore.nexus.entity.RiskLevel;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record KycUpdateRequest(
        @NotNull(message = "KYC status is required (PENDING, VERIFIED, REJECTED)")
        KycStatus status,

        @Size(max = 1000, message = "Notes must not exceed 1000 characters")
        String notes,

        RiskLevel riskLevel,

        UUID submissionId
) {
    public KycUpdateRequest(KycStatus status, String notes, RiskLevel riskLevel) {
        this(status, notes, riskLevel, null);
    }
}
