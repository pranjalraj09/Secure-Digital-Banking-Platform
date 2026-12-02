package com.fincore.nexus;

import com.fincore.nexus.config.PaymentProperties;
import com.fincore.nexus.entity.Account;
import com.fincore.nexus.entity.AccountType;
import com.fincore.nexus.entity.Beneficiary;
import com.fincore.nexus.entity.Customer;
import com.fincore.nexus.entity.FraudAssessment;
import com.fincore.nexus.entity.FraudRiskDecision;
import com.fincore.nexus.entity.FraudRiskLevel;
import com.fincore.nexus.entity.Payment;
import com.fincore.nexus.entity.PaymentMode;
import com.fincore.nexus.entity.PaymentStatus;
import com.fincore.nexus.entity.RiskLevel;
import com.fincore.nexus.repository.FraudAssessmentRepository;
import com.fincore.nexus.repository.PaymentRepository;
import com.fincore.nexus.service.FraudDetectionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FraudDetectionServiceTest {

    @Mock
    private FraudAssessmentRepository fraudAssessmentRepository;
    @Mock
    private PaymentRepository paymentRepository;

    private FraudDetectionService fraudDetectionService;
    private Customer customer;
    private Account senderAccount;

    @BeforeEach
    void setUp() {
        PaymentProperties props = new PaymentProperties();
        fraudDetectionService = new FraudDetectionService(fraudAssessmentRepository, paymentRepository, props);

        customer = new Customer(UUID.randomUUID(), "Test", "User", "test@bank.com", "+1-555-1111",
                null, null, null, null, null, "USA");
        customer.setRiskLevel(RiskLevel.LOW);
        senderAccount = new Account(UUID.randomUUID(), "1111-2222-3333", customer, AccountType.CHECKING, "USD",
                BigDecimal.valueOf(100000));
    }

    @Test
    @DisplayName("LOW RISK: Should allow normal payment to verified beneficiary")
    void testLowRiskAllow() {
        Beneficiary ben = new Beneficiary();
        ben.setVerified(true);
        ben.setCreatedAt(Instant.now().minus(10, ChronoUnit.DAYS));

        Payment payment = buildPayment(BigDecimal.valueOf(500.00), senderAccount);

        when(paymentRepository.countByCustomerIdAndCreatedAtAfter(eq(customer.getId()), any())).thenReturn(0L);
        when(paymentRepository.findAverageAmountByCustomerIdAndStatus(customer.getId(), PaymentStatus.SUCCESS))
                .thenReturn(BigDecimal.valueOf(400.00));
        when(fraudAssessmentRepository.save(any(FraudAssessment.class))).thenAnswer(i -> i.getArgument(0));

        FraudAssessment assessment = fraudDetectionService.evaluateAndSave(payment, ben);

        assertThat(assessment.getRiskLevel()).isEqualTo(FraudRiskLevel.LOW);
        assertThat(assessment.getDecision()).isEqualTo(FraudRiskDecision.ALLOW);
        assertThat(assessment.getRiskScore()).isBetween(0, 39);
    }

    @Test
    @DisplayName("MEDIUM RISK: Should hold payment for review when score falls in medium threshold")
    void testMediumRiskHoldForReview() {
        Beneficiary ben = new Beneficiary();
        ben.setVerified(false); // +20
        ben.setCreatedAt(Instant.now());

        // highAmount >= 10000 (+25) + unverified beneficiary (+20) = 45 => MEDIUM / HOLD_FOR_REVIEW
        Payment payment = buildPayment(BigDecimal.valueOf(15000.00), null);

        when(paymentRepository.countByCustomerIdAndCreatedAtAfter(eq(customer.getId()), any())).thenReturn(0L);
        when(paymentRepository.findAverageAmountByCustomerIdAndStatus(customer.getId(), PaymentStatus.SUCCESS))
                .thenReturn(BigDecimal.valueOf(12000.00));
        when(fraudAssessmentRepository.save(any(FraudAssessment.class))).thenAnswer(i -> i.getArgument(0));

        FraudAssessment assessment = fraudDetectionService.evaluateAndSave(payment, ben);

        assertThat(assessment.getRiskLevel()).isEqualTo(FraudRiskLevel.MEDIUM);
        assertThat(assessment.getDecision()).isEqualTo(FraudRiskDecision.HOLD_FOR_REVIEW);
        assertThat(assessment.getRiskScore()).isBetween(40, 74);
    }

    @Test
    @DisplayName("HIGH RISK: Should block payment with high amount, high velocity, and high risk customer")
    void testHighRiskBlock() {
        customer.setRiskLevel(RiskLevel.HIGH); // +30
        Payment payment = buildPayment(BigDecimal.valueOf(60000.00), null); // +50 very high amount, +15 unregistered external

        when(paymentRepository.countByCustomerIdAndCreatedAtAfter(eq(customer.getId()), any())).thenReturn(4L); // +35 high velocity
        when(paymentRepository.findAverageAmountByCustomerIdAndStatus(customer.getId(), PaymentStatus.SUCCESS))
                .thenReturn(BigDecimal.valueOf(1000.00)); // +20 spike
        when(fraudAssessmentRepository.save(any(FraudAssessment.class))).thenAnswer(i -> i.getArgument(0));

        FraudAssessment assessment = fraudDetectionService.evaluateAndSave(payment, null);

        assertThat(assessment.getRiskLevel()).isEqualTo(FraudRiskLevel.HIGH);
        assertThat(assessment.getDecision()).isEqualTo(FraudRiskDecision.BLOCK);
        assertThat(assessment.getRiskScore()).isBetween(75, 100);
    }

    private Payment buildPayment(BigDecimal amount, Account receiver) {
        Payment p = new Payment();
        p.setId(UUID.randomUUID());
        p.setCustomer(customer);
        p.setSenderAccount(senderAccount);
        p.setReceiverAccount(receiver);
        p.setPaymentMode(PaymentMode.IMPS);
        p.setAmount(amount);
        p.setCurrency("USD");
        return p;
    }
}

