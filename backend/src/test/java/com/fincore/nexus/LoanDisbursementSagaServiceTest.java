package com.fincore.nexus;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.fincore.nexus.config.LoanProperties;
import com.fincore.nexus.dto.request.DepositRequest;
import com.fincore.nexus.dto.request.LoanDisbursementRequest;
import com.fincore.nexus.dto.request.WithdrawRequest;
import com.fincore.nexus.dto.response.LoanDisbursementResponse;
import com.fincore.nexus.dto.response.TransactionResponse;
import com.fincore.nexus.entity.Account;
import com.fincore.nexus.entity.AccountStatus;
import com.fincore.nexus.entity.AccountType;
import com.fincore.nexus.entity.Customer;
import com.fincore.nexus.entity.DisbursementStatus;
import com.fincore.nexus.entity.LoanApplication;
import com.fincore.nexus.entity.LoanDisbursement;
import com.fincore.nexus.entity.LoanRepaymentSchedule;
import com.fincore.nexus.entity.LoanStatus;
import com.fincore.nexus.entity.LoanType;
import com.fincore.nexus.entity.SagaStatus;
import com.fincore.nexus.entity.SagaTransaction;
import com.fincore.nexus.entity.TransactionStatus;
import com.fincore.nexus.entity.TransactionType;
import com.fincore.nexus.exception.AccountFrozenException;
import com.fincore.nexus.exception.SagaExecutionException;
import com.fincore.nexus.repository.AccountRepository;
import com.fincore.nexus.repository.LoanApplicationRepository;
import com.fincore.nexus.repository.LoanDisbursementRepository;
import com.fincore.nexus.repository.SagaTransactionRepository;
import com.fincore.nexus.service.AuditService;
import com.fincore.nexus.service.EmiCalculationService;
import com.fincore.nexus.service.IdempotencyService;
import com.fincore.nexus.service.LoanDisbursementSagaService;
import com.fincore.nexus.service.SagaExecutor;
import com.fincore.nexus.service.TransactionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LoanDisbursementSagaServiceTest {

    @Mock
    private LoanApplicationRepository loanApplicationRepository;
    @Mock
    private AccountRepository accountRepository;
    @Mock
    private LoanDisbursementRepository loanDisbursementRepository;
    @Mock
    private SagaTransactionRepository sagaTransactionRepository;
    @Mock
    private TransactionService transactionService;
    @Mock
    private EmiCalculationService emiCalculationService;
    @Mock
    private IdempotencyService idempotencyService;
    @Mock
    private AuditService auditService;

    private LoanDisbursementSagaService sagaService;
    private Customer customer;
    private Account customerAccount;
    private Account fundingAccount;
    private LoanApplication loan;

    @BeforeEach
    void setUp() {
        LoanProperties loanProperties = new LoanProperties();
        ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
        SagaExecutor sagaExecutor = new SagaExecutor();

        sagaService = new LoanDisbursementSagaService(
                loanApplicationRepository, accountRepository, loanDisbursementRepository,
                sagaTransactionRepository, transactionService, emiCalculationService,
                idempotencyService, auditService, sagaExecutor, loanProperties, objectMapper);

        customer = new Customer(UUID.randomUUID(), "John", "Borrower", "john@loan.bank", "+1-555-1234",
                null, null, null, null, null, "USA");
        customerAccount = new Account(UUID.randomUUID(), "1111-2222-3333", customer, AccountType.SAVINGS, "USD",
                BigDecimal.valueOf(1000.00));
        customerAccount.setStatus(AccountStatus.ACTIVE);

        fundingAccount = new Account(UUID.randomUUID(), "9999-0000-0001", customer, AccountType.CHECKING, "USD",
                BigDecimal.valueOf(500000.00));
        fundingAccount.setStatus(AccountStatus.ACTIVE);

        loan = new LoanApplication();
        loan.setId(UUID.randomUUID());
        loan.setApplicationNumber("LN-2026-0001");
        loan.setCustomer(customer);
        loan.setDisbursementAccount(customerAccount);
        loan.setLoanType(LoanType.PERSONAL);
        loan.setPrincipalAmount(BigDecimal.valueOf(20000.00));
        loan.setAnnualInterestRate(BigDecimal.valueOf(11.00));
        loan.setTenureMonths(12);
        loan.setMonthlyIncome(BigDecimal.valueOf(6000.00));
        loan.setStatus(LoanStatus.APPROVED);
    }

    @Test
    @DisplayName("Should disburse approved loan, debit funding account, credit customer account, and generate schedule")
    void testSuccessfulLoanDisbursementSaga() {
        UUID fundTxnId = UUID.randomUUID();
        UUID custTxnId = UUID.randomUUID();

        when(idempotencyService.getRecord("DISB-KEY-1")).thenReturn(Optional.empty());
        when(loanDisbursementRepository.findByLoanApplicationId(loan.getId())).thenReturn(Optional.empty());
        when(loanApplicationRepository.findById(loan.getId())).thenReturn(Optional.of(loan));
        when(loanApplicationRepository.findByIdWithLock(loan.getId())).thenReturn(Optional.of(loan));
        when(accountRepository.findById(customerAccount.getId())).thenReturn(Optional.of(customerAccount));
        when(accountRepository.findById(fundingAccount.getId())).thenReturn(Optional.of(fundingAccount));
        when(sagaTransactionRepository.save(any(SagaTransaction.class))).thenAnswer(i -> i.getArgument(0));
        when(loanDisbursementRepository.save(any(LoanDisbursement.class))).thenAnswer(i -> i.getArgument(0));
        when(loanApplicationRepository.save(any(LoanApplication.class))).thenAnswer(i -> i.getArgument(0));
        when(emiCalculationService.generateAndSaveSchedule(any(), any())).thenReturn(new LoanRepaymentSchedule());

        when(transactionService.withdraw(eq(fundingAccount.getId()), any(WithdrawRequest.class), any(), any(), any()))
                .thenReturn(new TransactionResponse(fundTxnId, fundingAccount.getId(), fundingAccount.getAccountNumber(),
                        TransactionType.WITHDRAWAL, BigDecimal.valueOf(20000), BigDecimal.valueOf(500000),
                        BigDecimal.valueOf(480000), TransactionStatus.COMPLETED, "Funding", "REF-F", null, Instant.now()));

        when(transactionService.deposit(eq(customerAccount.getId()), any(DepositRequest.class), any(), any(), any()))
                .thenReturn(new TransactionResponse(custTxnId, customerAccount.getId(), customerAccount.getAccountNumber(),
                        TransactionType.DEPOSIT, BigDecimal.valueOf(20000), BigDecimal.valueOf(1000),
                        BigDecimal.valueOf(21000), TransactionStatus.COMPLETED, "Disbursement", "REF-C", null, Instant.now()));

        LoanDisbursementResponse response = sagaService.disburseLoan(
                loan.getId(), new LoanDisbursementRequest(fundingAccount.getId(), "Standard disbursement"),
                "DISB-KEY-1", "admin", "127.0.0.1");

        assertThat(response.status()).isEqualTo(DisbursementStatus.COMPLETED);
        assertThat(response.fundingTransactionId()).isEqualTo(fundTxnId);
        assertThat(response.customerTransactionId()).isEqualTo(custTxnId);
        assertThat(loan.getStatus()).isEqualTo(LoanStatus.DISBURSED);
        verify(emiCalculationService).generateAndSaveSchedule(eq(loan), any());
        verify(idempotencyService).saveRecord(eq("DISB-KEY-1"), any(), eq(200), any());
    }

    @Test
    @DisplayName("Should compensate funding debit when customer credit step fails")
    void testFailedDisbursementTriggersCompensation() {
        UUID fundTxnId = UUID.randomUUID();
        UUID refundTxnId = UUID.randomUUID();

        when(idempotencyService.getRecord("DISB-FAIL-1")).thenReturn(Optional.empty());
        when(loanDisbursementRepository.findByLoanApplicationId(loan.getId())).thenReturn(Optional.empty());
        when(loanApplicationRepository.findById(loan.getId())).thenReturn(Optional.of(loan));
        when(accountRepository.findById(customerAccount.getId())).thenReturn(Optional.of(customerAccount));
        when(accountRepository.findById(fundingAccount.getId())).thenReturn(Optional.of(fundingAccount));
        when(sagaTransactionRepository.save(any(SagaTransaction.class))).thenAnswer(i -> i.getArgument(0));
        when(loanDisbursementRepository.save(any(LoanDisbursement.class))).thenAnswer(i -> i.getArgument(0));

        // Step 3 succeeds
        when(transactionService.withdraw(eq(fundingAccount.getId()), any(WithdrawRequest.class), any(), any(), any()))
                .thenReturn(new TransactionResponse(fundTxnId, fundingAccount.getId(), fundingAccount.getAccountNumber(),
                        TransactionType.WITHDRAWAL, BigDecimal.valueOf(20000), BigDecimal.valueOf(500000),
                        BigDecimal.valueOf(480000), TransactionStatus.COMPLETED, "Funding", "REF-F", null, Instant.now()));

        // Step 4 fails
        when(transactionService.deposit(eq(customerAccount.getId()), any(DepositRequest.class), any(), any(), any()))
                .thenThrow(new AccountFrozenException("Account became frozen"));

        // Compensation refunds funding account
        when(transactionService.deposit(eq(fundingAccount.getId()), any(DepositRequest.class), any(), any(), any()))
                .thenReturn(new TransactionResponse(refundTxnId, fundingAccount.getId(), fundingAccount.getAccountNumber(),
                        TransactionType.DEPOSIT, BigDecimal.valueOf(20000), BigDecimal.valueOf(480000),
                        BigDecimal.valueOf(500000), TransactionStatus.COMPLETED, "Compensation", "REF-COMP", null, Instant.now()));

        assertThatThrownBy(() -> sagaService.disburseLoan(
                loan.getId(), new LoanDisbursementRequest(fundingAccount.getId(), "Fail test"),
                "DISB-FAIL-1", "admin", "127.0.0.1"))
                .isInstanceOf(SagaExecutionException.class)
                .hasMessageContaining("compensated");

        // Verify funding account was refunded
        verify(transactionService).deposit(eq(fundingAccount.getId()), any(DepositRequest.class), any(), any(), any());

        ArgumentCaptor<LoanDisbursement> dispCaptor = ArgumentCaptor.forClass(LoanDisbursement.class);
        verify(loanDisbursementRepository, atLeastOnce()).save(dispCaptor.capture());
        assertThat(dispCaptor.getValue().getStatus()).isEqualTo(DisbursementStatus.COMPENSATED);
        assertThat(dispCaptor.getValue().getCompensationTransactionId()).isEqualTo(refundTxnId);

        ArgumentCaptor<SagaTransaction> sagaCaptor = ArgumentCaptor.forClass(SagaTransaction.class);
        verify(sagaTransactionRepository, atLeastOnce()).save(sagaCaptor.capture());
        assertThat(sagaCaptor.getValue().getStatus()).isEqualTo(SagaStatus.COMPENSATED);

        assertThat(loan.getStatus()).isEqualTo(LoanStatus.APPROVED);
    }
}

