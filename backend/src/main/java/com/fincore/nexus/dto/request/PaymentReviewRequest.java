package com.fincore.nexus.dto.request;

import jakarta.validation.constraints.Size;

public record PaymentReviewRequest(
        boolean approve,
        @Size(max = 500, message = "Reason cannot exceed 500 characters")
        String reason
) {
}

