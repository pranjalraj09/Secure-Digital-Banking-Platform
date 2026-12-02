package com.fincore.nexus.dto.response;

import com.fincore.nexus.entity.Notification;
import com.fincore.nexus.entity.NotificationChannel;
import com.fincore.nexus.entity.NotificationEventType;
import com.fincore.nexus.entity.NotificationStatus;

import java.time.Instant;
import java.util.UUID;

public record NotificationResponse(
        UUID id,
        UUID paymentId,
        UUID customerId,
        NotificationChannel channel,
        NotificationEventType eventType,
        String recipient,
        String subject,
        String message,
        NotificationStatus status,
        Integer retryCount,
        String errorMessage,
        Instant sentAt,
        Instant createdAt
) {
    public static NotificationResponse fromEntity(Notification n) {
        return new NotificationResponse(
                n.getId(),
                n.getPayment() != null ? n.getPayment().getId() : null,
                n.getCustomer() != null ? n.getCustomer().getId() : null,
                n.getChannel(),
                n.getEventType(),
                n.getRecipient(),
                n.getSubject(),
                n.getMessage(),
                n.getStatus(),
                n.getRetryCount(),
                n.getErrorMessage(),
                n.getSentAt(),
                n.getCreatedAt()
        );
    }
}

