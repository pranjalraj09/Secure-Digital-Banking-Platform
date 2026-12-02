package com.fincore.nexus;

import com.fincore.nexus.dto.response.ReconciliationRecordResponse;
import com.fincore.nexus.dto.response.SettlementResponse;
import com.fincore.nexus.entity.Account;
import com.fincore.nexus.entity.AccountType;
import com.fincore.nexus.entity.Customer;
import com.fincore.nexus.entity.Payment;
import com.fincore.nexus.entity.PaymentMode;
import com.fincore.nexus.entity.PaymentStatus;
import com.fincore.nexus.entity.ReconciliationRecord;
import com.fincore.nexus.entity.ReconciliationStatus;
import com.fincore.nexus.entity.Settlement;
import com.fincore.nexus.entity.SettlementEntry;
import com.fincore.nexus.entity.SettlementEntryType;
import com.fincore.nexus.entity.SettlementStatus;
import com.fincore.nexus.repository.PaymentRepository;
import com.fincore.nexus.repository.ReconciliationRecordRepository;
import com.fincore.nexus.repository.SettlementEntryRepository;
import com.fincore.nexus.repository.SettlementRepository;
import com.fincore.nexus.service.AuditService;
import com.fincore.nexus.service.SettlementService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SettlementServiceTest {

    @Mock
    private PaymentRepository paymentRepository;
    @Mock
    private SettlementRepository settlementRepository;
    @Mock
    private SettlementEntryRepository settlementEntryRepository;
    @Mock
    private ReconciliationRecordRepository reconciliationRecordRepository;
    @Mock
    private AuditService auditService;

    private SettlementService settlementService;
    private Payment payment;

    @BeforeEach
    void setUp() {
        settlementService = new SettlementService(
                paymentRepository, settlementRepository, settlementEntryRepository,
                reconciliationRecordRepository, auditService);

        Customer customer = new Customer(UUID.randomUUID(), "Alice", "User", "a@b.com", "123",
                null, null, null, null, null, "USA");
        Account sender = new Account(UUID.randomUUID(), "1111-1111-1111", customer, AccountType.CHECKING, "USD", BigDecimal.TEN);

        payment = new Payment();
        payment.setId(UUID.randomUUID());
        payment.setPaymentReference("PAY-STL-1");
        payment.setCustomer(customer);
        payment.setSenderAccount(sender);
        payment.setPaymentMode(PaymentMode.IMPS);
        payment.setAmount(BigDecimal.valueOf(1250.00));
        payment.setCurrency("USD");
        payment.setStatus(PaymentStatus.SUCCESS);
        payment.setSettlementStatus(SettlementStatus.PENDING);
    }

    @Test
    @DisplayName("Should execute T+0 settlement with balanced debit/credit entries and prevent duplicate settlement")
    void testT0Settlement() {
        LocalDate today = LocalDate.of(2026, 12, 1);
        when(paymentRepository.findByStatusAndSettlementStatusAndCreatedAtBetween(
                eq(PaymentStatus.SUCCESS), eq(SettlementStatus.PENDING), any(), any()))
                .thenReturn(List.of(payment));
        when(settlementEntryRepository.existsByPaymentId(payment.getId())).thenReturn(false);
        when(settlementRepository.save(any(Settlement.class))).thenAnswer(i -> i.getArgument(0));

        SettlementResponse resp = settlementService.runT0Settlement(today, "admin", "127.0.0.1");

        assertThat(resp.settlementDate()).isEqualTo(today);
        assertThat(resp.status()).isEqualTo(SettlementStatus.SETTLED);
        assertThat(resp.transactionCount()).isEqualTo(1);
        assertThat(resp.totalDebitAmount()).isEqualByComparingTo("1250.00");
        assertThat(resp.totalCreditAmount()).isEqualByComparingTo("1250.00");
        assertThat(resp.entries()).hasSize(2);
        assertThat(payment.getSettlementStatus()).isEqualTo(SettlementStatus.SETTLED);
    }

    @Test
    @DisplayName("Should detect reconciliation mismatch when settlement entries are missing or imbalanced")
    void testReconciliationMismatchDetected() {
        LocalDate today = LocalDate.of(2026, 12, 1);
        Settlement settlement = new Settlement();
        settlement.setId(UUID.randomUUID());
        settlement.setSettlementDate(today);

        SettlementEntry debitOnly = new SettlementEntry();
        debitOnly.setEntryType(SettlementEntryType.DEBIT);
        debitOnly.setAmount(BigDecimal.valueOf(1250.00));

        when(paymentRepository.findByStatusAndCreatedAtBetween(eq(PaymentStatus.SUCCESS), any(), any()))
                .thenReturn(List.of(payment));
        when(settlementRepository.findBySettlementDate(today)).thenReturn(List.of(settlement));
        when(settlementEntryRepository.findBySettlementId(settlement.getId())).thenReturn(List.of(debitOnly));
        when(reconciliationRecordRepository.save(any(ReconciliationRecord.class))).thenAnswer(i -> i.getArgument(0));

        ReconciliationRecordResponse recon = settlementService.reconcile(today, "auditor", "127.0.0.1");

        assertThat(recon.status()).isEqualTo(ReconciliationStatus.MISMATCH_DETECTED);
        assertThat(recon.mismatchCount()).isGreaterThan(0);
        assertThat(recon.mismatchDetails()).contains("Debit/Credit imbalance");
    }
}

