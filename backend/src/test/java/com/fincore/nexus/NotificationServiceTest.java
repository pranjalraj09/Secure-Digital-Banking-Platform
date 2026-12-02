package com.fincore.nexus;

import com.fincore.nexus.config.NotificationProperties;
import com.fincore.nexus.dto.response.NotificationResponse;
import com.fincore.nexus.entity.Account;
import com.fincore.nexus.entity.AccountType;
import com.fincore.nexus.entity.Customer;
import com.fincore.nexus.entity.Notification;
import com.fincore.nexus.entity.NotificationChannel;
import com.fincore.nexus.entity.NotificationEventType;
import com.fincore.nexus.entity.NotificationStatus;
import com.fincore.nexus.entity.Payment;
import com.fincore.nexus.entity.PaymentMode;
import com.fincore.nexus.repository.NotificationRepository;
import com.fincore.nexus.service.EmailNotificationProvider;
import com.fincore.nexus.service.NotificationService;
import com.fincore.nexus.service.SmsNotificationProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock
    private NotificationRepository notificationRepository;
    @Mock
    private EmailNotificationProvider emailProvider;
    @Mock
    private SmsNotificationProvider smsProvider;

    private NotificationService notificationService;
    private Payment payment;

    @BeforeEach
    void setUp() {
        NotificationProperties props = new NotificationProperties();
        props.setEmailEnabled(true);
        props.setSmsEnabled(true);
        notificationService = new NotificationService(notificationRepository, emailProvider, smsProvider, props);

        Customer customer = new Customer(UUID.randomUUID(), "John", "Doe", "john@bank.com", "+1-555-9000",
                null, null, null, null, null, "USA");
        Account account = new Account(UUID.randomUUID(), "1111-2222-3333", customer, AccountType.SAVINGS, "USD", BigDecimal.TEN);

        payment = new Payment();
        payment.setId(UUID.randomUUID());
        payment.setPaymentReference("PAY-NOTIF-1");
        payment.setCustomer(customer);
        payment.setSenderAccount(account);
        payment.setPaymentMode(PaymentMode.IMPS);
        payment.setAmount(BigDecimal.valueOf(250.00));
        payment.setCurrency("USD");
    }

    @Test
    @DisplayName("Should persist FAILED notification on provider failure without throwing, and succeed on retry")
    void testNotificationFailureAndRetry() {
        doThrow(new RuntimeException("SMTP timeout")).when(emailProvider).sendEmail(any(), any(), any());
        doNothing().when(smsProvider).sendSms(any(), any());
        when(notificationRepository.save(any(Notification.class))).thenAnswer(i -> i.getArgument(0));

        List<NotificationResponse> responses = notificationService.notifyPaymentEvent(
                payment, NotificationEventType.PAYMENT_SUCCESS);

        assertThat(responses).hasSize(2);
        NotificationResponse emailResp = responses.stream()
                .filter(r -> r.channel() == NotificationChannel.EMAIL)
                .findFirst().orElseThrow();
        NotificationResponse smsResp = responses.stream()
                .filter(r -> r.channel() == NotificationChannel.SMS)
                .findFirst().orElseThrow();

        assertThat(emailResp.status()).isEqualTo(NotificationStatus.FAILED);
        assertThat(emailResp.errorMessage()).contains("SMTP timeout");
        assertThat(smsResp.status()).isEqualTo(NotificationStatus.SENT);

        // Retry failed email notification
        Notification failedEntity = new Notification();
        failedEntity.setId(emailResp.id());
        failedEntity.setPayment(payment);
        failedEntity.setCustomer(payment.getCustomer());
        failedEntity.setChannel(NotificationChannel.EMAIL);
        failedEntity.setEventType(NotificationEventType.PAYMENT_SUCCESS);
        failedEntity.setRecipient("john@bank.com");
        failedEntity.setSubject("Retry");
        failedEntity.setMessage("Payment successful");
        failedEntity.setStatus(NotificationStatus.FAILED);
        failedEntity.setRetryCount(0);

        when(notificationRepository.findById(failedEntity.getId())).thenReturn(Optional.of(failedEntity));
        doNothing().when(emailProvider).sendEmail(any(), any(), any());

        NotificationResponse retried = notificationService.retryNotification(failedEntity.getId());
        assertThat(retried.status()).isEqualTo(NotificationStatus.SENT);
        assertThat(retried.retryCount()).isEqualTo(1);
        assertThat(retried.errorMessage()).isNull();
    }
}

