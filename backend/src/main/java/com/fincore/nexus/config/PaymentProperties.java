package com.fincore.nexus.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.math.BigDecimal;

@Configuration
@ConfigurationProperties(prefix = "banking.payment")
public class PaymentProperties {

    private Fraud fraud = new Fraud();

    public static class Fraud {
        private int lowRiskMaxScore = 39;
        private int mediumRiskMaxScore = 74;
        private BigDecimal highAmountThreshold = new BigDecimal("10000.00");
        private BigDecimal veryHighAmountThreshold = new BigDecimal("50000.00");
        private int velocityWindowMinutes = 10;
        private int velocityMaxCount = 3;
        private int unusualHourStart = 0;
        private int unusualHourEnd = 5;

        public int getLowRiskMaxScore() {
            return lowRiskMaxScore;
        }

        public void setLowRiskMaxScore(int lowRiskMaxScore) {
            this.lowRiskMaxScore = lowRiskMaxScore;
        }

        public int getMediumRiskMaxScore() {
            return mediumRiskMaxScore;
        }

        public void setMediumRiskMaxScore(int mediumRiskMaxScore) {
            this.mediumRiskMaxScore = mediumRiskMaxScore;
        }

        public BigDecimal getHighAmountThreshold() {
            return highAmountThreshold;
        }

        public void setHighAmountThreshold(BigDecimal highAmountThreshold) {
            this.highAmountThreshold = highAmountThreshold;
        }

        public BigDecimal getVeryHighAmountThreshold() {
            return veryHighAmountThreshold;
        }

        public void setVeryHighAmountThreshold(BigDecimal veryHighAmountThreshold) {
            this.veryHighAmountThreshold = veryHighAmountThreshold;
        }

        public int getVelocityWindowMinutes() {
            return velocityWindowMinutes;
        }

        public void setVelocityWindowMinutes(int velocityWindowMinutes) {
            this.velocityWindowMinutes = velocityWindowMinutes;
        }

        public int getVelocityMaxCount() {
            return velocityMaxCount;
        }

        public void setVelocityMaxCount(int velocityMaxCount) {
            this.velocityMaxCount = velocityMaxCount;
        }

        public int getUnusualHourStart() {
            return unusualHourStart;
        }

        public void setUnusualHourStart(int unusualHourStart) {
            this.unusualHourStart = unusualHourStart;
        }

        public int getUnusualHourEnd() {
            return unusualHourEnd;
        }

        public void setUnusualHourEnd(int unusualHourEnd) {
            this.unusualHourEnd = unusualHourEnd;
        }
    }

    public Fraud getFraud() {
        return fraud;
    }

    public void setFraud(Fraud fraud) {
        this.fraud = fraud;
    }
}

