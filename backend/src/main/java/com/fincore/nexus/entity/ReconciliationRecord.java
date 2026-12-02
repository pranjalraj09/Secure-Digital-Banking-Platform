package com.fincore.nexus.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "reconciliation_records")
public class ReconciliationRecord {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "reconciliation_date", nullable = false)
    private LocalDate reconciliationDate;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "settlement_id")
    private Settlement settlement;

    @Column(name = "total_payment_amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal totalPaymentAmount = BigDecimal.ZERO.setScale(4, RoundingMode.HALF_EVEN);

    @Column(name = "total_settlement_debit", nullable = false, precision = 19, scale = 4)
    private BigDecimal totalSettlementDebit = BigDecimal.ZERO.setScale(4, RoundingMode.HALF_EVEN);

    @Column(name = "total_settlement_credit", nullable = false, precision = 19, scale = 4)
    private BigDecimal totalSettlementCredit = BigDecimal.ZERO.setScale(4, RoundingMode.HALF_EVEN);

    @Column(name = "expected_payment_count", nullable = false)
    private Integer expectedPaymentCount = 0;

    @Column(name = "settled_entry_count", nullable = false)
    private Integer settledEntryCount = 0;

    @Column(name = "mismatch_count", nullable = false)
    private Integer mismatchCount = 0;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ReconciliationStatus status;

    @Column(name = "mismatch_details", columnDefinition = "TEXT")
    private String mismatchDetails;

    @Column(name = "reconciled_by", length = 100)
    private String reconciledBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public ReconciliationRecord() {
    }

    @PrePersist
    public void prePersist() {
        if (this.id == null) {
            this.id = UUID.randomUUID();
        }
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
        if (this.totalPaymentAmount != null) this.totalPaymentAmount = this.totalPaymentAmount.setScale(4, RoundingMode.HALF_EVEN);
        if (this.totalSettlementDebit != null) this.totalSettlementDebit = this.totalSettlementDebit.setScale(4, RoundingMode.HALF_EVEN);
        if (this.totalSettlementCredit != null) this.totalSettlementCredit = this.totalSettlementCredit.setScale(4, RoundingMode.HALF_EVEN);
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public LocalDate getReconciliationDate() {
        return reconciliationDate;
    }

    public void setReconciliationDate(LocalDate reconciliationDate) {
        this.reconciliationDate = reconciliationDate;
    }

    public Settlement getSettlement() {
        return settlement;
    }

    public void setSettlement(Settlement settlement) {
        this.settlement = settlement;
    }

    public BigDecimal getTotalPaymentAmount() {
        return totalPaymentAmount;
    }

    public void setTotalPaymentAmount(BigDecimal totalPaymentAmount) {
        this.totalPaymentAmount = totalPaymentAmount != null ? totalPaymentAmount.setScale(4, RoundingMode.HALF_EVEN) : BigDecimal.ZERO.setScale(4, RoundingMode.HALF_EVEN);
    }

    public BigDecimal getTotalSettlementDebit() {
        return totalSettlementDebit;
    }

    public void setTotalSettlementDebit(BigDecimal totalSettlementDebit) {
        this.totalSettlementDebit = totalSettlementDebit != null ? totalSettlementDebit.setScale(4, RoundingMode.HALF_EVEN) : BigDecimal.ZERO.setScale(4, RoundingMode.HALF_EVEN);
    }

    public BigDecimal getTotalSettlementCredit() {
        return totalSettlementCredit;
    }

    public void setTotalSettlementCredit(BigDecimal totalSettlementCredit) {
        this.totalSettlementCredit = totalSettlementCredit != null ? totalSettlementCredit.setScale(4, RoundingMode.HALF_EVEN) : BigDecimal.ZERO.setScale(4, RoundingMode.HALF_EVEN);
    }

    public Integer getExpectedPaymentCount() {
        return expectedPaymentCount;
    }

    public void setExpectedPaymentCount(Integer expectedPaymentCount) {
        this.expectedPaymentCount = expectedPaymentCount;
    }

    public Integer getSettledEntryCount() {
        return settledEntryCount;
    }

    public void setSettledEntryCount(Integer settledEntryCount) {
        this.settledEntryCount = settledEntryCount;
    }

    public Integer getMismatchCount() {
        return mismatchCount;
    }

    public void setMismatchCount(Integer mismatchCount) {
        this.mismatchCount = mismatchCount;
    }

    public ReconciliationStatus getStatus() {
        return status;
    }

    public void setStatus(ReconciliationStatus status) {
        this.status = status;
    }

    public String getMismatchDetails() {
        return mismatchDetails;
    }

    public void setMismatchDetails(String mismatchDetails) {
        this.mismatchDetails = mismatchDetails;
    }

    public String getReconciledBy() {
        return reconciledBy;
    }

    public void setReconciledBy(String reconciledBy) {
        this.reconciledBy = reconciledBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}

