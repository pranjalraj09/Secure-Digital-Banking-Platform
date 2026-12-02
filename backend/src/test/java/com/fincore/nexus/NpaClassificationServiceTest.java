package com.fincore.nexus;

import com.fincore.nexus.config.LoanProperties;
import com.fincore.nexus.dto.response.NpaRecordResponse;
import com.fincore.nexus.entity.CollectionStatus;
import com.fincore.nexus.entity.Customer;
import com.fincore.nexus.entity.InstallmentStatus;
import com.fincore.nexus.entity.LoanApplication;
import com.fincore.nexus.entity.LoanCollection;
import com.fincore.nexus.entity.LoanInstallment;
import com.fincore.nexus.entity.LoanStatus;
import com.fincore.nexus.entity.NPARecord;
import com.fincore.nexus.entity.NpaStatus;
import com.fincore.nexus.repository.LoanApplicationRepository;
import com.fincore.nexus.repository.LoanCollectionRepository;
import com.fincore.nexus.repository.LoanInstallmentRepository;
import com.fincore.nexus.repository.NPARecordRepository;
import com.fincore.nexus.service.AuditService;
import com.fincore.nexus.service.NpaClassificationService;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NpaClassificationServiceTest {

    @Mock
    private LoanApplicationRepository loanApplicationRepository;
    @Mock
    private LoanInstallmentRepository installmentRepository;
    @Mock
    private LoanCollectionRepository loanCollectionRepository;
    @Mock
    private NPARecordRepository npaRecordRepository;
    @Mock
    private AuditService auditService;

    private NpaClassificationService npaService;
    private LoanApplication loan;
    private LoanInstallment overdueInstallment;

    @BeforeEach
    void setUp() {
        LoanProperties loanProperties = new LoanProperties();
        loanProperties.getNpa().setOverdueDaysThreshold(90);

        npaService = new NpaClassificationService(
                loanApplicationRepository, installmentRepository, loanCollectionRepository,
                npaRecordRepository, loanProperties, auditService);

        Customer customer = new Customer(UUID.randomUUID(), "Default", "User", "def@bank.com", "+1-555-8888",
                null, null, null, null, null, "USA");

        loan = new LoanApplication();
        loan.setId(UUID.randomUUID());
        loan.setApplicationNumber("LN-NPA-01");
        loan.setCustomer(customer);
        loan.setStatus(LoanStatus.DISBURSED);
        loan.setNpa(false);

        overdueInstallment = new LoanInstallment();
        overdueInstallment.setId(UUID.randomUUID());
        overdueInstallment.setLoanApplication(loan);
        overdueInstallment.setDueDate(LocalDate.of(2026, 1, 1));
        overdueInstallment.setEmiAmount(BigDecimal.valueOf(1500.00));
        overdueInstallment.setStatus(InstallmentStatus.OVERDUE);
    }

    @Test
    @DisplayName("Should NOT classify loan as NPA at exactly 90 days overdue")
    void testNotNpaAt90Days() {
        LocalDate refDate = LocalDate.of(2026, 1, 1).plusDays(90);
        when(loanApplicationRepository.findByStatusAndNpaFalse(LoanStatus.DISBURSED)).thenReturn(List.of(loan));
        when(npaRecordRepository.existsByLoanApplicationId(loan.getId())).thenReturn(false);
        when(installmentRepository.findByLoanApplicationIdOrderByInstallmentNumberAsc(loan.getId()))
                .thenReturn(List.of(overdueInstallment));

        List<NpaRecordResponse> result = npaService.classifyOverdueLoans(refDate, "SYSTEM", "127.0.0.1");

        assertThat(result).isEmpty();
        assertThat(loan.isNpa()).isFalse();
        verify(npaRecordRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should classify loan as NPA after 90 days overdue (91+ days) and avoid duplicate classification")
    void testNpaClassifiedAfter90DaysAndNotDuplicated() {
        LocalDate refDate = LocalDate.of(2026, 1, 1).plusDays(91);
        LoanCollection collection = new LoanCollection();
        collection.setId(UUID.randomUUID());
        collection.setStatus(CollectionStatus.OPEN);

        when(loanApplicationRepository.findByStatusAndNpaFalse(LoanStatus.DISBURSED)).thenReturn(List.of(loan));
        when(npaRecordRepository.existsByLoanApplicationId(loan.getId())).thenReturn(false);
        when(installmentRepository.findByLoanApplicationIdOrderByInstallmentNumberAsc(loan.getId()))
                .thenReturn(List.of(overdueInstallment));
        when(npaRecordRepository.save(any(NPARecord.class))).thenAnswer(i -> i.getArgument(0));
        when(loanCollectionRepository.findByLoanApplicationId(loan.getId())).thenReturn(List.of(collection));

        List<NpaRecordResponse> result = npaService.classifyOverdueLoans(refDate, "SYSTEM", "127.0.0.1");

        assertThat(result).hasSize(1);
        assertThat(result.get(0).overdueDays()).isEqualTo(91);
        assertThat(result.get(0).classificationDate()).isEqualTo(refDate);
        assertThat(result.get(0).status()).isEqualTo(NpaStatus.ACTIVE);
        assertThat(loan.isNpa()).isTrue();
        assertThat(collection.getStatus()).isEqualTo(CollectionStatus.NPA_ESCALATED);

        // Second run: already classified, should not duplicate
        loan.setNpa(false); // Even if flag were stale, existing NPA record prevents duplication
        when(npaRecordRepository.existsByLoanApplicationId(loan.getId())).thenReturn(true);
        List<NpaRecordResponse> secondRun = npaService.classifyOverdueLoans(refDate.plusDays(1), "SYSTEM", "127.0.0.1");
        assertThat(secondRun).isEmpty();
    }
}

