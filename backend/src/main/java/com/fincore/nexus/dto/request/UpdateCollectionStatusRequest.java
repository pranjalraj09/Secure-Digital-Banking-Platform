package com.fincore.nexus.dto.request;

import com.fincore.nexus.entity.CollectionStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateCollectionStatusRequest(
        @NotNull(message = "Collection status is required")
        CollectionStatus status,

        @Size(max = 500, message = "Remarks cannot exceed 500 characters")
        String remarks
) {
}

