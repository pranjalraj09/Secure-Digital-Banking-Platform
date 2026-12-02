package com.fincore.nexus.dto.response;

import com.fincore.nexus.entity.Payment;
import com.fincore.nexus.entity.PaymentMode;
import com.fincore.nexus.entity.PaymentStatus;
import com.fincore.nexus.entity.SettlementStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.UUID;

public record PaymentResponse(
        UUID id,
        String paymentReference,
        String idempotencyKey,
        UUID customerId,
        UUID senderAccountId,
        String senderAccountNumber,
        UUID receiverAccountId,
        String receiverAccountNumber,
        String receiverIfsc,
        String receiverUpiId,
        UUID beneficiaryId,
        PaymentMode paymentMode,
        BigDecimal amount,
        String currency,
        PaymentStatus status,
        String description,
        String externalReference,
        String neftBatchId,
        SettlementStatus settlementStatus,
        UUID debitTransactionId,
        UUID creditTransactionId,
        UUID reversalTransactionId,
        UUID sagaId,
        String failureReason,
        FraudAssessmentResponse fraudAssessment,
        Instant processedAt,
        Instant createdAt
) {
    public static PaymentResponse fromEntity(Payment p, FraudAssessmentResponse fraud) {
        return new PaymentResponse(
                p.getId(),
                p.getPaymentReference(),
                p.getIdempotencyKey(),
                p.getCustomer() != null ? p.getCustomer().getId() : null,
                p.getSenderAccount() != null ? p.getSenderAccount().getId() : null,
                p.getSenderAccount() != null ? p.getSenderAccount().getAccountNumber() : null,
                p.getReceiverAccount() != null ? p.getReceiverAccount().getId() : null,
                p.getReceiverAccountNumber(),
                p.getReceiverIfsc(),
                p.getReceiverUpiId(),
                p.getBeneficiary() != null ? p.getBeneficiary().getId() : null,
                p.getPaymentMode(),
                p.getAmount().setScale(2, RoundingMode.HALF_EVEN),
                p.getCurrency(),
                p.getStatus(),
                p.getDescription(),
                p.getExternalReference(),
                p.getNeftBatchId(),
                p.getSettlementStatus(),
                p.getDebitTransactionId(),
                p.getCreditTransactionId(),
                p.getReversalTransactionId(),
                p.getSagaId(),
                p.getFailureReason(),
                fraud,
                p.getProcessedAt(),
                p.getCreatedAt()
        );
    }

    public static PaymentResponse fromEntity(Payment p) {
        return fromEntity(p, null);
    }
}

