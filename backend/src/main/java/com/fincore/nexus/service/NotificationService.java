package com.fincore.nexus.service;

import com.fincore.nexus.config.NotificationProperties;
import com.fincore.nexus.dto.response.NotificationResponse;
import com.fincore.nexus.entity.Customer;
import com.fincore.nexus.entity.Notification;
import com.fincore.nexus.entity.NotificationChannel;
import com.fincore.nexus.entity.NotificationEventType;
import com.fincore.nexus.entity.NotificationStatus;
import com.fincore.nexus.entity.Payment;
import com.fincore.nexus.exception.ResourceNotFoundException;
import com.fincore.nexus.repository.NotificationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final NotificationRepository notificationRepository;
    private final EmailNotificationProvider emailProvider;
    private final SmsNotificationProvider smsProvider;
    private final NotificationProperties properties;

    public NotificationService(NotificationRepository notificationRepository,
                               EmailNotificationProvider emailProvider,
                               SmsNotificationProvider smsProvider,
                               NotificationProperties properties) {
        this.notificationRepository = notificationRepository;
        this.emailProvider = emailProvider;
        this.smsProvider = smsProvider;
        this.properties = properties;
    }

    /**
     * Dispatches payment notifications in an isolated REQUIRES_NEW transaction.
     * Failures are captured and persisted without rolling back or corrupting the payment transaction.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public List<NotificationResponse> notifyPaymentEvent(Payment payment, NotificationEventType eventType) {
        List<NotificationResponse> results = new ArrayList<>();
        if (payment == null || payment.getCustomer() == null) {
            return results;
        }

        Customer customer = payment.getCustomer();
        String subject = buildSubject(eventType, payment);
        String body = buildMessage(eventType, payment);

        if (properties.isEmailEnabled()) {
            Notification emailNotif = createAndSend(payment, customer, NotificationChannel.EMAIL,
                    eventType, customer.getEmail(), subject, body);
            results.add(NotificationResponse.fromEntity(emailNotif));
        }

        if (properties.isSmsEnabled()) {
            Notification smsNotif = createAndSend(payment, customer, NotificationChannel.SMS,
                    eventType, customer.getPhoneNumber(), subject, body);
            results.add(NotificationResponse.fromEntity(smsNotif));
        }

        return results;
    }

    @Transactional
    public NotificationResponse retryNotification(UUID notificationId) {
        Notification notification = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new ResourceNotFoundException("Notification not found with ID: " + notificationId));

        if (notification.getStatus() == NotificationStatus.SENT) {
            return NotificationResponse.fromEntity(notification);
        }

        notification.setRetryCount(notification.getRetryCount() + 1);
        dispatchToProvider(notification);
        Notification saved = notificationRepository.save(notification);
        return NotificationResponse.fromEntity(saved);
    }

    @Transactional(readOnly = true)
    public Page<NotificationResponse> listNotifications(UUID customerId, Pageable pageable) {
        if (customerId != null) {
            return notificationRepository.findByCustomerIdOrderByCreatedAtDesc(customerId, pageable)
                    .map(NotificationResponse::fromEntity);
        }
        return notificationRepository.findAllByOrderByCreatedAtDesc(pageable)
                .map(NotificationResponse::fromEntity);
    }

    private Notification createAndSend(Payment payment,
                                         Customer customer,
                                         NotificationChannel channel,
                                         NotificationEventType eventType,
                                         String recipient,
                                         String subject,
                                         String message) {
        Notification notification = new Notification();
        notification.setId(UUID.randomUUID());
        notification.setPayment(payment);
        notification.setCustomer(customer);
        notification.setChannel(channel);
        notification.setEventType(eventType);
        notification.setRecipient(recipient != null ? recipient : "UNKNOWN");
        notification.setSubject(subject);
        notification.setMessage(message);
        notification.setStatus(NotificationStatus.PENDING);
        notification.setRetryCount(0);

        dispatchToProvider(notification);
        return notificationRepository.save(notification);
    }

    private void dispatchToProvider(Notification notification) {
        try {
            if (notification.getChannel() == NotificationChannel.EMAIL) {
                emailProvider.sendEmail(notification.getRecipient(), notification.getSubject(), notification.getMessage());
            } else {
                smsProvider.sendSms(notification.getRecipient(), notification.getMessage());
            }
            notification.setStatus(NotificationStatus.SENT);
            notification.setSentAt(Instant.now());
            notification.setErrorMessage(null);
        } catch (Exception ex) {
            log.warn("Notification dispatch failed ({} to {}): {}",
                    notification.getChannel(), notification.getRecipient(), ex.getMessage());
            notification.setStatus(NotificationStatus.FAILED);
            notification.setErrorMessage(ex.getMessage());
        }
    }

    private String buildSubject(NotificationEventType eventType, Payment payment) {
        return switch (eventType) {
            case PAYMENT_SUCCESS -> "FinCore Payment Successful - " + payment.getPaymentReference();
            case PAYMENT_FAILED -> "FinCore Payment Failed - " + payment.getPaymentReference();
            case PAYMENT_ON_HOLD -> "FinCore Payment Held for Review - " + payment.getPaymentReference();
            case PAYMENT_BLOCKED -> "FinCore Payment Blocked - " + payment.getPaymentReference();
        };
    }

    private String buildMessage(NotificationEventType eventType, Payment payment) {
        String amountStr = payment.getAmount().setScale(2, RoundingMode.HALF_EVEN) + " " + payment.getCurrency();
        return switch (eventType) {
            case PAYMENT_SUCCESS -> String.format("Your %s payment of %s (Ref: %s) has been processed successfully.",
                    payment.getPaymentMode(), amountStr, payment.getPaymentReference());
            case PAYMENT_FAILED -> String.format("Your %s payment of %s (Ref: %s) could not be completed. Reason: %s",
                    payment.getPaymentMode(), amountStr, payment.getPaymentReference(),
                    payment.getFailureReason() != null ? payment.getFailureReason() : "Processing error");
            case PAYMENT_ON_HOLD -> String.format("Your %s payment of %s (Ref: %s) is held for security review.",
                    payment.getPaymentMode(), amountStr, payment.getPaymentReference());
            case PAYMENT_BLOCKED -> String.format("Your %s payment of %s (Ref: %s) was blocked due to high fraud risk.",
                    payment.getPaymentMode(), amountStr, payment.getPaymentReference());
        };
    }
}

