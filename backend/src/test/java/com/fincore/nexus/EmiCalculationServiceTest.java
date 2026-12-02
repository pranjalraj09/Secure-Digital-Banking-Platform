package com.fincore.nexus;

import com.fincore.nexus.entity.LoanApplication;
import com.fincore.nexus.entity.LoanInstallment;
import com.fincore.nexus.entity.LoanRepaymentSchedule;
import com.fincore.nexus.repository.LoanApplicationRepository;
import com.fincore.nexus.repository.LoanRepaymentScheduleRepository;
import com.fincore.nexus.service.EmiCalculationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmiCalculationServiceTest {

    @Mock
    private LoanRepaymentScheduleRepository scheduleRepository;
    @Mock
    private LoanApplicationRepository loanApplicationRepository;

    private EmiCalculationService emiCalculationService;

    @BeforeEach
    void setUp() {
        emiCalculationService = new EmiCalculationService(scheduleRepository, loanApplicationRepository);
    }

    @Test
    @DisplayName("Should calculate exact monthly EMI using standard formula")
    void testCalculateMonthlyEmi() {
        // P = 100,000, R = 12% p.a. (1% per month), N = 12 months => EMI = 8884.88
        BigDecimal emi = emiCalculationService.calculateMonthlyEmi(
                new BigDecimal("100000.00"), new BigDecimal("12.00"), 12);

        assertThat(emi).isEqualByComparingTo("8884.88");
    }

    @Test
    @DisplayName("Should generate full EMI schedule with principal/interest breakup and zero ending balance")
    void testGenerateAndSaveSchedule() {
        LoanApplication loan = new LoanApplication();
        loan.setId(UUID.randomUUID());
        loan.setApplicationNumber("LN-TEST-1");
        loan.setPrincipalAmount(new BigDecimal("100000.00"));
        loan.setAnnualInterestRate(new BigDecimal("12.00"));
        loan.setTenureMonths(12);

        when(scheduleRepository.findByLoanApplicationId(loan.getId())).thenReturn(Optional.empty());
        when(scheduleRepository.save(any(LoanRepaymentSchedule.class))).thenAnswer(i -> i.getArgument(0));

        LocalDate start = LocalDate.of(2026, 1, 1);
        LoanRepaymentSchedule schedule = emiCalculationService.generateAndSaveSchedule(loan, start);

        assertThat(schedule.getMonthlyEmi()).isEqualByComparingTo("8884.88");
        assertThat(schedule.getInstallments()).hasSize(12);
        assertThat(schedule.getTotalRepayment()).isGreaterThan(schedule.getPrincipalAmount());
        assertThat(schedule.getTotalInterest()).isEqualByComparingTo(
                schedule.getTotalRepayment().subtract(schedule.getPrincipalAmount()));

        LoanInstallment first = schedule.getInstallments().get(0);
        assertThat(first.getInstallmentNumber()).isEqualTo(1);
        assertThat(first.getDueDate()).isEqualTo(LocalDate.of(2026, 2, 1));
        assertThat(first.getInterestComponent()).isEqualByComparingTo("1000.00");
        assertThat(first.getPrincipalComponent()).isEqualByComparingTo("7884.88");

        LoanInstallment last = schedule.getInstallments().get(11);
        assertThat(last.getInstallmentNumber()).isEqualTo(12);
        assertThat(last.getRemainingBalance()).isEqualByComparingTo("0.00");

        BigDecimal sumPrincipal = schedule.getInstallments().stream()
                .map(LoanInstallment::getPrincipalComponent)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(sumPrincipal).isEqualByComparingTo("100000.00");
    }
}

