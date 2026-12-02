package com.fincore.nexus.dto.response;

import com.fincore.nexus.entity.SettlementEntry;
import com.fincore.nexus.entity.SettlementEntryType;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.UUID;

public record SettlementEntryResponse(
        UUID id,
        UUID paymentId,
        UUID accountId,
        SettlementEntryType entryType,
        BigDecimal amount,
        String currency,
        String reference,
        Instant createdAt
) {
    public static SettlementEntryResponse fromEntity(SettlementEntry entry) {
        return new SettlementEntryResponse(
                entry.getId(),
                entry.getPayment() != null ? entry.getPayment().getId() : null,
                entry.getAccountId(),
                entry.getEntryType(),
                entry.getAmount().setScale(2, RoundingMode.HALF_EVEN),
                entry.getCurrency(),
                entry.getReference(),
                entry.getCreatedAt()
        );
    }
}

