package com.fincore.nexus.service;

import com.fincore.nexus.dto.request.UpdateCollectionStatusRequest;
import com.fincore.nexus.dto.request.WithdrawRequest;
import com.fincore.nexus.dto.response.EmiBatchResultResponse;
import com.fincore.nexus.dto.response.LoanCollectionResponse;
import com.fincore.nexus.dto.response.LoanInstallmentResponse;
import com.fincore.nexus.dto.response.TransactionResponse;
import com.fincore.nexus.entity.CollectionStatus;
import com.fincore.nexus.entity.InstallmentStatus;
import com.fincore.nexus.entity.LoanApplication;
import com.fincore.nexus.entity.LoanCollection;
import com.fincore.nexus.entity.LoanInstallment;
import com.fincore.nexus.entity.LoanStatus;
import com.fincore.nexus.exception.AccountClosedException;
import com.fincore.nexus.exception.AccountFrozenException;
import com.fincore.nexus.exception.InsufficientFundsException;
import com.fincore.nexus.exception.InvalidLoanStateException;
import com.fincore.nexus.exception.ResourceNotFoundException;
import com.fincore.nexus.repository.LoanApplicationRepository;
import com.fincore.nexus.repository.LoanCollectionRepository;
import com.fincore.nexus.repository.LoanInstallmentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Service
public class EmiCollectionService {

    private static final Logger log = LoggerFactory.getLogger(EmiCollectionService.class);

    private final LoanInstallmentRepository installmentRepository;
    private final LoanApplicationRepository loanApplicationRepository;
    private final LoanCollectionRepository loanCollectionRepository;
    private final TransactionService transactionService;
    private final AuditService auditService;
    private final TransactionTemplate installmentTransaction;

    public EmiCollectionService(LoanInstallmentRepository installmentRepository,
                                LoanApplicationRepository loanApplicationRepository,
                                LoanCollectionRepository loanCollectionRepository,
                                TransactionService transactionService,
                                AuditService auditService,
                                PlatformTransactionManager transactionManager) {
        this.installmentRepository = installmentRepository;
        this.loanApplicationRepository = loanApplicationRepository;
        this.loanCollectionRepository = loanCollectionRepository;
        this.transactionService = transactionService;
        this.auditService = auditService;
        this.installmentTransaction = new TransactionTemplate(transactionManager);
        this.installmentTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public EmiBatchResultResponse processDueInstallments(LocalDate processDate, String actor, String ip) {
        LocalDate effectiveDate = processDate != null ? processDate : LocalDate.now();
        List<LoanInstallment> dueInstallments = installmentRepository.findDueInstallments(
                effectiveDate,
                List.of(InstallmentStatus.PENDING, InstallmentStatus.OVERDUE),
                LoanStatus.DISBURSED
        );

        int paidCount = 0;
        int overdueCount = 0;
        int skippedCount = 0;

        for (LoanInstallment installment : dueInstallments) {
            CollectionOutcome outcome = installmentTransaction.execute(status ->
                    processScheduledInstallment(installment.getLoanApplication().getId(), installment.getId(), effectiveDate, actor, ip));
            switch (outcome) {
                case PAID -> paidCount++;
                case OVERDUE -> overdueCount++;
                case SKIPPED -> skippedCount++;
            }
        }

        return new EmiBatchResultResponse(effectiveDate, dueInstallments.size(), paidCount, overdueCount, skippedCount);
    }

    @Transactional
    public LoanInstallmentResponse payDueInstallment(UUID loanId, UUID installmentId, String actor, String ip) {
        LoanApplication loan = lockLoan(loanId);
        LoanInstallment installment = installmentRepository.findByIdAndLoanApplicationId(installmentId, loanId)
                .orElseThrow(() -> new ResourceNotFoundException("Installment not found for this loan"));

        if (installment.getStatus() == InstallmentStatus.PAID) {
            return LoanInstallmentResponse.fromEntity(installment);
        }
        LocalDate today = LocalDate.now();
        if (loan.getStatus() != LoanStatus.DISBURSED || installment.getDueDate().isAfter(today)) {
            throw new InvalidLoanStateException("Only a due installment on an active loan can be paid");
        }
        LoanInstallment nextUnpaid = installmentRepository.findFirstByLoanApplicationIdAndStatusNotOrderByInstallmentNumberAsc(
                        loanId, InstallmentStatus.PAID)
                .orElseThrow(() -> new InvalidLoanStateException("This loan has no unpaid installments"));
        if (!nextUnpaid.getId().equals(installmentId)) {
            throw new InvalidLoanStateException("Pay the earliest unpaid installment first");
        }

        collectInstallment(loan, installment, today, actor, ip, false);
        return LoanInstallmentResponse.fromEntity(installment);
    }

    private LoanApplication lockLoan(UUID loanId) {
        // Serialize collection on the loan before reading the current installment state.
        return loanApplicationRepository.findByIdWithLock(loanId)
                .orElseThrow(() -> new ResourceNotFoundException("Loan not found"));
    }

    private CollectionOutcome processScheduledInstallment(UUID loanId, UUID installmentId, LocalDate effectiveDate, String actor, String ip) {
        LoanApplication loan = lockLoan(loanId);
        LoanInstallment installment = installmentRepository.findById(installmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Installment not found with ID: " + installmentId));
        return collectInstallment(loan, installment, effectiveDate, actor, ip, true);
    }

    private CollectionOutcome collectInstallment(LoanApplication loan, LoanInstallment installment,
                                                  LocalDate effectiveDate, String actor, String ip, boolean automatic) {
        UUID installmentId = installment.getId();
        String debitRef = "EMI-" + installmentId;
        if (loan.getStatus() != LoanStatus.DISBURSED
                || installment.getStatus() == InstallmentStatus.PAID
                || installment.getPaidTransactionId() != null
                || installmentRepository.existsByDebitReference(debitRef)) {
            return CollectionOutcome.SKIPPED;
        }

        BigDecimal emiAmount = installment.getEmiAmount().setScale(2, RoundingMode.HALF_UP);
        UUID accountId = loan.getDisbursementAccount().getId();
        String description = automatic ? "Auto EMI debit" : "Customer EMI payment";
        String auditAction = automatic ? "EMI_AUTO_DEBIT" : "EMI_CUSTOMER_PAYMENT";

        try {
            TransactionResponse txn = transactionService.withdraw(
                    accountId,
                    new WithdrawRequest(emiAmount,
                            description + " #" + installment.getInstallmentNumber() + " for loan " + loan.getApplicationNumber(),
                            debitRef),
                    // The loan lock and paid state prevent repeat debits without a separate idempotency commit.
                    null,
                    actor != null ? actor : "SYSTEM_EMI_DEBIT",
                    ip != null ? ip : "127.0.0.1"
            );

            installment.setStatus(InstallmentStatus.PAID);
            installment.setPaidDate(effectiveDate);
            installment.setPaidTransactionId(txn.id());
            installment.setDebitReference(debitRef);
            installment.setFailureReason(null);
            installment.setOverdueDays(0);
            installmentRepository.save(installment);

            BigDecimal newOutstanding = loan.getOutstandingBalance()
                    .subtract(installment.getPrincipalComponent())
                    .max(BigDecimal.ZERO)
                    .setScale(2, RoundingMode.HALF_UP);
            loan.setOutstandingBalance(newOutstanding);

            long unpaidRemaining = installmentRepository.countByLoanApplicationIdAndStatusNot(loan.getId(), InstallmentStatus.PAID);
            if (unpaidRemaining == 0) {
                loan.setStatus(LoanStatus.CLOSED);
                loan.setOutstandingBalance(BigDecimal.ZERO);
            }
            loanApplicationRepository.save(loan);

            loanCollectionRepository.findByLoanInstallmentId(installmentId).ifPresent(collection -> {
                collection.setStatus(CollectionStatus.RESOLVED);
                collection.setResolvedAt(Instant.now());
                collection.setRemarks("Resolved via EMI collection");
                loanCollectionRepository.save(collection);
            });

            auditService.logAction(actor, auditAction, "LOAN", loan.getId().toString(), "SUCCESS", ip,
                    String.format("Collected EMI #%d amount %s; remaining loan balance %s",
                            installment.getInstallmentNumber(), emiAmount, loan.getOutstandingBalance()));
            return CollectionOutcome.PAID;

        } catch (InsufficientFundsException | AccountFrozenException | AccountClosedException ex) {
            int overdueDays = (int) Math.max(0, ChronoUnit.DAYS.between(installment.getDueDate(), effectiveDate));
            installment.setStatus(InstallmentStatus.OVERDUE);
            installment.setOverdueDays(overdueDays);
            installment.setFailureReason(ex.getMessage());
            installmentRepository.save(installment);

            long missedCount = installmentRepository.findByLoanApplicationIdAndStatusOrderByDueDateAsc(
                    loan.getId(), InstallmentStatus.OVERDUE).size();

            LoanCollection collection = loanCollectionRepository.findByLoanInstallmentId(installmentId)
                    .orElseGet(LoanCollection::new);
            if (collection.getId() == null) {
                collection.setId(UUID.randomUUID());
            }
            collection.setLoanApplication(loan);
            collection.setLoanInstallment(installment);
            collection.setCustomer(loan.getCustomer());
            collection.setOverdueAmount(emiAmount);
            collection.setOverdueDays(overdueDays);
            collection.setMissedInstallments((int) Math.max(1, missedCount));
            if (collection.getStatus() == null || collection.getStatus() == CollectionStatus.RESOLVED) {
                collection.setStatus(CollectionStatus.OPEN);
            }
            collection.setLastAttemptAt(Instant.now());
            collection.setRemarks(description + " failed: " + ex.getMessage());
            loanCollectionRepository.save(collection);

            auditService.logAction(actor, auditAction + "_FAILED", "LOAN", loan.getId().toString(), "FAILURE", ip,
                    String.format("EMI #%d failed (%s); overdueDays=%d", installment.getInstallmentNumber(), ex.getMessage(), overdueDays));

            log.warn("{} failed for loan {} installment #{}: {}", description, loan.getApplicationNumber(),
                    installment.getInstallmentNumber(), ex.getMessage());
            return CollectionOutcome.OVERDUE;
        }
    }

    private enum CollectionOutcome {
        PAID, OVERDUE, SKIPPED
    }

    @Transactional(readOnly = true)
    public List<LoanCollectionResponse> listOverdueCollections() {
        return loanCollectionRepository.findByStatusInOrderByOverdueDaysDesc(
                        List.of(CollectionStatus.OPEN, CollectionStatus.IN_PROGRESS, CollectionStatus.NPA_ESCALATED))
                .stream()
                .map(LoanCollectionResponse::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<LoanInstallmentResponse> listOverdueInstallments() {
        return installmentRepository.findByStatusOrderByDueDateAsc(InstallmentStatus.OVERDUE)
                .stream()
                .map(LoanInstallmentResponse::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<LoanCollectionResponse> listOverdueByCustomer(UUID customerId) {
        return loanCollectionRepository.findByCustomerIdAndStatusInOrderByOverdueDaysDesc(
                        customerId,
                        List.of(CollectionStatus.OPEN, CollectionStatus.IN_PROGRESS, CollectionStatus.NPA_ESCALATED))
                .stream()
                .map(LoanCollectionResponse::fromEntity)
                .toList();
    }

    @Transactional
    public LoanCollectionResponse updateCollectionStatus(UUID collectionId, UpdateCollectionStatusRequest req, String actor, String ip) {
        LoanCollection collection = loanCollectionRepository.findById(collectionId)
                .orElseThrow(() -> new ResourceNotFoundException("Collection record not found with ID: " + collectionId));

        collection.setStatus(req.status());
        if (req.remarks() != null && !req.remarks().isBlank()) {
            collection.setRemarks(req.remarks().trim());
        }
        if (req.status() == CollectionStatus.RESOLVED) {
            collection.setResolvedAt(Instant.now());
        }
        LoanCollection saved = loanCollectionRepository.save(collection);

        auditService.logAction(actor, "COLLECTION_STATUS_UPDATE", "LOAN_COLLECTION", collectionId.toString(),
                "SUCCESS", ip, "Updated collection status to " + req.status());

        return LoanCollectionResponse.fromEntity(saved);
    }
}

