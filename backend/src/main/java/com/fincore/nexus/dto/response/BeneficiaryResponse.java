package com.fincore.nexus.dto.response;

import com.fincore.nexus.entity.Beneficiary;
import com.fincore.nexus.entity.BeneficiaryStatus;
import com.fincore.nexus.entity.BeneficiaryType;

import java.time.Instant;
import java.util.UUID;

public record BeneficiaryResponse(
        UUID id,
        UUID customerId,
        String beneficiaryName,
        BeneficiaryType beneficiaryType,
        String accountNumber,
        String ifscCode,
        String bankName,
        String upiId,
        boolean verified,
        BeneficiaryStatus status,
        String verificationNotes,
        Instant verifiedAt,
        Instant createdAt
) {
    public static BeneficiaryResponse fromEntity(Beneficiary b) {
        return new BeneficiaryResponse(
                b.getId(),
                b.getCustomer() != null ? b.getCustomer().getId() : null,
                b.getBeneficiaryName(),
                b.getBeneficiaryType(),
                b.getAccountNumber(),
                b.getIfscCode(),
                b.getBankName(),
                b.getUpiId(),
                b.isVerified(),
                b.getStatus(),
                b.getVerificationNotes(),
                b.getVerifiedAt(),
                b.getCreatedAt()
        );
    }
}
