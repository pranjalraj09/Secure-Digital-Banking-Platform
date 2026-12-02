package com.fincore.nexus;

import com.fincore.nexus.config.LoanProperties;
import com.fincore.nexus.dto.request.LoanApplicationRequest;
import com.fincore.nexus.dto.request.LoanDecisionRequest;
import com.fincore.nexus.dto.response.CreditAssessmentResponse;
import com.fincore.nexus.dto.response.LoanApplicationResponse;
import com.fincore.nexus.entity.Account;
import com.fincore.nexus.entity.AccountStatus;
import com.fincore.nexus.entity.AccountType;
import com.fincore.nexus.entity.CreditAssessment;
import com.fincore.nexus.entity.CreditAssessmentResult;
import com.fincore.nexus.entity.Customer;
import com.fincore.nexus.entity.LoanApplication;
import com.fincore.nexus.entity.LoanStatus;
import com.fincore.nexus.entity.LoanType;
import com.fincore.nexus.exception.InvalidLoanStateException;
import com.fincore.nexus.exception.LoanEligibilityException;
import com.fincore.nexus.repository.AccountRepository;
import com.fincore.nexus.repository.CreditAssessmentRepository;
import com.fincore.nexus.repository.CustomerRepository;
import com.fincore.nexus.repository.LoanApplicationRepository;
import com.fincore.nexus.service.AuditService;
import com.fincore.nexus.service.CreditAssessmentService;
import com.fincore.nexus.service.LoanService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LoanServiceTest {

    @Mock
    private LoanApplicationRepository loanApplicationRepository;
    @Mock
    private CustomerRepository customerRepository;
    @Mock
    private AccountRepository accountRepository;
    @Mock
    private CreditAssessmentRepository creditAssessmentRepository;
    @Mock
    private CreditAssessmentService creditAssessmentService;
    @Mock
    private AuditService auditService;

    private LoanProperties loanProperties;
    private LoanService loanService;

    private Customer customer;
    private Account account;

    @BeforeEach
    void setUp() {
        loanProperties = new LoanProperties();
        loanService = new LoanService(loanApplicationRepository, customerRepository, accountRepository,
                creditAssessmentRepository, creditAssessmentService, loanProperties, auditService);

        customer = new Customer(UUID.randomUUID(), "Jane", "Doe", "jane@fincore.bank", "+1-555-2000",
                null, null, null, null, null, "USA");
        account = new Account(UUID.randomUUID(), "1000-2000-3000", customer, AccountType.SAVINGS, "USD",
                BigDecimal.valueOf(5000.00));
        account.setStatus(AccountStatus.ACTIVE);
    }

    @Test
    @DisplayName("Should create loan application in APPLIED status")
    void testApplyForLoanSuccess() {
        LoanApplicationRequest req = new LoanApplicationRequest(
                customer.getId(), account.getId(), LoanType.PERSONAL,
                BigDecimal.valueOf(25000.00), BigDecimal.valueOf(10.50), 24,
                BigDecimal.valueOf(6000.00), "Home renovation");

        when(customerRepository.findById(customer.getId())).thenReturn(Optional.of(customer));
        when(accountRepository.findById(account.getId())).thenReturn(Optional.of(account));
        when(loanApplicationRepository.existsByApplicationNumber(any())).thenReturn(false);
        when(loanApplicationRepository.save(any(LoanApplication.class))).thenAnswer(i -> i.getArgument(0));

        LoanApplicationResponse resp = loanService.applyForLoan(req, "jane@fincore.bank", "127.0.0.1");

        assertThat(resp).isNotNull();
        assertThat(resp.status()).isEqualTo(LoanStatus.APPLIED);
        assertThat(resp.applicationNumber()).startsWith("LN-");
        assertThat(resp.principalAmount()).isEqualByComparingTo("25000.00");
        assertThat(resp.tenureMonths()).isEqualTo(24);
        verify(auditService).logAction(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("Should approve eligible loan application")
    void testApproveLoanSuccess() {
        UUID loanId = UUID.randomUUID();
        LoanApplication loan = buildLoan(loanId, LoanStatus.UNDER_REVIEW);

        CreditAssessment assessment = new CreditAssessment();
        assessment.setId(UUID.randomUUID());
        assessment.setLoanApplication(loan);
        assessment.setCustomer(customer);
        assessment.setCreditScore(760);
        assessment.setApprovalThreshold(650);
        assessment.setEligible(true);
        assessment.setAssessmentResult(CreditAssessmentResult.ELIGIBLE);
        assessment.setReason("Meets credit score threshold");

        when(loanApplicationRepository.findByIdWithLock(loanId)).thenReturn(Optional.of(loan));
        when(creditAssessmentRepository.findByLoanApplicationId(loanId)).thenReturn(Optional.of(assessment));
        when(loanApplicationRepository.save(any(LoanApplication.class))).thenAnswer(i -> i.getArgument(0));

        LoanApplicationResponse resp = loanService.approveLoan(loanId, new LoanDecisionRequest("Approved by underwriter"), "teller@fincore.bank", "127.0.0.1");

        assertThat(resp.status()).isEqualTo(LoanStatus.APPROVED);
        assertThat(resp.decidedBy()).isEqualTo("teller@fincore.bank");
    }

    @Test
    @DisplayName("Should prevent approving ineligible loan")
    void testApproveIneligibleLoanRejected() {
        UUID loanId = UUID.randomUUID();
        LoanApplication loan = buildLoan(loanId, LoanStatus.UNDER_REVIEW);

        CreditAssessment assessment = new CreditAssessment();
        assessment.setEligible(false);
        assessment.setCreditScore(520);
        assessment.setReason("Credit score below threshold");

        when(loanApplicationRepository.findByIdWithLock(loanId)).thenReturn(Optional.of(loan));
        when(creditAssessmentRepository.findByLoanApplicationId(loanId)).thenReturn(Optional.of(assessment));

        assertThatThrownBy(() -> loanService.approveLoan(loanId, null, "teller", "127.0.0.1"))
                .isInstanceOf(LoanEligibilityException.class);
    }

    @Test
    @DisplayName("Should reject loan application and block re-rejection")
    void testRejectLoanAndInvalidTransition() {
        UUID loanId = UUID.randomUUID();
        LoanApplication loan = buildLoan(loanId, LoanStatus.APPLIED);

        when(loanApplicationRepository.findByIdWithLock(loanId)).thenReturn(Optional.of(loan));
        when(loanApplicationRepository.save(any(LoanApplication.class))).thenAnswer(i -> i.getArgument(0));

        LoanApplicationResponse resp = loanService.rejectLoan(loanId, new LoanDecisionRequest("Insufficient income"), "admin", "127.0.0.1");
        assertThat(resp.status()).isEqualTo(LoanStatus.REJECTED);

        assertThatThrownBy(() -> loanService.rejectLoan(loanId, null, "admin", "127.0.0.1"))
                .isInstanceOf(InvalidLoanStateException.class);
    }

    private LoanApplication buildLoan(UUID loanId, LoanStatus status) {
        LoanApplication loan = new LoanApplication();
        loan.setId(loanId);
        loan.setApplicationNumber("LN-1001");
        loan.setCustomer(customer);
        loan.setDisbursementAccount(account);
        loan.setLoanType(LoanType.PERSONAL);
        loan.setPrincipalAmount(BigDecimal.valueOf(10000));
        loan.setAnnualInterestRate(BigDecimal.valueOf(12.0));
        loan.setTenureMonths(12);
        loan.setMonthlyIncome(BigDecimal.valueOf(5000));
        loan.setStatus(status);
        return loan;
    }
}

