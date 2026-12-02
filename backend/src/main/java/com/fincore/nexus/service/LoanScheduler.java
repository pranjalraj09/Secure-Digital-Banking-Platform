package com.fincore.nexus.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

@Component
public class LoanScheduler {

    private static final Logger log = LoggerFactory.getLogger(LoanScheduler.class);

    private final EmiCollectionService emiCollectionService;
    private final NpaClassificationService npaClassificationService;

    public LoanScheduler(EmiCollectionService emiCollectionService,
                         NpaClassificationService npaClassificationService) {
        this.emiCollectionService = emiCollectionService;
        this.npaClassificationService = npaClassificationService;
    }

    @Scheduled(cron = "${banking.loan.scheduler.emi-cron:0 0 1 * * *}")
    public void runAutomaticEmiDebit() {
        LocalDate today = LocalDate.now();
        log.info("Starting scheduled automatic EMI debit run for {}", today);
        var result = emiCollectionService.processDueInstallments(today, "SYSTEM_EMI_SCHEDULER", "127.0.0.1");
        log.info("Completed scheduled EMI run: processed={}, paid={}, overdue={}, skipped={}",
                result.totalDueProcessed(), result.paidCount(), result.overdueCount(), result.skippedCount());
    }

    @Scheduled(cron = "${banking.loan.scheduler.npa-cron:0 30 1 * * *}")
    public void runNpaClassification() {
        LocalDate today = LocalDate.now();
        log.info("Starting scheduled NPA classification run for {}", today);
        var classified = npaClassificationService.classifyOverdueLoans(today, "SYSTEM_NPA_SCHEDULER", "127.0.0.1");
        log.info("Completed scheduled NPA classification: newlyClassified={}", classified.size());
    }
}

