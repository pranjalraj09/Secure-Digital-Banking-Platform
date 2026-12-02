package com.fincore.nexus.service;

import com.fincore.nexus.dto.response.ReconciliationRecordResponse;
import com.fincore.nexus.dto.response.SettlementResponse;
import com.fincore.nexus.entity.Payment;
import com.fincore.nexus.entity.PaymentStatus;
import com.fincore.nexus.entity.ReconciliationRecord;
import com.fincore.nexus.entity.ReconciliationStatus;
import com.fincore.nexus.entity.Settlement;
import com.fincore.nexus.entity.SettlementEntry;
import com.fincore.nexus.entity.SettlementEntryType;
import com.fincore.nexus.entity.SettlementStatus;
import com.fincore.nexus.exception.ResourceNotFoundException;
import com.fincore.nexus.repository.PaymentRepository;
import com.fincore.nexus.repository.ReconciliationRecordRepository;
import com.fincore.nexus.repository.SettlementEntryRepository;
import com.fincore.nexus.repository.SettlementRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class SettlementService {

    private final PaymentRepository paymentRepository;
    private final SettlementRepository settlementRepository;
    private final SettlementEntryRepository settlementEntryRepository;
    private final ReconciliationRecordRepository reconciliationRecordRepository;
    private final AuditService auditService;

    public SettlementService(PaymentRepository paymentRepository,
                             SettlementRepository settlementRepository,
                             SettlementEntryRepository settlementEntryRepository,
                             ReconciliationRecordRepository reconciliationRecordRepository,
                             AuditService auditService) {
        this.paymentRepository = paymentRepository;
        this.settlementRepository = settlementRepository;
        this.settlementEntryRepository = settlementEntryRepository;
        this.reconciliationRecordRepository = reconciliationRecordRepository;
        this.auditService = auditService;
    }

    /**
     * Executes T+0 same-day settlement for eligible SUCCESS payments.
     */
    @Transactional
    public SettlementResponse runT0Settlement(LocalDate settlementDate, String actor, String ip) {
        LocalDate effectiveDate = settlementDate != null ? settlementDate : LocalDate.now(ZoneOffset.UTC);
        Instant startOfDay = effectiveDate.atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant endOfDay = effectiveDate.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().minusNanos(1);

        List<Payment> eligiblePayments = paymentRepository.findByStatusAndSettlementStatusAndCreatedAtBetween(
                PaymentStatus.SUCCESS, SettlementStatus.PENDING, startOfDay, endOfDay);

        Settlement settlement = new Settlement();
        settlement.setId(UUID.randomUUID());
        settlement.setSettlementReference("STL-" + effectiveDate.format(DateTimeFormatter.BASIC_ISO_DATE) + "-"
                + UUID.randomUUID().toString().substring(0, 6).toUpperCase());
        settlement.setSettlementDate(effectiveDate);
        settlement.setStatus(SettlementStatus.PROCESSING);

        List<SettlementEntry> entries = new ArrayList<>();
        BigDecimal totalDebit = BigDecimal.ZERO;
        BigDecimal totalCredit = BigDecimal.ZERO;
        int settledCount = 0;

        for (Payment payment : eligiblePayments) {
            if (payment.getSettlementStatus() == SettlementStatus.SETTLED
                    || settlementEntryRepository.existsByPaymentId(payment.getId())) {
                continue;
            }

            BigDecimal amount = payment.getAmount().setScale(2, RoundingMode.HALF_UP);

            SettlementEntry debitEntry = new SettlementEntry();
            debitEntry.setId(UUID.randomUUID());
            debitEntry.setSettlement(settlement);
            debitEntry.setPayment(payment);
            debitEntry.setAccountId(payment.getSenderAccount().getId());
            debitEntry.setEntryType(SettlementEntryType.DEBIT);
            debitEntry.setAmount(amount);
            debitEntry.setCurrency(payment.getCurrency());
            debitEntry.setReference(payment.getPaymentReference() + "-STL-DR");

            SettlementEntry creditEntry = new SettlementEntry();
            creditEntry.setId(UUID.randomUUID());
            creditEntry.setSettlement(settlement);
            creditEntry.setPayment(payment);
            creditEntry.setAccountId(payment.getReceiverAccount() != null ? payment.getReceiverAccount().getId() : null);
            creditEntry.setEntryType(SettlementEntryType.CREDIT);
            creditEntry.setAmount(amount);
            creditEntry.setCurrency(payment.getCurrency());
            creditEntry.setReference(payment.getPaymentReference() + "-STL-CR");

            entries.add(debitEntry);
            entries.add(creditEntry);

            totalDebit = totalDebit.add(amount);
            totalCredit = totalCredit.add(amount);
            settledCount++;

            payment.setSettlementStatus(SettlementStatus.SETTLED);
            paymentRepository.save(payment);
        }

        settlement.setEntries(entries);
        settlement.setTotalDebitAmount(totalDebit);
        settlement.setTotalCreditAmount(totalCredit);
        settlement.setTransactionCount(settledCount);
        settlement.setStatus(SettlementStatus.SETTLED);
        settlement.setSettledAt(Instant.now());

        Settlement saved = settlementRepository.save(settlement);

        auditService.logAction(actor, "T0_SETTLEMENT", "SETTLEMENT", saved.getId().toString(), "SUCCESS", ip,
                String.format("Settled %d payments on %s (debit=%s, credit=%s)",
                        settledCount, effectiveDate, totalDebit, totalCredit));

        return SettlementResponse.fromEntity(saved, true);
    }

    /**
     * Reconciles successful payments against settlement records and debit/credit entries.
     */
    @Transactional
    public ReconciliationRecordResponse reconcile(LocalDate reconciliationDate, String actor, String ip) {
        LocalDate effectiveDate = reconciliationDate != null ? reconciliationDate : LocalDate.now(ZoneOffset.UTC);
        Instant startOfDay = effectiveDate.atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant endOfDay = effectiveDate.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().minusNanos(1);

        List<Payment> successfulPayments = paymentRepository.findByStatusAndCreatedAtBetween(
                PaymentStatus.SUCCESS, startOfDay, endOfDay);

        List<Settlement> settlements = settlementRepository.findBySettlementDate(effectiveDate);

        BigDecimal totalPaymentAmount = successfulPayments.stream()
                .map(Payment::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);

        BigDecimal totalSettlementDebit = BigDecimal.ZERO;
        BigDecimal totalSettlementCredit = BigDecimal.ZERO;
        int settledEntryCount = 0;

        for (Settlement s : settlements) {
            List<SettlementEntry> entries = settlementEntryRepository.findBySettlementId(s.getId());
            settledEntryCount += entries.size();
            for (SettlementEntry entry : entries) {
                if (entry.getEntryType() == SettlementEntryType.DEBIT) {
                    totalSettlementDebit = totalSettlementDebit.add(entry.getAmount());
                } else if (entry.getEntryType() == SettlementEntryType.CREDIT) {
                    totalSettlementCredit = totalSettlementCredit.add(entry.getAmount());
                }
            }
        }
        totalSettlementDebit = totalSettlementDebit.setScale(2, RoundingMode.HALF_UP);
        totalSettlementCredit = totalSettlementCredit.setScale(2, RoundingMode.HALF_UP);

        List<String> mismatches = new ArrayList<>();
        int mismatchCount = 0;

        if (totalSettlementDebit.compareTo(totalSettlementCredit) != 0) {
            mismatchCount++;
            mismatches.add("Debit/Credit imbalance: debit=" + totalSettlementDebit + ", credit=" + totalSettlementCredit);
        }
        if (totalPaymentAmount.compareTo(totalSettlementDebit) != 0) {
            mismatchCount++;
            mismatches.add("Payment total (" + totalPaymentAmount + ") != Settlement debit (" + totalSettlementDebit + ")");
        }
        if (totalPaymentAmount.compareTo(totalSettlementCredit) != 0) {
            mismatchCount++;
            mismatches.add("Payment total (" + totalPaymentAmount + ") != Settlement credit (" + totalSettlementCredit + ")");
        }

        for (Payment p : successfulPayments) {
            if (p.getSettlementStatus() != SettlementStatus.SETTLED
                    || !settlementEntryRepository.existsByPaymentIdAndEntryType(p.getId(), SettlementEntryType.DEBIT)
                    || !settlementEntryRepository.existsByPaymentIdAndEntryType(p.getId(), SettlementEntryType.CREDIT)) {
                mismatchCount++;
                mismatches.add("Unsettled or incomplete settlement entries for payment " + p.getPaymentReference());
            }
        }

        ReconciliationRecord record = new ReconciliationRecord();
        record.setId(UUID.randomUUID());
        record.setReconciliationDate(effectiveDate);
        record.setSettlement(settlements.isEmpty() ? null : settlements.get(settlements.size() - 1));
        record.setTotalPaymentAmount(totalPaymentAmount);
        record.setTotalSettlementDebit(totalSettlementDebit);
        record.setTotalSettlementCredit(totalSettlementCredit);
        record.setExpectedPaymentCount(successfulPayments.size());
        record.setSettledEntryCount(settledEntryCount);
        record.setMismatchCount(mismatchCount);
        record.setStatus(mismatchCount == 0 ? ReconciliationStatus.MATCHED : ReconciliationStatus.MISMATCH_DETECTED);
        record.setMismatchDetails(mismatches.isEmpty() ? "All payments and settlement entries matched" : String.join("; ", mismatches));
        record.setReconciledBy(actor != null ? actor : "SYSTEM");

        ReconciliationRecord saved = reconciliationRecordRepository.save(record);

        auditService.logAction(actor, "SETTLEMENT_RECONCILE", "RECONCILIATION", saved.getId().toString(),
                mismatchCount == 0 ? "SUCCESS" : "FAILURE", ip, saved.getMismatchDetails());

        return ReconciliationRecordResponse.fromEntity(saved);
    }

    @Transactional(readOnly = true)
    public Page<SettlementResponse> listSettlements(Pageable pageable) {
        return settlementRepository.findAllByOrderBySettlementDateDescCreatedAtDesc(pageable)
                .map(s -> SettlementResponse.fromEntity(s, false));
    }

    @Transactional(readOnly = true)
    public SettlementResponse getSettlementById(UUID id) {
        Settlement settlement = settlementRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Settlement not found with ID: " + id));
        return SettlementResponse.fromEntity(settlement, true);
    }

    @Transactional(readOnly = true)
    public Page<ReconciliationRecordResponse> getReconciliationReports(Pageable pageable) {
        return reconciliationRecordRepository.findAllByOrderByCreatedAtDesc(pageable)
                .map(ReconciliationRecordResponse::fromEntity);
    }
}

