package com.fincore.nexus.service;

import com.fincore.nexus.config.LoanProperties;
import com.fincore.nexus.dto.response.CreditAssessmentResponse;
import com.fincore.nexus.entity.Account;
import com.fincore.nexus.entity.AccountStatus;
import com.fincore.nexus.entity.CreditAssessment;
import com.fincore.nexus.entity.CreditAssessmentResult;
import com.fincore.nexus.entity.Customer;
import com.fincore.nexus.entity.KycStatus;
import com.fincore.nexus.entity.LoanApplication;
import com.fincore.nexus.entity.LoanStatus;
import com.fincore.nexus.entity.RiskLevel;
import com.fincore.nexus.exception.InvalidLoanStateException;
import com.fincore.nexus.exception.ResourceNotFoundException;
import com.fincore.nexus.repository.AccountRepository;
import com.fincore.nexus.repository.CreditAssessmentRepository;
import com.fincore.nexus.repository.LoanApplicationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class CreditAssessmentService {

    private final LoanApplicationRepository loanApplicationRepository;
    private final CreditAssessmentRepository creditAssessmentRepository;
    private final AccountRepository accountRepository;
    private final EmiCalculationService emiCalculationService;
    private final LoanProperties loanProperties;
    private final AuditService auditService;

    public CreditAssessmentService(LoanApplicationRepository loanApplicationRepository,
                                   CreditAssessmentRepository creditAssessmentRepository,
                                   AccountRepository accountRepository,
                                   EmiCalculationService emiCalculationService,
                                   LoanProperties loanProperties,
                                   AuditService auditService) {
        this.loanApplicationRepository = loanApplicationRepository;
        this.creditAssessmentRepository = creditAssessmentRepository;
        this.accountRepository = accountRepository;
        this.emiCalculationService = emiCalculationService;
        this.loanProperties = loanProperties;
        this.auditService = auditService;
    }

    @Transactional
    public CreditAssessmentResponse assessLoan(UUID loanId, String actor, String ip) {
        LoanApplication loan = loanApplicationRepository.findById(loanId)
                .orElseThrow(() -> new ResourceNotFoundException("Loan application not found with ID: " + loanId));

        if (loan.getStatus() == LoanStatus.DISBURSED || loan.getStatus() == LoanStatus.CLOSED
                || loan.getStatus() == LoanStatus.REJECTED) {
            throw new InvalidLoanStateException("Cannot assess loan in status: " + loan.getStatus());
        }

        // Return existing assessment if already assessed and approved/under review unless re-assessing in APPLIED/UNDER_REVIEW
        Customer customer = loan.getCustomer();
        int threshold = loanProperties.getCredit().getMinEligibleScore();

        BigDecimal estimatedEmi = emiCalculationService.calculateMonthlyEmi(
                loan.getPrincipalAmount(), loan.getAnnualInterestRate(), loan.getTenureMonths());

        BigDecimal dti = loan.getMonthlyIncome().compareTo(BigDecimal.ZERO) > 0
                ? estimatedEmi.divide(loan.getMonthlyIncome(), 4, RoundingMode.HALF_UP)
                : BigDecimal.ONE;

        int score = computeSimulatedCreditScore(customer, loan, dti);
        List<String> reasons = new ArrayList<>();
        boolean eligible = true;

        if (customer.getKycStatus() == KycStatus.REJECTED) {
            eligible = false;
            reasons.add("Customer KYC status is REJECTED");
        }
        if (dti.compareTo(new BigDecimal("0.6500")) > 0) {
            eligible = false;
            reasons.add(String.format("Debt-to-income ratio %.2f%% exceeds maximum 65.00%%",
                    dti.multiply(BigDecimal.valueOf(100))));
        }
        if (score < threshold) {
            eligible = false;
            reasons.add(String.format("Credit score %d is below minimum required threshold %d", score, threshold));
        }

        if (eligible) {
            reasons.add(String.format("Credit score %d meets threshold %d; DTI %.2f%% within acceptable limit; customer risk level %s",
                    score, threshold, dti.multiply(BigDecimal.valueOf(100)), customer.getRiskLevel()));
        }

        CreditAssessmentResult result = eligible ? CreditAssessmentResult.ELIGIBLE : CreditAssessmentResult.INELIGIBLE;
        String combinedReason = String.join("; ", reasons);

        CreditAssessment assessment = creditAssessmentRepository.findByLoanApplicationId(loanId)
                .orElseGet(CreditAssessment::new);
        if (assessment.getId() == null) {
            assessment.setId(UUID.randomUUID());
        }
        assessment.setLoanApplication(loan);
        assessment.setCustomer(customer);
        assessment.setCreditScore(score);
        assessment.setApprovalThreshold(threshold);
        assessment.setDebtToIncomeRatio(dti);
        assessment.setEligible(eligible);
        assessment.setAssessmentResult(result);
        assessment.setReason(combinedReason);
        assessment.setAssessedBy(actor != null ? actor : "SYSTEM");

        CreditAssessment saved = creditAssessmentRepository.save(assessment);

        if (loan.getStatus() == LoanStatus.APPLIED) {
            loan.setStatus(LoanStatus.UNDER_REVIEW);
            loanApplicationRepository.save(loan);
        }

        auditService.logAction(actor, "LOAN_CREDIT_ASSESSMENT", "LOAN", loanId.toString(),
                eligible ? "SUCCESS" : "FAILURE", ip,
                String.format("Score=%d, Threshold=%d, Result=%s", score, threshold, result));

        return CreditAssessmentResponse.fromEntity(saved);
    }

    protected int computeSimulatedCreditScore(Customer customer, LoanApplication loan, BigDecimal dti) {
        int score = 620;

        // KYC contribution
        if (customer.getKycStatus() == KycStatus.VERIFIED) {
            score += 65;
        } else if (customer.getKycStatus() == KycStatus.REJECTED) {
            score -= 180;
        }

        // Risk level contribution
        if (customer.getRiskLevel() == RiskLevel.LOW) {
            score += 60;
        } else if (customer.getRiskLevel() == RiskLevel.HIGH) {
            score -= 140;
        }

        // Debt-to-Income contribution
        if (dti.compareTo(new BigDecimal("0.3000")) <= 0) {
            score += 80;
        } else if (dti.compareTo(new BigDecimal("0.4500")) <= 0) {
            score += 40;
        } else if (dti.compareTo(new BigDecimal("0.6000")) <= 0) {
            score -= 20;
        } else {
            score -= 110;
        }

        // Existing active account balance strength
        List<Account> accounts = accountRepository.findByCustomerId(customer.getId());
        BigDecimal totalBalance = accounts.stream()
                .filter(a -> a.getStatus() == AccountStatus.ACTIVE)
                .map(Account::getBalance)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        if (totalBalance.compareTo(new BigDecimal("10000")) >= 0) {
            score += 40;
        } else if (totalBalance.compareTo(new BigDecimal("1000")) >= 0) {
            score += 20;
        }

        // Small deterministic variation based on customer ID hash (0..35) so repeated assessments are consistent
        int deterministicOffset = Math.abs(customer.getId().hashCode() % 36);
        score += deterministicOffset;

        return Math.max(300, Math.min(900, score));
    }
}

