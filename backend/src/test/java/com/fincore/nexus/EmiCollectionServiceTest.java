package com.fincore.nexus;

import com.fincore.nexus.dto.request.WithdrawRequest;
import com.fincore.nexus.dto.response.EmiBatchResultResponse;
import com.fincore.nexus.dto.response.TransactionResponse;
import com.fincore.nexus.entity.Account;
import com.fincore.nexus.entity.AccountStatus;
import com.fincore.nexus.entity.AccountType;
import com.fincore.nexus.entity.CollectionStatus;
import com.fincore.nexus.entity.Customer;
import com.fincore.nexus.entity.InstallmentStatus;
import com.fincore.nexus.entity.LoanApplication;
import com.fincore.nexus.entity.LoanCollection;
import com.fincore.nexus.entity.LoanInstallment;
import com.fincore.nexus.entity.LoanStatus;
import com.fincore.nexus.entity.TransactionStatus;
import com.fincore.nexus.entity.TransactionType;
import com.fincore.nexus.exception.InsufficientFundsException;
import com.fincore.nexus.repository.LoanApplicationRepository;
import com.fincore.nexus.repository.LoanCollectionRepository;
import com.fincore.nexus.repository.LoanInstallmentRepository;
import com.fincore.nexus.service.AuditService;
import com.fincore.nexus.service.EmiCollectionService;
import com.fincore.nexus.service.TransactionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmiCollectionServiceTest {

    @Mock
    private LoanInstallmentRepository installmentRepository;
    @Mock
    private LoanApplicationRepository loanApplicationRepository;
    @Mock
    private LoanCollectionRepository loanCollectionRepository;
    @Mock
    private TransactionService transactionService;
    @Mock
    private AuditService auditService;
    @Mock
    private PlatformTransactionManager transactionManager;

    private EmiCollectionService emiCollectionService;
    private LoanApplication loan;
    private Account account;
    private LoanInstallment installment;

    @BeforeEach
    void setUp() {
        emiCollectionService = new EmiCollectionService(
                installmentRepository, loanApplicationRepository, loanCollectionRepository,
                transactionService, auditService, transactionManager);
        when(transactionManager.getTransaction(any(TransactionDefinition.class)))
                .thenReturn(new SimpleTransactionStatus());

        Customer customer = new Customer(UUID.randomUUID(), "Sam", "Payer", "sam@bank.com", "+1-555-7777",
                null, null, null, null, null, "USA");
        account = new Account(UUID.randomUUID(), "2222-3333-4444", customer, AccountType.SAVINGS, "USD",
                BigDecimal.valueOf(5000.00));
        account.setStatus(AccountStatus.ACTIVE);

        loan = new LoanApplication();
        loan.setId(UUID.randomUUID());
        loan.setApplicationNumber("LN-2026-0099");
        loan.setCustomer(customer);
        loan.setDisbursementAccount(account);
        loan.setStatus(LoanStatus.DISBURSED);
        loan.setOutstandingBalance(BigDecimal.valueOf(10000.00));

        installment = new LoanInstallment();
        installment.setId(UUID.randomUUID());
        installment.setLoanApplication(loan);
        installment.setInstallmentNumber(1);
        installment.setDueDate(LocalDate.of(2026, 12, 1));
        installment.setEmiAmount(BigDecimal.valueOf(1000.00));
        installment.setPrincipalComponent(BigDecimal.valueOf(900.00));
        installment.setInterestComponent(BigDecimal.valueOf(100.00));
        installment.setRemainingBalance(BigDecimal.valueOf(9100.00));
        installment.setStatus(InstallmentStatus.PENDING);
    }

    @Test
    @DisplayName("Should automatically debit due EMI, mark installment PAID, and reduce outstanding balance")
    void testAutomaticEmiDebitSuccess() {
        LocalDate today = LocalDate.of(2026, 12, 1);
        UUID txnId = UUID.randomUUID();

        when(installmentRepository.findDueInstallments(eq(today), any(), eq(LoanStatus.DISBURSED)))
                .thenReturn(List.of(installment));
        when(installmentRepository.existsByDebitReference("EMI-" + installment.getId())).thenReturn(false);
        when(installmentRepository.findById(installment.getId())).thenReturn(Optional.of(installment));
        when(loanApplicationRepository.findByIdWithLock(loan.getId())).thenReturn(Optional.of(loan));
        when(transactionService.withdraw(eq(account.getId()), any(WithdrawRequest.class), isNull(), any(), any()))
                .thenReturn(new TransactionResponse(txnId, account.getId(), account.getAccountNumber(),
                        TransactionType.WITHDRAWAL, BigDecimal.valueOf(1000), BigDecimal.valueOf(5000),
                        BigDecimal.valueOf(4000), TransactionStatus.COMPLETED, "EMI", "EMI-REF", null, Instant.now()));
        when(installmentRepository.countByLoanApplicationIdAndStatusNot(loan.getId(), InstallmentStatus.PAID))
                .thenReturn(11L);
        when(loanCollectionRepository.findByLoanInstallmentId(installment.getId())).thenReturn(Optional.empty());

        EmiBatchResultResponse result = emiCollectionService.processDueInstallments(today, "SYSTEM", "127.0.0.1");

        assertThat(result.paidCount()).isEqualTo(1);
        assertThat(result.overdueCount()).isEqualTo(0);
        assertThat(installment.getStatus()).isEqualTo(InstallmentStatus.PAID);
        assertThat(installment.getPaidTransactionId()).isEqualTo(txnId);
        assertThat(installment.getDebitReference()).isEqualTo("EMI-" + installment.getId());
        assertThat(loan.getOutstandingBalance()).isEqualByComparingTo("9100.00");
    }

    @Test
    @DisplayName("Should mark installment OVERDUE and create OPEN LoanCollection on insufficient balance")
    void testEmiDebitInsufficientBalance() {
        LocalDate today = LocalDate.of(2026, 12, 6);

        when(installmentRepository.findDueInstallments(eq(today), any(), eq(LoanStatus.DISBURSED)))
                .thenReturn(List.of(installment));
        when(installmentRepository.existsByDebitReference("EMI-" + installment.getId())).thenReturn(false);
        when(installmentRepository.findById(installment.getId())).thenReturn(Optional.of(installment));
        when(loanApplicationRepository.findByIdWithLock(loan.getId())).thenReturn(Optional.of(loan));
        when(transactionService.withdraw(eq(account.getId()), any(WithdrawRequest.class), any(), any(), any()))
                .thenThrow(new InsufficientFundsException("Insufficient funds"));
        when(installmentRepository.findByLoanApplicationIdAndStatusOrderByDueDateAsc(loan.getId(), InstallmentStatus.OVERDUE))
                .thenReturn(List.of(installment));
        when(loanCollectionRepository.findByLoanInstallmentId(installment.getId())).thenReturn(Optional.empty());
        when(loanCollectionRepository.save(any(LoanCollection.class))).thenAnswer(i -> i.getArgument(0));

        EmiBatchResultResponse result = emiCollectionService.processDueInstallments(today, "SYSTEM", "127.0.0.1");

        assertThat(result.paidCount()).isEqualTo(0);
        assertThat(result.overdueCount()).isEqualTo(1);
        assertThat(installment.getStatus()).isEqualTo(InstallmentStatus.OVERDUE);
        assertThat(installment.getOverdueDays()).isEqualTo(5);

        ArgumentCaptor<LoanCollection> colCaptor = ArgumentCaptor.forClass(LoanCollection.class);
        verify(loanCollectionRepository).save(colCaptor.capture());
        assertThat(colCaptor.getValue().getStatus()).isEqualTo(CollectionStatus.OPEN);
        assertThat(colCaptor.getValue().getOverdueAmount()).isEqualByComparingTo("1000.00");
        assertThat(colCaptor.getValue().getOverdueDays()).isEqualTo(5);
    }

    @Test
    void skipsInstallmentThatAnotherBatchPaidAfterDueListWasRead() {
        LocalDate today = installment.getDueDate();
        LoanInstallment paid = new LoanInstallment();
        paid.setStatus(InstallmentStatus.PAID);

        when(installmentRepository.findDueInstallments(eq(today), any(), eq(LoanStatus.DISBURSED)))
                .thenReturn(List.of(installment));
        when(loanApplicationRepository.findByIdWithLock(loan.getId())).thenReturn(Optional.of(loan));
        when(installmentRepository.findById(installment.getId())).thenReturn(Optional.of(paid));

        EmiBatchResultResponse result = emiCollectionService.processDueInstallments(today, "SYSTEM", "127.0.0.1");

        assertThat(result.skippedCount()).isEqualTo(1);
        assertThat(result.paidCount()).isZero();
        verifyNoInteractions(transactionService);
    }
}

