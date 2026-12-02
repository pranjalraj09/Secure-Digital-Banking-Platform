package com.fincore.nexus.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.math.BigDecimal;

@Configuration
@ConfigurationProperties(prefix = "banking.loan")
public class LoanProperties {

    private Credit credit = new Credit();
    private Disbursement disbursement = new Disbursement();
    private Npa npa = new Npa();

    public static class Credit {
        private int minEligibleScore = 650;
        private int highScoreThreshold = 750;
        private BigDecimal baseInterestRate = new BigDecimal("12.50");
        private BigDecimal minAmount = new BigDecimal("1000.00");
        private BigDecimal maxAmount = new BigDecimal("5000000.00");
        private int minTenureMonths = 3;
        private int maxTenureMonths = 360;

        public int getMinEligibleScore() {
            return minEligibleScore;
        }

        public void setMinEligibleScore(int minEligibleScore) {
            this.minEligibleScore = minEligibleScore;
        }

        public int getHighScoreThreshold() {
            return highScoreThreshold;
        }

        public void setHighScoreThreshold(int highScoreThreshold) {
            this.highScoreThreshold = highScoreThreshold;
        }

        public BigDecimal getBaseInterestRate() {
            return baseInterestRate;
        }

        public void setBaseInterestRate(BigDecimal baseInterestRate) {
            this.baseInterestRate = baseInterestRate;
        }

        public BigDecimal getMinAmount() {
            return minAmount;
        }

        public void setMinAmount(BigDecimal minAmount) {
            this.minAmount = minAmount;
        }

        public BigDecimal getMaxAmount() {
            return maxAmount;
        }

        public void setMaxAmount(BigDecimal maxAmount) {
            this.maxAmount = maxAmount;
        }

        public int getMinTenureMonths() {
            return minTenureMonths;
        }

        public void setMinTenureMonths(int minTenureMonths) {
            this.minTenureMonths = minTenureMonths;
        }

        public int getMaxTenureMonths() {
            return maxTenureMonths;
        }

        public void setMaxTenureMonths(int maxTenureMonths) {
            this.maxTenureMonths = maxTenureMonths;
        }
    }

    public static class Disbursement {
        private String fundingAccountNumber = "";
        private boolean requireFundingAccount = false;

        public String getFundingAccountNumber() {
            return fundingAccountNumber;
        }

        public void setFundingAccountNumber(String fundingAccountNumber) {
            this.fundingAccountNumber = fundingAccountNumber;
        }

        public boolean isRequireFundingAccount() {
            return requireFundingAccount;
        }

        public void setRequireFundingAccount(boolean requireFundingAccount) {
            this.requireFundingAccount = requireFundingAccount;
        }
    }

    public static class Npa {
        private int overdueDaysThreshold = 90;

        public int getOverdueDaysThreshold() {
            return overdueDaysThreshold;
        }

        public void setOverdueDaysThreshold(int overdueDaysThreshold) {
            this.overdueDaysThreshold = overdueDaysThreshold;
        }
    }

    public Credit getCredit() {
        return credit;
    }

    public void setCredit(Credit credit) {
        this.credit = credit;
    }

    public Disbursement getDisbursement() {
        return disbursement;
    }

    public void setDisbursement(Disbursement disbursement) {
        this.disbursement = disbursement;
    }

    public Npa getNpa() {
        return npa;
    }

    public void setNpa(Npa npa) {
        this.npa = npa;
    }
}

