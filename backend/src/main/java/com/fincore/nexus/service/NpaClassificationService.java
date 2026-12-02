package com.fincore.nexus.service;

import com.fincore.nexus.config.LoanProperties;
import com.fincore.nexus.dto.response.NpaRecordResponse;
import com.fincore.nexus.entity.CollectionStatus;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class NpaClassificationService {

    private final LoanApplicationRepository loanApplicationRepository;
    private final LoanInstallmentRepository installmentRepository;
    private final LoanCollectionRepository loanCollectionRepository;
    private final NPARecordRepository npaRecordRepository;
    private final LoanProperties loanProperties;
    private final AuditService auditService;

    public NpaClassificationService(LoanApplicationRepository loanApplicationRepository,
                                    LoanInstallmentRepository installmentRepository,
                                    LoanCollectionRepository loanCollectionRepository,
                                    NPARecordRepository npaRecordRepository,
                                    LoanProperties loanProperties,
                                    AuditService auditService) {
        this.loanApplicationRepository = loanApplicationRepository;
        this.installmentRepository = installmentRepository;
        this.loanCollectionRepository = loanCollectionRepository;
        this.npaRecordRepository = npaRecordRepository;
        this.loanProperties = loanProperties;
        this.auditService = auditService;
    }

    @Transactional
    public List<NpaRecordResponse> classifyOverdueLoans(LocalDate referenceDate, String actor, String ip) {
        LocalDate effectiveDate = referenceDate != null ? referenceDate : LocalDate.now();
        int thresholdDays = loanProperties.getNpa().getOverdueDaysThreshold();

        List<LoanApplication> candidateLoans = loanApplicationRepository.findByStatusAndNpaFalse(LoanStatus.DISBURSED);
        List<NpaRecordResponse> newlyClassified = new ArrayList<>();

        for (LoanApplication loan : candidateLoans) {
            if (loan.isNpa() || npaRecordRepository.existsByLoanApplicationId(loan.getId())) {
                continue;
            }

            List<LoanInstallment> installments = installmentRepository.findByLoanApplicationIdOrderByInstallmentNumberAsc(loan.getId());
            int maxOverdueDays = 0;
            BigDecimal overdueAmount = BigDecimal.ZERO;

            for (LoanInstallment inst : installments) {
                if (inst.getStatus() != InstallmentStatus.PAID && inst.getDueDate().isBefore(effectiveDate)) {
                    int days = (int) ChronoUnit.DAYS.between(inst.getDueDate(), effectiveDate);
                    if (days > maxOverdueDays) {
                        maxOverdueDays = days;
                    }
                    overdueAmount = overdueAmount.add(inst.getEmiAmount());
                }
            }

            if (maxOverdueDays > thresholdDays) {
                NPARecord npa = new NPARecord();
                npa.setId(UUID.randomUUID());
                npa.setLoanApplication(loan);
                npa.setCustomer(loan.getCustomer());
                npa.setOverdueDays(maxOverdueDays);
                npa.setOverdueAmount(overdueAmount);
                npa.setClassificationDate(effectiveDate);
                npa.setStatus(NpaStatus.ACTIVE);
                npa.setReason(String.format("Repayment overdue by %d days (exceeds %d-day NPA threshold)",
                        maxOverdueDays, thresholdDays));

                NPARecord savedNpa = npaRecordRepository.save(npa);

                loan.setNpa(true);
                loanApplicationRepository.save(loan);

                List<LoanCollection> collections = loanCollectionRepository.findByLoanApplicationId(loan.getId());
                for (LoanCollection col : collections) {
                    if (col.getStatus() != CollectionStatus.RESOLVED) {
                        col.setStatus(CollectionStatus.NPA_ESCALATED);
                        col.setOverdueDays(maxOverdueDays);
                        loanCollectionRepository.save(col);
                    }
                }

                auditService.logAction(actor, "NPA_CLASSIFICATION", "LOAN", loan.getId().toString(), "SUCCESS", ip,
                        String.format("Classified loan %s as NPA (overdueDays=%d, overdueAmount=%s)",
                                loan.getApplicationNumber(), maxOverdueDays, overdueAmount));

                newlyClassified.add(NpaRecordResponse.fromEntity(savedNpa));
            }
        }

        return newlyClassified;
    }

    @Transactional(readOnly = true)
    public List<NpaRecordResponse> getAllNpaLoans() {
        return npaRecordRepository.findAllByOrderByClassificationDateDesc()
                .stream()
                .map(NpaRecordResponse::fromEntity)
                .toList();
    }
}

