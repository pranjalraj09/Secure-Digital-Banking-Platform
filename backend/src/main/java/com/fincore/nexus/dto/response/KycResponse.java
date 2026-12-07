package com.fincore.nexus.dto.response;

import com.fincore.nexus.entity.Customer;
import com.fincore.nexus.entity.KycStatus;
import com.fincore.nexus.entity.RiskLevel;

import java.time.Instant;
import java.util.UUID;

public record KycResponse(
        UUID customerId,
        String customerName,
        KycStatus kycStatus,
        String kycNotes,
        RiskLevel riskLevel,
        Instant updatedAt,
        UUID submissionId,
        Instant submittedAt
) {
    public static KycResponse fromEntity(Customer customer) {
        return fromEntity(customer, null, null);
    }

    public static KycResponse fromEntity(Customer customer, UUID submissionId, Instant submittedAt) {
        return new KycResponse(
                customer.getId(),
                customer.getFullName(),
                customer.getKycStatus(),
                customer.getKycNotes(),
                customer.getRiskLevel(),
                customer.getUpdatedAt(),
                submissionId,
                submittedAt
        );
    }
}
