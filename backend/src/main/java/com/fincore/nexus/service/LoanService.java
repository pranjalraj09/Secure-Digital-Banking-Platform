package com.fincore.nexus.service;

import com.fincore.nexus.config.LoanProperties;
import com.fincore.nexus.dto.request.LoanApplicationRequest;
import com.fincore.nexus.dto.request.LoanDecisionRequest;
import com.fincore.nexus.dto.response.CreditAssessmentResponse;
import com.fincore.nexus.dto.response.LoanApplicationResponse;
import com.fincore.nexus.entity.Account;
import com.fincore.nexus.entity.AccountStatus;
import com.fincore.nexus.entity.CreditAssessment;
import com.fincore.nexus.entity.Customer;
import com.fincore.nexus.entity.LoanApplication;
import com.fincore.nexus.entity.LoanStatus;
import com.fincore.nexus.exception.InvalidAmountException;
import com.fincore.nexus.exception.InvalidLoanStateException;
import com.fincore.nexus.exception.LoanEligibilityException;
import com.fincore.nexus.exception.ResourceNotFoundException;
import com.fincore.nexus.repository.AccountRepository;
import com.fincore.nexus.repository.CreditAssessmentRepository;
import com.fincore.nexus.repository.CustomerRepository;
import com.fincore.nexus.repository.LoanApplicationRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class LoanService {

    private final LoanApplicationRepository loanApplicationRepository;
    private final CustomerRepository customerRepository;
    private final AccountRepository accountRepository;
    private final CreditAssessmentRepository creditAssessmentRepository;
    private final CreditAssessmentService creditAssessmentService;
    private final LoanProperties loanProperties;
    private final AuditService auditService;
    private final SecureRandom secureRandom = new SecureRandom();

    public LoanService(LoanApplicationRepository loanApplicationRepository,
                       CustomerRepository customerRepository,
                       AccountRepository accountRepository,
                       CreditAssessmentRepository creditAssessmentRepository,
                       CreditAssessmentService creditAssessmentService,
                       LoanProperties loanProperties,
                       AuditService auditService) {
        this.loanApplicationRepository = loanApplicationRepository;
        this.customerRepository = customerRepository;
        this.accountRepository = accountRepository;
        this.creditAssessmentRepository = creditAssessmentRepository;
        this.creditAssessmentService = creditAssessmentService;
        this.loanProperties = loanProperties;
        this.auditService = auditService;
    }

    @Transactional
    public LoanApplicationResponse applyForLoan(LoanApplicationRequest req, String actor, String ip) {
        Customer customer = customerRepository.findById(req.customerId())
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found with ID: " + req.customerId()));

        Account account = accountRepository.findById(req.disbursementAccountId())
                .orElseThrow(() -> new ResourceNotFoundException("Disbursement account not found with ID: " + req.disbursementAccountId()));

        if (!account.getCustomer().getId().equals(customer.getId())) {
            throw new IllegalArgumentException("Disbursement account does not belong to the specified customer");
        }
        if (account.getStatus() != AccountStatus.ACTIVE) {
            throw new InvalidLoanStateException("Disbursement account must be ACTIVE, current status: " + account.getStatus());
        }

        if (req.principalAmount().compareTo(loanProperties.getCredit().getMinAmount()) < 0
                || req.principalAmount().compareTo(loanProperties.getCredit().getMaxAmount()) > 0) {
            throw new InvalidAmountException(String.format("Loan principal must be between %s and %s",
                    loanProperties.getCredit().getMinAmount(), loanProperties.getCredit().getMaxAmount()));
        }

        if (req.tenureMonths() < loanProperties.getCredit().getMinTenureMonths()
                || req.tenureMonths() > loanProperties.getCredit().getMaxTenureMonths()) {
            throw new IllegalArgumentException(String.format("Loan tenure must be between %d and %d months",
                    loanProperties.getCredit().getMinTenureMonths(), loanProperties.getCredit().getMaxTenureMonths()));
        }

        BigDecimal interestRate = req.annualInterestRate() != null
                ? req.annualInterestRate()
                : loanProperties.getCredit().getBaseInterestRate();

        LoanApplication loan = new LoanApplication();
        loan.setId(UUID.randomUUID());
        loan.setApplicationNumber(generateUniqueApplicationNumber());
        loan.setCustomer(customer);
        loan.setDisbursementAccount(account);
        loan.setLoanType(req.loanType());
        loan.setPrincipalAmount(req.principalAmount());
        loan.setAnnualInterestRate(interestRate);
        loan.setTenureMonths(req.tenureMonths());
        loan.setMonthlyIncome(req.monthlyIncome());
        loan.setPurpose(req.purpose());
        loan.setStatus(LoanStatus.APPLIED);
        loan.setOutstandingBalance(BigDecimal.ZERO);

        LoanApplication saved = loanApplicationRepository.save(loan);

        auditService.logAction(actor, "LOAN_APPLY", "LOAN", saved.getId().toString(), "SUCCESS", ip,
                String.format("Applied loan %s for %s (%s months @ %s%%)",
                        saved.getApplicationNumber(), saved.getPrincipalAmount(), saved.getTenureMonths(), saved.getAnnualInterestRate()));

        return LoanApplicationResponse.fromEntity(saved);
    }

    @Transactional(readOnly = true)
    public LoanApplicationResponse getLoanById(UUID loanId) {
        LoanApplication loan = loanApplicationRepository.findById(loanId)
                .orElseThrow(() -> new ResourceNotFoundException("Loan application not found with ID: " + loanId));
        return LoanApplicationResponse.fromEntity(loan);
    }

    @Transactional(readOnly = true)
    public List<LoanApplicationResponse> getLoansByCustomerId(UUID customerId) {
        if (!customerRepository.existsById(customerId)) {
            throw new ResourceNotFoundException("Customer not found with ID: " + customerId);
        }
        return loanApplicationRepository.findByCustomerIdOrderByCreatedAtDesc(customerId)
                .stream()
                .map(LoanApplicationResponse::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public Page<LoanApplicationResponse> listLoans(Pageable pageable) {
        return loanApplicationRepository.findAllByOrderByCreatedAtDesc(pageable)
                .map(LoanApplicationResponse::fromEntity);
    }

    @Transactional
    public LoanApplicationResponse approveLoan(UUID loanId, LoanDecisionRequest req, String actor, String ip) {
        LoanApplication loan = loanApplicationRepository.findByIdWithLock(loanId)
                .orElseThrow(() -> new ResourceNotFoundException("Loan application not found with ID: " + loanId));

        if (loan.getStatus() != LoanStatus.APPLIED && loan.getStatus() != LoanStatus.UNDER_REVIEW) {
            throw new InvalidLoanStateException("Only APPLIED or UNDER_REVIEW loans can be approved. Current status: " + loan.getStatus());
        }

        CreditAssessment assessment = creditAssessmentRepository.findByLoanApplicationId(loanId).orElse(null);
        if (assessment == null) {
            CreditAssessmentResponse assessed = creditAssessmentService.assessLoan(loanId, actor, ip);
            assessment = creditAssessmentRepository.findByLoanApplicationId(loanId)
                    .orElseThrow(() -> new IllegalStateException("Assessment missing after evaluation"));
            if (!assessed.eligible()) {
                throw new LoanEligibilityException("Loan cannot be approved: " + assessed.reason());
            }
        } else if (!assessment.isEligible()) {
            throw new LoanEligibilityException("Loan failed credit assessment and cannot be approved: " + assessment.getReason());
        }

        loan.setStatus(LoanStatus.APPROVED);
        loan.setDecidedBy(actor != null ? actor : "SYSTEM");
        loan.setDecidedAt(Instant.now());
        loan.setDecisionReason(req != null && req.reason() != null && !req.reason().isBlank()
                ? req.reason().trim()
                : "Approved based on credit assessment score " + assessment.getCreditScore());

        LoanApplication saved = loanApplicationRepository.save(loan);

        auditService.logAction(actor, "LOAN_APPROVE", "LOAN", loanId.toString(), "SUCCESS", ip,
                saved.getDecisionReason());

        return LoanApplicationResponse.fromEntity(saved);
    }

    @Transactional
    public LoanApplicationResponse rejectLoan(UUID loanId, LoanDecisionRequest req, String actor, String ip) {
        LoanApplication loan = loanApplicationRepository.findByIdWithLock(loanId)
                .orElseThrow(() -> new ResourceNotFoundException("Loan application not found with ID: " + loanId));

        if (loan.getStatus() != LoanStatus.APPLIED && loan.getStatus() != LoanStatus.UNDER_REVIEW) {
            throw new InvalidLoanStateException("Only APPLIED or UNDER_REVIEW loans can be rejected. Current status: " + loan.getStatus());
        }

        loan.setStatus(LoanStatus.REJECTED);
        loan.setDecidedBy(actor != null ? actor : "SYSTEM");
        loan.setDecidedAt(Instant.now());
        loan.setDecisionReason(req != null && req.reason() != null && !req.reason().isBlank()
                ? req.reason().trim()
                : "Loan application rejected during underwriting review");

        LoanApplication saved = loanApplicationRepository.save(loan);

        auditService.logAction(actor, "LOAN_REJECT", "LOAN", loanId.toString(), "SUCCESS", ip,
                saved.getDecisionReason());

        return LoanApplicationResponse.fromEntity(saved);
    }

    private String generateUniqueApplicationNumber() {
        for (int i = 0; i < 10; i++) {
            String candidate = "LN-" + System.currentTimeMillis() + "-" + (1000 + secureRandom.nextInt(9000));
            if (!loanApplicationRepository.existsByApplicationNumber(candidate)) {
                return candidate;
            }
        }
        return "LN-" + UUID.randomUUID().toString().substring(0, 12).toUpperCase();
    }
}

