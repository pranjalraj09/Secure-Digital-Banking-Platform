package com.fincore.nexus.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneOffset;

@Component
public class PaymentScheduler {

    private static final Logger log = LoggerFactory.getLogger(PaymentScheduler.class);

    private final PaymentSagaService paymentSagaService;
    private final SettlementService settlementService;

    public PaymentScheduler(PaymentSagaService paymentSagaService,
                            SettlementService settlementService) {
        this.paymentSagaService = paymentSagaService;
        this.settlementService = settlementService;
    }

    @Scheduled(cron = "${banking.payment.neft.batch-cron:0 */5 * * * *}")
    public void runNeftBatchSettlement() {
        log.info("Starting scheduled NEFT batch processing");
        var processed = paymentSagaService.processNeftBatch("SYSTEM_NEFT_SCHEDULER", "127.0.0.1");
        if (!processed.isEmpty()) {
            log.info("Processed {} queued NEFT payments", processed.size());
        }
    }

    @Scheduled(cron = "${banking.payment.settlement.cron:0 0 23 * * *}")
    public void runDailyT0SettlementAndReconciliation() {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        log.info("Starting scheduled T+0 settlement for {}", today);
        settlementService.runT0Settlement(today, "SYSTEM_SETTLEMENT_SCHEDULER", "127.0.0.1");
        settlementService.reconcile(today, "SYSTEM_RECON_SCHEDULER", "127.0.0.1");
    }
}

