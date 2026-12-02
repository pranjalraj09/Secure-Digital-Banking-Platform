package com.fincore.nexus.service;

import com.fincore.nexus.dto.response.LoanRepaymentScheduleResponse;
import com.fincore.nexus.entity.InstallmentStatus;
import com.fincore.nexus.entity.LoanApplication;
import com.fincore.nexus.entity.LoanInstallment;
import com.fincore.nexus.entity.LoanRepaymentSchedule;
import com.fincore.nexus.exception.ResourceNotFoundException;
import com.fincore.nexus.repository.LoanApplicationRepository;
import com.fincore.nexus.repository.LoanRepaymentScheduleRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class EmiCalculationService {

    private static final MathContext MC = MathContext.DECIMAL128;

    private final LoanRepaymentScheduleRepository scheduleRepository;
    private final LoanApplicationRepository loanApplicationRepository;

    public EmiCalculationService(LoanRepaymentScheduleRepository scheduleRepository,
                                 LoanApplicationRepository loanApplicationRepository) {
        this.scheduleRepository = scheduleRepository;
        this.loanApplicationRepository = loanApplicationRepository;
    }

    /**
     * Calculates monthly EMI using standard formula:
     * EMI = P * R * (1 + R)^N / ((1 + R)^N - 1)
     */
    public BigDecimal calculateMonthlyEmi(BigDecimal principal, BigDecimal annualInterestRate, int tenureMonths) {
        if (principal == null || principal.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Principal amount must be greater than zero");
        }
        if (tenureMonths <= 0) {
            throw new IllegalArgumentException("Tenure months must be greater than zero");
        }
        if (annualInterestRate == null || annualInterestRate.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Annual interest rate cannot be negative");
        }

        if (annualInterestRate.compareTo(BigDecimal.ZERO) == 0) {
            return principal.divide(BigDecimal.valueOf(tenureMonths), 2, RoundingMode.HALF_UP);
        }

        BigDecimal monthlyRate = annualInterestRate
                .divide(BigDecimal.valueOf(1200), 16, RoundingMode.HALF_UP);

        BigDecimal onePlusR = BigDecimal.ONE.add(monthlyRate, MC);
        BigDecimal factor = onePlusR.pow(tenureMonths, MC);
        BigDecimal numerator = principal.multiply(monthlyRate, MC).multiply(factor, MC);
        BigDecimal denominator = factor.subtract(BigDecimal.ONE, MC);

        return numerator.divide(denominator, 2, RoundingMode.HALF_UP);
    }

    @Transactional
    public LoanRepaymentSchedule generateAndSaveSchedule(LoanApplication loan, LocalDate startDate) {
        Optional<LoanRepaymentSchedule> existing = scheduleRepository.findByLoanApplicationId(loan.getId());
        if (existing.isPresent()) {
            return existing.get();
        }

        LocalDate effectiveStartDate = startDate != null ? startDate : LocalDate.now();
        BigDecimal principal = loan.getPrincipalAmount().setScale(2, RoundingMode.HALF_UP);
        BigDecimal annualRate = loan.getAnnualInterestRate();
        int tenure = loan.getTenureMonths();

        BigDecimal monthlyEmi = calculateMonthlyEmi(principal, annualRate, tenure);
        BigDecimal monthlyRate = annualRate.compareTo(BigDecimal.ZERO) == 0
                ? BigDecimal.ZERO
                : annualRate.divide(BigDecimal.valueOf(1200), 16, RoundingMode.HALF_UP);

        LoanRepaymentSchedule schedule = new LoanRepaymentSchedule();
        schedule.setId(UUID.randomUUID());
        schedule.setLoanApplication(loan);
        schedule.setPrincipalAmount(principal);
        schedule.setAnnualInterestRate(annualRate);
        schedule.setTenureMonths(tenure);
        schedule.setMonthlyEmi(monthlyEmi);
        schedule.setStartDate(effectiveStartDate);

        List<LoanInstallment> installments = new ArrayList<>(tenure);
        BigDecimal remainingPrincipal = principal;
        BigDecimal totalInterest = BigDecimal.ZERO;
        BigDecimal totalRepayment = BigDecimal.ZERO;

        for (int month = 1; month <= tenure; month++) {
            BigDecimal interestComponent = remainingPrincipal.multiply(monthlyRate, MC)
                    .setScale(2, RoundingMode.HALF_UP);

            BigDecimal principalComponent;
            BigDecimal installmentEmi;

            if (month == tenure) {
                // Adjust final installment to clear remaining principal exactly without rounding drift
                principalComponent = remainingPrincipal.setScale(2, RoundingMode.HALF_UP);
                installmentEmi = principalComponent.add(interestComponent).setScale(2, RoundingMode.HALF_UP);
                remainingPrincipal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            } else {
                principalComponent = monthlyEmi.subtract(interestComponent).setScale(2, RoundingMode.HALF_UP);
                if (principalComponent.compareTo(remainingPrincipal) > 0) {
                    principalComponent = remainingPrincipal;
                }
                installmentEmi = principalComponent.add(interestComponent).setScale(2, RoundingMode.HALF_UP);
                remainingPrincipal = remainingPrincipal.subtract(principalComponent).setScale(2, RoundingMode.HALF_UP);
            }

            totalInterest = totalInterest.add(interestComponent);
            totalRepayment = totalRepayment.add(installmentEmi);

            LoanInstallment installment = new LoanInstallment();
            installment.setId(UUID.randomUUID());
            installment.setRepaymentSchedule(schedule);
            installment.setLoanApplication(loan);
            installment.setInstallmentNumber(month);
            installment.setDueDate(effectiveStartDate.plusMonths(month));
            installment.setEmiAmount(installmentEmi);
            installment.setPrincipalComponent(principalComponent);
            installment.setInterestComponent(interestComponent);
            installment.setRemainingBalance(remainingPrincipal);
            installment.setStatus(InstallmentStatus.PENDING);
            installment.setOverdueDays(0);

            installments.add(installment);
        }

        schedule.setTotalInterest(totalInterest.setScale(2, RoundingMode.HALF_UP));
        schedule.setTotalRepayment(totalRepayment.setScale(2, RoundingMode.HALF_UP));
        schedule.setInstallments(installments);

        return scheduleRepository.save(schedule);
    }

    @Transactional(readOnly = true)
    public LoanRepaymentScheduleResponse getScheduleByLoanId(UUID loanId) {
        if (!loanApplicationRepository.existsById(loanId)) {
            throw new ResourceNotFoundException("Loan application not found with ID: " + loanId);
        }
        LoanRepaymentSchedule schedule = scheduleRepository.findByLoanApplicationId(loanId)
                .orElseThrow(() -> new ResourceNotFoundException("Repayment schedule not yet generated for loan ID: " + loanId));
        return LoanRepaymentScheduleResponse.fromEntity(schedule);
    }

    public LoanRepaymentScheduleResponse previewSchedule(BigDecimal principal, BigDecimal annualRate, int tenureMonths, LocalDate startDate) {
        LoanApplication tempLoan = new LoanApplication();
        tempLoan.setId(UUID.randomUUID());
        tempLoan.setApplicationNumber("PREVIEW");
        tempLoan.setPrincipalAmount(principal);
        tempLoan.setAnnualInterestRate(annualRate);
        tempLoan.setTenureMonths(tenureMonths);

        LocalDate effectiveStart = startDate != null ? startDate : LocalDate.now();
        BigDecimal monthlyEmi = calculateMonthlyEmi(principal, annualRate, tenureMonths);
        BigDecimal monthlyRate = annualRate.compareTo(BigDecimal.ZERO) == 0
                ? BigDecimal.ZERO
                : annualRate.divide(BigDecimal.valueOf(1200), 16, RoundingMode.HALF_UP);

        LoanRepaymentSchedule schedule = new LoanRepaymentSchedule();
        schedule.setId(UUID.randomUUID());
        schedule.setLoanApplication(tempLoan);
        schedule.setPrincipalAmount(principal);
        schedule.setAnnualInterestRate(annualRate);
        schedule.setTenureMonths(tenureMonths);
        schedule.setMonthlyEmi(monthlyEmi);
        schedule.setStartDate(effectiveStart);

        List<LoanInstallment> installments = new ArrayList<>(tenureMonths);
        BigDecimal remaining = principal.setScale(2, RoundingMode.HALF_UP);
        BigDecimal totalInterest = BigDecimal.ZERO;
        BigDecimal totalRepayment = BigDecimal.ZERO;

        for (int month = 1; month <= tenureMonths; month++) {
            BigDecimal interest = remaining.multiply(monthlyRate, MC).setScale(2, RoundingMode.HALF_UP);
            BigDecimal principalPart;
            BigDecimal emi;
            if (month == tenureMonths) {
                principalPart = remaining;
                emi = principalPart.add(interest);
                remaining = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            } else {
                principalPart = monthlyEmi.subtract(interest).setScale(2, RoundingMode.HALF_UP);
                if (principalPart.compareTo(remaining) > 0) {
                    principalPart = remaining;
                }
                emi = principalPart.add(interest);
                remaining = remaining.subtract(principalPart).setScale(2, RoundingMode.HALF_UP);
            }
            totalInterest = totalInterest.add(interest);
            totalRepayment = totalRepayment.add(emi);

            LoanInstallment item = new LoanInstallment();
            item.setId(UUID.randomUUID());
            item.setInstallmentNumber(month);
            item.setDueDate(effectiveStart.plusMonths(month));
            item.setEmiAmount(emi);
            item.setPrincipalComponent(principalPart);
            item.setInterestComponent(interest);
            item.setRemainingBalance(remaining);
            item.setStatus(InstallmentStatus.PENDING);
            item.setOverdueDays(0);
            installments.add(item);
        }
        schedule.setTotalInterest(totalInterest);
        schedule.setTotalRepayment(totalRepayment);
        schedule.setInstallments(installments);
        return LoanRepaymentScheduleResponse.fromEntity(schedule);
    }
}

