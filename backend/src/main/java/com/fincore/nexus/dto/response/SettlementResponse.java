package com.fincore.nexus.dto.response;

import com.fincore.nexus.entity.Settlement;
import com.fincore.nexus.entity.SettlementStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record SettlementResponse(
        UUID id,
        String settlementReference,
        LocalDate settlementDate,
        SettlementStatus status,
        BigDecimal totalDebitAmount,
        BigDecimal totalCreditAmount,
        Integer transactionCount,
        Instant settledAt,
        List<SettlementEntryResponse> entries,
        Instant createdAt
) {
    public static SettlementResponse fromEntity(Settlement s, boolean includeEntries) {
        List<SettlementEntryResponse> entryDtos = includeEntries && s.getEntries() != null
                ? s.getEntries().stream().map(SettlementEntryResponse::fromEntity).toList()
                : List.of();
        return new SettlementResponse(
                s.getId(),
                s.getSettlementReference(),
                s.getSettlementDate(),
                s.getStatus(),
                s.getTotalDebitAmount().setScale(2, RoundingMode.HALF_EVEN),
                s.getTotalCreditAmount().setScale(2, RoundingMode.HALF_EVEN),
                s.getTransactionCount(),
                s.getSettledAt(),
                entryDtos,
                s.getCreatedAt()
        );
    }
}

