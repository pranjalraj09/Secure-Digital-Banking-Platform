package com.fincore.nexus.dto.response;

import com.fincore.nexus.entity.Payment;
import com.fincore.nexus.entity.PaymentMode;
import com.fincore.nexus.entity.PaymentStatus;
import com.fincore.nexus.entity.SagaStatus;
import com.fincore.nexus.entity.SettlementStatus;

import java.time.Instant;
import java.util.UUID;

public record PaymentStatusResponse(
        UUID paymentId,
        String paymentReference,
        PaymentMode paymentMode,
        PaymentStatus status,
        SettlementStatus settlementStatus,
        String externalReference,
        String neftBatchId,
        UUID sagaId,
        SagaStatus sagaStatus,
        String sagaCurrentStep,
        String failureReason,
        Instant processedAt
) {
    public static PaymentStatusResponse of(Payment p, SagaStatus sagaStatus, String sagaCurrentStep) {
        return new PaymentStatusResponse(
                p.getId(),
                p.getPaymentReference(),
                p.getPaymentMode(),
                p.getStatus(),
                p.getSettlementStatus(),
                p.getExternalReference(),
                p.getNeftBatchId(),
                p.getSagaId(),
                sagaStatus,
                sagaCurrentStep,
                p.getFailureReason(),
                p.getProcessedAt()
        );
    }
}

