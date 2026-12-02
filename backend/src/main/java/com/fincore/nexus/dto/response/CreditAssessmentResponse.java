package com.fincore.nexus.dto.response;

import com.fincore.nexus.entity.CreditAssessment;
import com.fincore.nexus.entity.CreditAssessmentResult;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.UUID;

public record CreditAssessmentResponse(
        UUID id,
        UUID loanApplicationId,
        UUID customerId,
        Integer creditScore,
        Integer approvalThreshold,
        BigDecimal debtToIncomeRatio,
        boolean eligible,
        CreditAssessmentResult assessmentResult,
        String reason,
        String assessedBy,
        Instant createdAt
) {
    public static CreditAssessmentResponse fromEntity(CreditAssessment assessment) {
        return new CreditAssessmentResponse(
                assessment.getId(),
                assessment.getLoanApplication() != null ? assessment.getLoanApplication().getId() : null,
                assessment.getCustomer() != null ? assessment.getCustomer().getId() : null,
                assessment.getCreditScore(),
                assessment.getApprovalThreshold(),
                assessment.getDebtToIncomeRatio() != null ? assessment.getDebtToIncomeRatio().setScale(4, RoundingMode.HALF_EVEN) : null,
                assessment.isEligible(),
                assessment.getAssessmentResult(),
                assessment.getReason(),
                assessment.getAssessedBy(),
                assessment.getCreatedAt()
        );
    }
}

