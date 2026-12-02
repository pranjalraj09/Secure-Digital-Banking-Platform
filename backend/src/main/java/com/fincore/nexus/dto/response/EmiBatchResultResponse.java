package com.fincore.nexus.dto.response;

import java.time.LocalDate;

public record EmiBatchResultResponse(
        LocalDate processDate,
        int totalDueProcessed,
        int paidCount,
        int overdueCount,
        int skippedCount
) {
}

