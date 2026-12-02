package com.fincore.nexus;

import com.fincore.nexus.config.LoanProperties;
import com.fincore.nexus.dto.response.CreditAssessmentResponse;
import com.fincore.nexus.entity.Account;
import com.fincore.nexus.entity.AccountStatus;
import com.fincore.nexus.entity.AccountType;
import com.fincore.nexus.entity.CreditAssessment;
import com.fincore.nexus.entity.CreditAssessmentResult;
import com.fincore.nexus.entity.Customer;
import com.fincore.nexus.entity.KycStatus;
import com.fincore.nexus.entity.LoanApplication;
import com.fincore.nexus.entity.LoanStatus;
import com.fincore.nexus.entity.LoanType;
import com.fincore.nexus.entity.RiskLevel;
import com.fincore.nexus.repository.AccountRepository;
import com.fincore.nexus.repository.CreditAssessmentRepository;
import com.fincore.nexus.repository.LoanApplicationRepository;
import com.fincore.nexus.service.AuditService;
import com.fincore.nexus.service.CreditAssessmentService;
import com.fincore.nexus.service.EmiCalculationService;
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
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreditAssessmentServiceTest {

    @Mock
    private LoanApplicationRepository loanApplicationRepository;
    @Mock
    private CreditAssessmentRepository creditAssessmentRepository;
    @Mock
    private AccountRepository accountRepository;
    @Mock
    private AuditService auditService;

    private LoanProperties loanProperties;
    private CreditAssessmentService creditAssessmentService;

    @BeforeEach
    void setUp() {
        loanProperties = new LoanProperties();
        loanProperties.getCredit().setMinEligibleScore(650);
        EmiCalculationService emiCalculationService = new EmiCalculationService(null, loanApplicationRepository);
        creditAssessmentService = new CreditAssessmentService(
                loanApplicationRepository, creditAssessmentRepository, accountRepository,
                emiCalculationService, loanProperties, auditService);
    }

    @Test
    @DisplayName("Should generate score between 300 and 900 and mark eligible customer as ELIGIBLE")
    void testCreditAssessmentEligible() {
        Customer customer = new Customer(UUID.randomUUID(), "Alice", "Prime", "alice@prime.bank", "+1-555-3000",
                null, null, null, null, null, "USA");
        customer.setKycStatus(KycStatus.VERIFIED);
        customer.setRiskLevel(RiskLevel.LOW);

        Account account = new Account(UUID.randomUUID(), "1111-2222-3333", customer, AccountType.SAVINGS, "USD",
                BigDecimal.valueOf(15000.00));
        account.setStatus(AccountStatus.ACTIVE);

        LoanApplication loan = new LoanApplication();
        loan.setId(UUID.randomUUID());
        loan.setCustomer(customer);
        loan.setDisbursementAccount(account);
        loan.setLoanType(LoanType.PERSONAL);
        loan.setPrincipalAmount(BigDecimal.valueOf(12000.00));
        loan.setAnnualInterestRate(BigDecimal.valueOf(10.00));
        loan.setTenureMonths(24);
        loan.setMonthlyIncome(BigDecimal.valueOf(8000.00));
        loan.setStatus(LoanStatus.APPLIED);

        when(loanApplicationRepository.findById(loan.getId())).thenReturn(Optional.of(loan));
        when(accountRepository.findByCustomerId(customer.getId())).thenReturn(List.of(account));
        when(creditAssessmentRepository.findByLoanApplicationId(loan.getId())).thenReturn(Optional.empty());
        when(creditAssessmentRepository.save(any(CreditAssessment.class))).thenAnswer(i -> i.getArgument(0));
        when(loanApplicationRepository.save(any(LoanApplication.class))).thenAnswer(i -> i.getArgument(0));

        CreditAssessmentResponse response = creditAssessmentService.assessLoan(loan.getId(), "teller", "127.0.0.1");

        assertThat(response.creditScore()).isBetween(300, 900);
        assertThat(response.eligible()).isTrue();
        assertThat(response.assessmentResult()).isEqualTo(CreditAssessmentResult.ELIGIBLE);
        assertThat(response.reason()).contains("meets threshold");
        assertThat(loan.getStatus()).isEqualTo(LoanStatus.UNDER_REVIEW);
    }

    @Test
    @DisplayName("Should mark high-risk / rejected-KYC / high-DTI applicant as INELIGIBLE with clear reason")
    void testCreditAssessmentIneligible() {
        Customer customer = new Customer(UUID.randomUUID(), "Risky", "Borrower", "risky@bank.com", "+1-555-9999",
                null, null, null, null, null, "USA");
        customer.setKycStatus(KycStatus.REJECTED);
        customer.setRiskLevel(RiskLevel.HIGH);

        Account account = new Account(UUID.randomUUID(), "9999-8888-7777", customer, AccountType.CHECKING, "USD",
                BigDecimal.valueOf(50.00));

        LoanApplication loan = new LoanApplication();
        loan.setId(UUID.randomUUID());
        loan.setCustomer(customer);
        loan.setDisbursementAccount(account);
        loan.setLoanType(LoanType.PERSONAL);
        loan.setPrincipalAmount(BigDecimal.valueOf(50000.00));
        loan.setAnnualInterestRate(BigDecimal.valueOf(14.00));
        loan.setTenureMonths(12);
        loan.setMonthlyIncome(BigDecimal.valueOf(2000.00));
        loan.setStatus(LoanStatus.APPLIED);

        when(loanApplicationRepository.findById(loan.getId())).thenReturn(Optional.of(loan));
        when(accountRepository.findByCustomerId(customer.getId())).thenReturn(List.of(account));
        when(creditAssessmentRepository.findByLoanApplicationId(loan.getId())).thenReturn(Optional.empty());
        when(creditAssessmentRepository.save(any(CreditAssessment.class))).thenAnswer(i -> i.getArgument(0));
        when(loanApplicationRepository.save(any(LoanApplication.class))).thenAnswer(i -> i.getArgument(0));

        CreditAssessmentResponse response = creditAssessmentService.assessLoan(loan.getId(), "teller", "127.0.0.1");

        assertThat(response.creditScore()).isBetween(300, 900);
        assertThat(response.eligible()).isFalse();
        assertThat(response.assessmentResult()).isEqualTo(CreditAssessmentResult.INELIGIBLE);
        assertThat(response.reason()).contains("KYC status is REJECTED");
    }
}

