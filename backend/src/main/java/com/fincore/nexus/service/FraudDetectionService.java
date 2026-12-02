package com.fincore.nexus.service;

import com.fincore.nexus.config.PaymentProperties;
import com.fincore.nexus.dto.response.FraudAssessmentResponse;
import com.fincore.nexus.entity.Beneficiary;
import com.fincore.nexus.entity.Customer;
import com.fincore.nexus.entity.FraudAssessment;
import com.fincore.nexus.entity.FraudRiskDecision;
import com.fincore.nexus.entity.FraudRiskLevel;
import com.fincore.nexus.entity.Payment;
import com.fincore.nexus.entity.PaymentStatus;
import com.fincore.nexus.entity.RiskLevel;
import com.fincore.nexus.exception.ResourceNotFoundException;
import com.fincore.nexus.repository.FraudAssessmentRepository;
import com.fincore.nexus.repository.PaymentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class FraudDetectionService {

    private final FraudAssessmentRepository fraudAssessmentRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentProperties paymentProperties;

    public FraudDetectionService(FraudAssessmentRepository fraudAssessmentRepository,
                                 PaymentRepository paymentRepository,
                                 PaymentProperties paymentProperties) {
        this.fraudAssessmentRepository = fraudAssessmentRepository;
        this.paymentRepository = paymentRepository;
        this.paymentProperties = paymentProperties;
    }

    @Transactional
    public FraudAssessment evaluateAndSave(Payment payment, Beneficiary beneficiary) {
        PaymentProperties.Fraud cfg = paymentProperties.getFraud();
        Customer customer = payment.getCustomer();
        BigDecimal amount = payment.getAmount();

        int score = 0;
        List<String> reasons = new ArrayList<>();
        List<String> triggeredRules = new ArrayList<>();

        // 1. Amount rules
        if (amount.compareTo(cfg.getVeryHighAmountThreshold()) >= 0) {
            score += 50;
            triggeredRules.add("VERY_HIGH_AMOUNT");
            reasons.add("Amount " + amount + " >= very high threshold " + cfg.getVeryHighAmountThreshold());
        } else if (amount.compareTo(cfg.getHighAmountThreshold()) >= 0) {
            score += 25;
            triggeredRules.add("HIGH_AMOUNT");
            reasons.add("Amount " + amount + " >= high threshold " + cfg.getHighAmountThreshold());
        }

        // 2. Velocity / short-time frequency rule
        Instant windowStart = Instant.now().minus(Duration.ofMinutes(cfg.getVelocityWindowMinutes()));
        long recentTxnCount = paymentRepository.countByCustomerIdAndCreatedAtAfter(customer.getId(), windowStart);
        if (recentTxnCount >= cfg.getVelocityMaxCount()) {
            score += 35;
            triggeredRules.add("HIGH_VELOCITY");
            reasons.add(recentTxnCount + " recent payments within " + cfg.getVelocityWindowMinutes() + " minutes");
        } else if (recentTxnCount >= 2) {
            score += 15;
            triggeredRules.add("ELEVATED_VELOCITY");
            reasons.add(recentTxnCount + " payments within short window");
        }

        // 3. New / unverified beneficiary rule
        if (beneficiary != null) {
            boolean isNewBeneficiary = beneficiary.getCreatedAt() != null
                    && Duration.between(beneficiary.getCreatedAt(), Instant.now()).toHours() < 24;
            if (!beneficiary.isVerified()) {
                score += 20;
                triggeredRules.add("UNVERIFIED_BENEFICIARY");
                reasons.add("Beneficiary is not verified");
            } else if (isNewBeneficiary && amount.compareTo(cfg.getHighAmountThreshold()) >= 0) {
                score += 20;
                triggeredRules.add("NEW_BENEFICIARY_HIGH_VALUE");
                reasons.add("High-value payment to newly added beneficiary (<24h)");
            }
        } else if (payment.getReceiverAccount() == null) {
            // External ad-hoc transfer without saved beneficiary
            score += 15;
            triggeredRules.add("UNREGISTERED_EXTERNAL_RECIPIENT");
            reasons.add("Ad-hoc external recipient without verified beneficiary");
        }

        // 4. Unusual pattern: customer risk level & spike vs historical average
        if (customer.getRiskLevel() == RiskLevel.HIGH) {
            score += 30;
            triggeredRules.add("HIGH_RISK_CUSTOMER_PROFILE");
            reasons.add("Customer risk profile is HIGH");
        } else if (customer.getRiskLevel() == RiskLevel.MEDIUM) {
            score += 10;
            triggeredRules.add("MEDIUM_RISK_CUSTOMER_PROFILE");
            reasons.add("Customer risk profile is MEDIUM");
        }

        BigDecimal avgAmount = paymentRepository.findAverageAmountByCustomerIdAndStatus(customer.getId(), PaymentStatus.SUCCESS);
        if (avgAmount != null && avgAmount.compareTo(BigDecimal.ZERO) > 0
                && amount.compareTo(avgAmount.multiply(BigDecimal.valueOf(3))) > 0) {
            score += 20;
            triggeredRules.add("AMOUNT_SPIKE_VS_AVERAGE");
            reasons.add("Payment exceeds 3x historical average (" + avgAmount + ")");
        }

        int hourUtc = ZonedDateTime.now(ZoneOffset.UTC).getHour();
        if (hourUtc >= cfg.getUnusualHourStart() && hourUtc < cfg.getUnusualHourEnd()
                && amount.compareTo(cfg.getHighAmountThreshold()) >= 0) {
            score += 10;
            triggeredRules.add("OFF_HOURS_HIGH_VALUE");
            reasons.add("Off-hours high-value transaction");
        }

        int boundedScore = Math.max(0, Math.min(100, score));

        FraudRiskLevel riskLevel;
        FraudRiskDecision decision;
        if (boundedScore <= cfg.getLowRiskMaxScore()) {
            riskLevel = FraudRiskLevel.LOW;
            decision = FraudRiskDecision.ALLOW;
            if (reasons.isEmpty()) {
                reasons.add("Transaction within normal behavioral parameters");
            }
        } else if (boundedScore <= cfg.getMediumRiskMaxScore()) {
            riskLevel = FraudRiskLevel.MEDIUM;
            decision = FraudRiskDecision.HOLD_FOR_REVIEW;
        } else {
            riskLevel = FraudRiskLevel.HIGH;
            decision = FraudRiskDecision.BLOCK;
        }

        FraudAssessment assessment = new FraudAssessment();
        assessment.setId(UUID.randomUUID());
        assessment.setPayment(payment);
        assessment.setCustomer(customer);
        assessment.setRiskScore(boundedScore);
        assessment.setRiskLevel(riskLevel);
        assessment.setDecision(decision);
        assessment.setReasons(String.join("; ", reasons));
        assessment.setEvaluatedRules(triggeredRules.isEmpty() ? "BASELINE_OK" : String.join(",", triggeredRules));

        return fraudAssessmentRepository.save(assessment);
    }

    @Transactional(readOnly = true)
    public FraudAssessmentResponse getByPaymentId(UUID paymentId) {
        FraudAssessment assessment = fraudAssessmentRepository.findByPaymentId(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Fraud assessment not found for payment ID: " + paymentId));
        return FraudAssessmentResponse.fromEntity(assessment);
    }
}

