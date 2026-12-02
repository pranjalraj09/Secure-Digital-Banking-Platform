package com.fincore.nexus.dto.response;

import com.fincore.nexus.entity.DisbursementStatus;
import com.fincore.nexus.entity.LoanDisbursement;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.UUID;

public record LoanDisbursementResponse(
        UUID disbursementId,
        UUID loanApplicationId,
        String applicationNumber,
        UUID customerAccountId,
        String customerAccountNumber,
        UUID fundingAccountId,
        BigDecimal amount,
        DisbursementStatus status,
        String idempotencyKey,
        UUID fundingTransactionId,
        UUID customerTransactionId,
        UUID compensationTransactionId,
        UUID sagaId,
        String failureReason,
        String disbursedBy,
        Instant createdAt
) {
    public static LoanDisbursementResponse fromEntity(LoanDisbursement d) {
        return new LoanDisbursementResponse(
                d.getId(),
                d.getLoanApplication() != null ? d.getLoanApplication().getId() : null,
                d.getLoanApplication() != null ? d.getLoanApplication().getApplicationNumber() : null,
                d.getCustomerAccount() != null ? d.getCustomerAccount().getId() : null,
                d.getCustomerAccount() != null ? d.getCustomerAccount().getAccountNumber() : null,
                d.getFundingAccountId(),
                d.getAmount().setScale(2, RoundingMode.HALF_EVEN),
                d.getStatus(),
                d.getIdempotencyKey(),
                d.getFundingTransactionId(),
                d.getCustomerTransactionId(),
                d.getCompensationTransactionId(),
                d.getSagaId(),
                d.getFailureReason(),
                d.getDisbursedBy(),
                d.getCreatedAt()
        );
    }
}

