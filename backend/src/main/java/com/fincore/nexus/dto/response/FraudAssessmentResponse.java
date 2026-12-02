package com.fincore.nexus.dto.response;

import com.fincore.nexus.entity.FraudAssessment;
import com.fincore.nexus.entity.FraudRiskDecision;
import com.fincore.nexus.entity.FraudRiskLevel;

import java.time.Instant;
import java.util.UUID;

public record FraudAssessmentResponse(
        UUID id,
        UUID paymentId,
        UUID customerId,
        Integer riskScore,
        FraudRiskLevel riskLevel,
        FraudRiskDecision decision,
        String reasons,
        String evaluatedRules,
        Instant createdAt
) {
    public static FraudAssessmentResponse fromEntity(FraudAssessment fa) {
        return new FraudAssessmentResponse(
                fa.getId(),
                fa.getPayment() != null ? fa.getPayment().getId() : null,
                fa.getCustomer() != null ? fa.getCustomer().getId() : null,
                fa.getRiskScore(),
                fa.getRiskLevel(),
                fa.getDecision(),
                fa.getReasons(),
                fa.getEvaluatedRules(),
                fa.getCreatedAt()
        );
    }
}

