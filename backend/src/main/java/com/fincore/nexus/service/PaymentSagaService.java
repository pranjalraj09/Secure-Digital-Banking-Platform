package com.fincore.nexus.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fincore.nexus.dto.request.DepositRequest;
import com.fincore.nexus.dto.request.InitiatePaymentRequest;
import com.fincore.nexus.dto.request.PaymentReviewRequest;
import com.fincore.nexus.dto.request.WithdrawRequest;
import com.fincore.nexus.dto.response.FraudAssessmentResponse;
import com.fincore.nexus.dto.response.PaymentResponse;
import com.fincore.nexus.dto.response.PaymentStatusResponse;
import com.fincore.nexus.dto.response.TransactionResponse;
import com.fincore.nexus.entity.Account;
import com.fincore.nexus.entity.AccountStatus;
import com.fincore.nexus.entity.Beneficiary;
import com.fincore.nexus.entity.BeneficiaryType;
import com.fincore.nexus.entity.FraudAssessment;
import com.fincore.nexus.entity.FraudRiskDecision;
import com.fincore.nexus.entity.IdempotencyRecord;
import com.fincore.nexus.entity.NotificationEventType;
import com.fincore.nexus.entity.Payment;
import com.fincore.nexus.entity.PaymentMode;
import com.fincore.nexus.entity.PaymentStatus;
import com.fincore.nexus.entity.SagaStatus;
import com.fincore.nexus.entity.SagaTransaction;
import com.fincore.nexus.entity.SagaType;
import com.fincore.nexus.entity.SettlementStatus;
import com.fincore.nexus.exception.InvalidAmountException;
import com.fincore.nexus.exception.PaymentProcessingException;
import com.fincore.nexus.exception.ResourceNotFoundException;
import com.fincore.nexus.repository.AccountRepository;
import com.fincore.nexus.repository.BeneficiaryRepository;
import com.fincore.nexus.repository.FraudAssessmentRepository;
import com.fincore.nexus.repository.PaymentRepository;
import com.fincore.nexus.repository.SagaTransactionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class PaymentSagaService {

    private static final Logger log = LoggerFactory.getLogger(PaymentSagaService.class);
    private static final Pattern UPI_PATTERN = Pattern.compile("^[a-zA-Z0-9._-]{2,256}@[a-zA-Z]{2,64}$");
    private static final Pattern IFSC_PATTERN = Pattern.compile("^[A-Z]{4}0[A-Z0-9]{6}$");

    private final PaymentRepository paymentRepository;
    private final AccountRepository accountRepository;
    private final BeneficiaryRepository beneficiaryRepository;
    private final FraudAssessmentRepository fraudAssessmentRepository;
    private final SagaTransactionRepository sagaTransactionRepository;
    private final FraudDetectionService fraudDetectionService;
    private final TransactionService transactionService;
    private final NotificationService notificationService;
    private final IdempotencyService idempotencyService;
    private final AuditService auditService;
    private final SagaExecutor sagaExecutor;
    private final ObjectMapper objectMapper;

    public PaymentSagaService(PaymentRepository paymentRepository,
                              AccountRepository accountRepository,
                              BeneficiaryRepository beneficiaryRepository,
                              FraudAssessmentRepository fraudAssessmentRepository,
                              SagaTransactionRepository sagaTransactionRepository,
                              FraudDetectionService fraudDetectionService,
                              TransactionService transactionService,
                              NotificationService notificationService,
                              IdempotencyService idempotencyService,
                              AuditService auditService,
                              SagaExecutor sagaExecutor,
                              ObjectMapper objectMapper) {
        this.paymentRepository = paymentRepository;
        this.accountRepository = accountRepository;
        this.beneficiaryRepository = beneficiaryRepository;
        this.fraudAssessmentRepository = fraudAssessmentRepository;
        this.sagaTransactionRepository = sagaTransactionRepository;
        this.fraudDetectionService = fraudDetectionService;
        this.transactionService = transactionService;
        this.notificationService = notificationService;
        this.idempotencyService = idempotencyService;
        this.auditService = auditService;
        this.sagaExecutor = sagaExecutor;
        this.objectMapper = objectMapper;
    }

    public PaymentResponse initiatePayment(InitiatePaymentRequest req, String idempotencyKey, String actor, String ip) {
        // Idempotency check
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            Optional<IdempotencyRecord> cached = idempotencyService.getRecord(idempotencyKey);
            if (cached.isPresent()) {
                idempotencyService.validateRequestHash(cached.get(), req);
                try {
                    return objectMapper.readValue(cached.get().getResponseBody(), PaymentResponse.class);
                } catch (Exception ex) {
                    log.warn("Could not deserialize cached payment idempotency record: {}", ex.getMessage());
                }
            }
            Optional<Payment> existingPayment = paymentRepository.findByIdempotencyKey(idempotencyKey);
            if (existingPayment.isPresent()) {
                FraudAssessmentResponse fa = fraudAssessmentRepository.findByPaymentId(existingPayment.get().getId())
                        .map(FraudAssessmentResponse::fromEntity).orElse(null);
                return PaymentResponse.fromEntity(existingPayment.get(), fa);
            }
        }

        // STEP 1: Validate payment request
        validateAmount(req.amount());

        Account senderAccount = accountRepository.findById(req.senderAccountId())
                .orElseThrow(() -> new ResourceNotFoundException("Sender account not found with ID: " + req.senderAccountId()));

        if (senderAccount.getStatus() != AccountStatus.ACTIVE) {
            throw new PaymentProcessingException("Sender account is not ACTIVE: " + senderAccount.getStatus());
        }

        Beneficiary beneficiary = null;
        if (req.beneficiaryId() != null) {
            beneficiary = beneficiaryRepository.findById(req.beneficiaryId())
                    .orElseThrow(() -> new ResourceNotFoundException("Beneficiary not found with ID: " + req.beneficiaryId()));
            if (!beneficiary.getCustomer().getId().equals(senderAccount.getCustomer().getId())) {
                throw new IllegalArgumentException("Beneficiary does not belong to sender customer");
            }
        }

        Account receiverAccount = resolveReceiverAccount(req, beneficiary);
        if (receiverAccount != null && receiverAccount.getId().equals(senderAccount.getId())) {
            throw new IllegalArgumentException("Sender and receiver accounts cannot be the same");
        }

        String receiverAccNum = resolveReceiverAccountNumber(req, beneficiary, receiverAccount);
        String receiverIfsc = resolveReceiverIfsc(req, beneficiary);
        String receiverUpi = resolveReceiverUpi(req, beneficiary);

        validateModeSpecificDetails(req.paymentMode(), receiverAccount, receiverAccNum, receiverIfsc, receiverUpi, beneficiary);

        String currency = (req.currency() != null && !req.currency().isBlank())
                ? req.currency().toUpperCase()
                : senderAccount.getCurrency();

        if (receiverAccount != null && !receiverAccount.getCurrency().equalsIgnoreCase(currency)) {
            throw new IllegalArgumentException("Cross-currency payment is not supported");
        }

        final Account finalReceiverAccount = receiverAccount;
        final Beneficiary finalBeneficiary = beneficiary;
        final String effectiveIdempKey = (idempotencyKey != null && !idempotencyKey.isBlank()) ? idempotencyKey.trim() : null;

        // Persist initial Payment + SagaTransaction in REQUIRES_NEW
        UUID paymentId = UUID.randomUUID();
        UUID sagaId = UUID.randomUUID();
        String paymentRef = "PAY-" + System.currentTimeMillis() + "-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();

        Payment payment = sagaExecutor.executeInNewTransaction(() -> {
            Payment p = new Payment();
            p.setId(paymentId);
            p.setPaymentReference(paymentRef);
            p.setIdempotencyKey(effectiveIdempKey);
            p.setCustomer(senderAccount.getCustomer());
            p.setSenderAccount(senderAccount);
            p.setReceiverAccount(finalReceiverAccount);
            p.setReceiverAccountNumber(receiverAccNum);
            p.setReceiverIfsc(receiverIfsc);
            p.setReceiverUpiId(receiverUpi);
            p.setBeneficiary(finalBeneficiary);
            p.setPaymentMode(req.paymentMode());
            p.setAmount(req.amount().setScale(2, RoundingMode.HALF_UP));
            p.setCurrency(currency);
            p.setStatus(PaymentStatus.INITIATED);
            p.setSettlementStatus(SettlementStatus.PENDING);
            p.setDescription(req.description());
            p.setSagaId(sagaId);
            p.setInitiatedBy(actor != null ? actor : "SYSTEM");
            Payment savedPayment = paymentRepository.save(p);

            SagaTransaction saga = new SagaTransaction(
                    sagaId, SagaType.PAYMENT_EXECUTION, paymentId, effectiveIdempKey,
                    "STEP_1_REQUEST_VALIDATED", SagaStatus.IN_PROGRESS);
            sagaTransactionRepository.save(saga);
            return savedPayment;
        });

        // STEP 2: Perform fraud detection
        FraudAssessment assessment = sagaExecutor.executeInNewTransaction(() -> {
            FraudAssessment fa = fraudDetectionService.evaluateAndSave(payment, finalBeneficiary);
            if (fa.getPayment() != null) fa.getPayment().getId();
            if (fa.getCustomer() != null) fa.getCustomer().getId();
            SagaTransaction saga = sagaTransactionRepository.findById(sagaId).orElseThrow();
            saga.recordStep("STEP_2_FRAUD_" + fa.getDecision(), SagaStatus.IN_PROGRESS);
            sagaTransactionRepository.save(saga);
            return fa;
        });
        FraudAssessmentResponse fraudDto = FraudAssessmentResponse.fromEntity(assessment);

        if (assessment.getDecision() == FraudRiskDecision.BLOCK) {
            Payment blocked = sagaExecutor.executeInNewTransaction(() -> {
                Payment p = paymentRepository.findByIdWithLock(paymentId).orElseThrow();
                p.setStatus(PaymentStatus.BLOCKED);
                p.setFailureReason("Blocked by fraud detection: " + assessment.getReasons());
                p.setProcessedAt(Instant.now());
                Payment saved = paymentRepository.save(p);

                SagaTransaction saga = sagaTransactionRepository.findById(sagaId).orElseThrow();
                saga.recordStep("PAYMENT_BLOCKED", SagaStatus.COMPLETED);
                saga.setFailureReason(p.getFailureReason());
                sagaTransactionRepository.save(saga);
                return hydratePayment(saved);
            });

            triggerNotificationSafely(blocked, NotificationEventType.PAYMENT_BLOCKED);
            auditService.logAction(actor, "PAYMENT_BLOCKED", "PAYMENT", paymentId.toString(), "FAILURE", ip, assessment.getReasons());

            PaymentResponse response = PaymentResponse.fromEntity(blocked, fraudDto);
            saveIdempotency(effectiveIdempKey, req, response);
            return response;
        }

        if (assessment.getDecision() == FraudRiskDecision.HOLD_FOR_REVIEW) {
            Payment held = sagaExecutor.executeInNewTransaction(() -> {
                Payment p = paymentRepository.findByIdWithLock(paymentId).orElseThrow();
                p.setStatus(PaymentStatus.ON_HOLD);
                p.setFailureReason("Held for fraud review: " + assessment.getReasons());
                Payment saved = paymentRepository.save(p);

                SagaTransaction saga = sagaTransactionRepository.findById(sagaId).orElseThrow();
                saga.recordStep("PAYMENT_ON_HOLD", SagaStatus.IN_PROGRESS);
                sagaTransactionRepository.save(saga);
                return hydratePayment(saved);
            });

            triggerNotificationSafely(held, NotificationEventType.PAYMENT_ON_HOLD);
            auditService.logAction(actor, "PAYMENT_ON_HOLD", "PAYMENT", paymentId.toString(), "SUCCESS", ip, assessment.getReasons());

            PaymentResponse response = PaymentResponse.fromEntity(held, fraudDto);
            saveIdempotency(effectiveIdempKey, req, response);
            return response;
        }

        // Execute Steps 3-6
        PaymentResponse result = executeFundsSagaSteps(paymentId, sagaId, fraudDto, actor, ip);
        saveIdempotency(effectiveIdempKey, req, result);
        return result;
    }

    private PaymentResponse executeFundsSagaSteps(UUID paymentId,
                                                  UUID sagaId,
                                                  FraudAssessmentResponse fraudDto,
                                                  String actor,
                                                  String ip) {
        Payment payment = paymentRepository.findById(paymentId).orElseThrow();
        BigDecimal amount = payment.getAmount().setScale(2, RoundingMode.HALF_UP);

        // STEP 3: Debit sender account
        TransactionResponse debitTxn;
        try {
            debitTxn = transactionService.withdraw(
                    payment.getSenderAccount().getId(),
                    new WithdrawRequest(amount,
                            payment.getPaymentMode() + " payment debit (" + payment.getPaymentReference() + ")",
                            payment.getPaymentReference() + "-DEBIT"),
                    null,
                    actor,
                    ip
            );

            sagaExecutor.runInNewTransaction(() -> {
                Payment p = paymentRepository.findByIdWithLock(paymentId).orElseThrow();
                p.setDebitTransactionId(debitTxn.id());
                p.setStatus(PaymentStatus.PROCESSING);
                paymentRepository.save(p);

                SagaTransaction saga = sagaTransactionRepository.findById(sagaId).orElseThrow();
                saga.recordStep("STEP_3_SENDER_DEBITED", SagaStatus.IN_PROGRESS);
                sagaTransactionRepository.save(saga);
            });
        } catch (Exception ex) {
            // Compensation for Step 3 failure: stop processing and mark FAILED
            Payment failed = sagaExecutor.executeInNewTransaction(() -> {
                Payment p = paymentRepository.findByIdWithLock(paymentId).orElseThrow();
                p.setStatus(PaymentStatus.FAILED);
                p.setFailureReason("Sender debit failed: " + ex.getMessage());
                p.setProcessedAt(Instant.now());
                Payment saved = paymentRepository.save(p);

                SagaTransaction saga = sagaTransactionRepository.findById(sagaId).orElseThrow();
                saga.recordStep("STEP_3_FAILED_STOPPED", SagaStatus.FAILED);
                saga.setFailureReason(p.getFailureReason());
                sagaTransactionRepository.save(saga);
                return hydratePayment(saved);
            });

            triggerNotificationSafely(failed, NotificationEventType.PAYMENT_FAILED);
            auditService.logAction(actor, "PAYMENT_FAILED", "PAYMENT", paymentId.toString(), "FAILURE", ip, failed.getFailureReason());
            return PaymentResponse.fromEntity(failed, fraudDto);
        }

        // NEFT batch mode: funds debited/reserved, queued in NEFT batch as PROCESSING
        if (payment.getPaymentMode() == PaymentMode.NEFT) {
            String batchId = "NEFT-BATCH-" + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
            String utr = "UTR-" + System.currentTimeMillis() + "-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
            Payment queued = sagaExecutor.executeInNewTransaction(() -> {
                Payment p = paymentRepository.findByIdWithLock(paymentId).orElseThrow();
                p.setStatus(PaymentStatus.PROCESSING);
                p.setNeftBatchId(batchId);
                p.setExternalReference(utr);
                Payment saved = paymentRepository.save(p);

                SagaTransaction saga = sagaTransactionRepository.findById(sagaId).orElseThrow();
                saga.recordStep("STEP_4_QUEUED_IN_NEFT_BATCH", SagaStatus.IN_PROGRESS);
                sagaTransactionRepository.save(saga);
                return hydratePayment(saved);
            });

            auditService.logAction(actor, "PAYMENT_NEFT_QUEUED", "PAYMENT", paymentId.toString(), "SUCCESS", ip,
                    "Queued in " + batchId + " UTR=" + utr);
            return PaymentResponse.fromEntity(queued, fraudDto);
        }

        // STEP 4 & 5: Credit receiver (IMPS / UPI) and record SUCCESS
        UUID creditTxnId = null;
        try {
            if (payment.getReceiverAccount() != null) {
                TransactionResponse creditTxn = transactionService.deposit(
                        payment.getReceiverAccount().getId(),
                        new DepositRequest(amount,
                                payment.getPaymentMode() + " payment credit (" + payment.getPaymentReference() + ")",
                                payment.getPaymentReference() + "-CREDIT"),
                        null,
                        actor,
                        ip
                );
                creditTxnId = creditTxn.id();
            }

            final UUID finalCreditTxnId = creditTxnId;
            final String railRef = generateRailReference(payment.getPaymentMode());
            Payment succeeded = sagaExecutor.executeInNewTransaction(() -> {
                Payment p = paymentRepository.findByIdWithLock(paymentId).orElseThrow();
                p.setCreditTransactionId(finalCreditTxnId);
                p.setExternalReference(railRef);
                p.setStatus(PaymentStatus.SUCCESS);
                p.setSettlementStatus(SettlementStatus.PENDING);
                p.setProcessedAt(Instant.now());
                Payment saved = paymentRepository.save(p);

                SagaTransaction saga = sagaTransactionRepository.findById(sagaId).orElseThrow();
                saga.recordStep("STEP_4_5_CREDITED_AND_COMPLETED", SagaStatus.COMPLETED);
                sagaTransactionRepository.save(saga);
                return hydratePayment(saved);
            });

            // STEP 6: Trigger notification safely without corrupting payment transaction
            triggerNotificationSafely(succeeded, NotificationEventType.PAYMENT_SUCCESS);
            auditService.logAction(actor, "PAYMENT_SUCCESS", "PAYMENT", paymentId.toString(), "SUCCESS", ip,
                    "Mode=" + payment.getPaymentMode() + ", Ref=" + railRef);

            return PaymentResponse.fromEntity(succeeded, fraudDto);

        } catch (Exception ex) {
            log.error("Payment Saga Step 4/5 failed for {}: {}. Reversing sender debit.", paymentId, ex.getMessage());
            Payment reversed = compensateSenderDebit(payment, creditTxnId, sagaId, ex.getMessage(), actor, ip);
            triggerNotificationSafely(reversed, NotificationEventType.PAYMENT_FAILED);
            return PaymentResponse.fromEntity(reversed, fraudDto);
        }
    }

    /**
     * Processes queued NEFT payments in PROCESSING status.
     */
    public List<PaymentResponse> processNeftBatch(String actor, String ip) {
        List<Payment> queuedPayments = paymentRepository.findByPaymentModeAndStatusOrderByCreatedAtAsc(
                PaymentMode.NEFT, PaymentStatus.PROCESSING);
        List<PaymentResponse> results = new ArrayList<>();

        for (Payment queued : queuedPayments) {
            UUID paymentId = queued.getId();
            UUID sagaId = queued.getSagaId();
            BigDecimal amount = queued.getAmount().setScale(2, RoundingMode.HALF_UP);
            UUID creditTxnId = null;

            try {
                if (queued.getReceiverAccount() != null) {
                    TransactionResponse creditTxn = transactionService.deposit(
                            queued.getReceiverAccount().getId(),
                            new DepositRequest(amount,
                                    "NEFT batch credit (" + queued.getPaymentReference() + ")",
                                    queued.getPaymentReference() + "-CREDIT"),
                            null,
                            actor,
                            ip
                    );
                    creditTxnId = creditTxn.id();
                }

                final UUID finalCreditTxnId = creditTxnId;
                Payment settled = sagaExecutor.executeInNewTransaction(() -> {
                    Payment p = paymentRepository.findByIdWithLock(paymentId).orElseThrow();
                    p.setCreditTransactionId(finalCreditTxnId);
                    p.setStatus(PaymentStatus.SUCCESS);
                    p.setProcessedAt(Instant.now());
                    Payment saved = paymentRepository.save(p);

                    if (sagaId != null) {
                        sagaTransactionRepository.findById(sagaId).ifPresent(saga -> {
                            saga.recordStep("NEFT_BATCH_COMPLETED", SagaStatus.COMPLETED);
                            sagaTransactionRepository.save(saga);
                        });
                    }
                    return hydratePayment(saved);
                });

                triggerNotificationSafely(settled, NotificationEventType.PAYMENT_SUCCESS);
                auditService.logAction(actor, "NEFT_BATCH_SETTLED", "PAYMENT", paymentId.toString(), "SUCCESS", ip,
                        "NEFT UTR=" + settled.getExternalReference());
                results.add(PaymentResponse.fromEntity(settled));

            } catch (Exception ex) {
                log.error("NEFT batch credit failed for {}: {}. Compensating sender debit.", paymentId, ex.getMessage());
                Payment reversed = compensateSenderDebit(queued, creditTxnId, sagaId, ex.getMessage(), actor, ip);
                triggerNotificationSafely(reversed, NotificationEventType.PAYMENT_FAILED);
                results.add(PaymentResponse.fromEntity(reversed));
            }
        }
        return results;
    }

    public PaymentResponse reviewHeldPayment(UUID paymentId, PaymentReviewRequest req, String actor, String ip) {
        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found with ID: " + paymentId));
        if (payment.getStatus() != PaymentStatus.ON_HOLD) {
            throw new PaymentProcessingException("Only ON_HOLD payments can be reviewed. Current status: " + payment.getStatus());
        }
        FraudAssessmentResponse fraudDto = fraudAssessmentRepository.findByPaymentId(paymentId)
                .map(FraudAssessmentResponse::fromEntity).orElse(null);

        if (req == null || !req.approve()) {
            Payment rejected = sagaExecutor.executeInNewTransaction(() -> {
                Payment p = paymentRepository.findByIdWithLock(paymentId).orElseThrow();
                p.setStatus(PaymentStatus.BLOCKED);
                p.setFailureReason(req != null && req.reason() != null ? req.reason() : "Rejected during manual fraud review");
                p.setProcessedAt(Instant.now());
                Payment saved = paymentRepository.save(p);
                if (p.getSagaId() != null) {
                    sagaTransactionRepository.findById(p.getSagaId()).ifPresent(saga -> {
                        saga.recordStep("MANUAL_REVIEW_REJECTED", SagaStatus.COMPLETED);
                        sagaTransactionRepository.save(saga);
                    });
                }
                return hydratePayment(saved);
            });
            triggerNotificationSafely(rejected, NotificationEventType.PAYMENT_BLOCKED);
            return PaymentResponse.fromEntity(rejected, fraudDto);
        }

        return executeFundsSagaSteps(paymentId, payment.getSagaId(), fraudDto, actor, ip);
    }

    private Payment compensateSenderDebit(Payment payment,
                                          UUID creditTxnId,
                                          UUID sagaId,
                                          String failureReason,
                                          String actor,
                                          String ip) {
        BigDecimal amount = payment.getAmount().setScale(2, RoundingMode.HALF_UP);
        UUID reversalTxnId = null;

        if (sagaId != null) {
            sagaExecutor.runInNewTransaction(() -> sagaTransactionRepository.findById(sagaId).ifPresent(saga -> {
                saga.recordStep("COMPENSATING_SENDER_DEBIT", SagaStatus.COMPENSATING);
                saga.setFailureReason(failureReason);
                sagaTransactionRepository.save(saga);
            }));
        }

        // If credit happened before Step 5 failed, reverse credit first
        if (creditTxnId != null && payment.getReceiverAccount() != null) {
            try {
                transactionService.withdraw(
                        payment.getReceiverAccount().getId(),
                        new WithdrawRequest(amount, "Compensation reversal for payment " + payment.getPaymentReference(),
                                payment.getPaymentReference() + "-REV-CREDIT"),
                        null, actor, ip);
            } catch (Exception compEx) {
                log.error("Failed to reverse receiver credit for payment {}: {}", payment.getId(), compEx.getMessage());
            }
        }

        // Refund sender debit
        try {
            TransactionResponse refund = transactionService.deposit(
                    payment.getSenderAccount().getId(),
                    new DepositRequest(amount,
                            "Saga compensation refund for failed payment " + payment.getPaymentReference(),
                            payment.getPaymentReference() + "-REFUND"),
                    null,
                    actor,
                    ip
            );
            reversalTxnId = refund.id();
        } catch (Exception refundEx) {
            log.error("Failed to refund sender debit for payment {}: {}", payment.getId(), refundEx.getMessage());
        }

        final UUID finalReversalId = reversalTxnId;
        Payment reversed = sagaExecutor.executeInNewTransaction(() -> {
            Payment p = paymentRepository.findByIdWithLock(payment.getId()).orElseThrow();
            p.setStatus(finalReversalId != null ? PaymentStatus.REVERSED : PaymentStatus.FAILED);
            p.setReversalTransactionId(finalReversalId);
            p.setFailureReason("Receiver credit failed and sender debit compensated: " + failureReason);
            p.setProcessedAt(Instant.now());
            Payment saved = paymentRepository.save(p);

            if (sagaId != null) {
                sagaTransactionRepository.findById(sagaId).ifPresent(saga -> {
                    saga.recordStep("COMPENSATED", SagaStatus.COMPENSATED);
                    sagaTransactionRepository.save(saga);
                });
            }
            return hydratePayment(saved);
        });

        auditService.logAction(actor, "PAYMENT_REVERSED", "PAYMENT", payment.getId().toString(), "FAILURE", ip,
                reversed.getFailureReason());
        return reversed;
    }

    private void triggerNotificationSafely(Payment payment, NotificationEventType eventType) {
        try {
            notificationService.notifyPaymentEvent(payment, eventType);
        } catch (Exception ex) {
            log.error("Notification failure suppressed for payment {}: {}", payment.getId(), ex.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public PaymentResponse getPaymentById(UUID id) {
        Payment payment = paymentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found with ID: " + id));
        FraudAssessmentResponse fa = fraudAssessmentRepository.findByPaymentId(id)
                .map(FraudAssessmentResponse::fromEntity).orElse(null);
        return PaymentResponse.fromEntity(payment, fa);
    }

    @Transactional(readOnly = true)
    public PaymentStatusResponse getPaymentStatus(UUID id) {
        Payment payment = paymentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found with ID: " + id));
        SagaTransaction saga = payment.getSagaId() != null
                ? sagaTransactionRepository.findById(payment.getSagaId()).orElse(null)
                : null;
        return PaymentStatusResponse.of(
                payment,
                saga != null ? saga.getStatus() : null,
                saga != null ? saga.getCurrentStep() : null
        );
    }

    @Transactional(readOnly = true)
    public Page<PaymentResponse> getPaymentHistory(UUID customerId, UUID accountId, Pageable pageable) {
        Page<Payment> page;
        if (customerId != null) {
            page = paymentRepository.findByCustomerIdOrderByCreatedAtDesc(customerId, pageable);
        } else if (accountId != null) {
            page = paymentRepository.findBySenderAccountIdOrderByCreatedAtDesc(accountId, pageable);
        } else {
            page = paymentRepository.findAllByOrderByCreatedAtDesc(pageable);
        }
        return page.map(p -> PaymentResponse.fromEntity(p, null));
    }

    private Account resolveReceiverAccount(InitiatePaymentRequest req, Beneficiary beneficiary) {
        if (req.receiverAccountId() != null) {
            return accountRepository.findById(req.receiverAccountId())
                    .orElseThrow(() -> new ResourceNotFoundException("Receiver account not found with ID: " + req.receiverAccountId()));
        }
        String accNum = req.receiverAccountNumber();
        if ((accNum == null || accNum.isBlank()) && beneficiary != null && beneficiary.getBeneficiaryType() == BeneficiaryType.BANK_ACCOUNT) {
            accNum = beneficiary.getAccountNumber();
        }
        if (accNum != null && !accNum.isBlank()) {
            return accountRepository.findByAccountNumber(accNum.trim()).orElse(null);
        }
        return null;
    }

    private String resolveReceiverAccountNumber(InitiatePaymentRequest req, Beneficiary beneficiary, Account receiverAccount) {
        if (receiverAccount != null) {
            return receiverAccount.getAccountNumber();
        }
        if (req.receiverAccountNumber() != null && !req.receiverAccountNumber().isBlank()) {
            return req.receiverAccountNumber().trim();
        }
        return beneficiary != null ? beneficiary.getAccountNumber() : null;
    }

    private String resolveReceiverIfsc(InitiatePaymentRequest req, Beneficiary beneficiary) {
        if (req.receiverIfsc() != null && !req.receiverIfsc().isBlank()) {
            return req.receiverIfsc().trim().toUpperCase();
        }
        return beneficiary != null ? beneficiary.getIfscCode() : null;
    }

    private String resolveReceiverUpi(InitiatePaymentRequest req, Beneficiary beneficiary) {
        if (req.receiverUpiId() != null && !req.receiverUpiId().isBlank()) {
            return req.receiverUpiId().trim().toLowerCase();
        }
        return beneficiary != null ? beneficiary.getUpiId() : null;
    }

    private void validateModeSpecificDetails(PaymentMode mode,
                                             Account receiverAccount,
                                             String receiverAccNum,
                                             String receiverIfsc,
                                             String receiverUpi,
                                             Beneficiary beneficiary) {
        if (mode == PaymentMode.UPI) {
            if (receiverUpi == null || !UPI_PATTERN.matcher(receiverUpi).matches()) {
                throw new IllegalArgumentException("Valid receiver UPI ID / VPA (e.g. user@bank) is required for UPI payments");
            }
            return;
        }

        // IMPS or NEFT
        if (receiverAccount == null) {
            if (receiverAccNum == null || receiverAccNum.isBlank()) {
                throw new IllegalArgumentException("Receiver account or verified beneficiary is required for " + mode + " payment");
            }
            if (receiverIfsc == null || !IFSC_PATTERN.matcher(receiverIfsc).matches()) {
                throw new IllegalArgumentException("Valid 11-character IFSC code is required for external " + mode + " payments");
            }
        }
        if (beneficiary != null && beneficiary.getBeneficiaryType() != BeneficiaryType.BANK_ACCOUNT) {
            throw new IllegalArgumentException("Selected beneficiary is not a bank account beneficiary for " + mode);
        }
    }

    private void validateAmount(BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new InvalidAmountException("Payment amount must be greater than zero");
        }
        if (amount.scale() > 2) {
            throw new InvalidAmountException("Payment amount cannot have more than 2 decimal places");
        }
    }

    private String generateRailReference(PaymentMode mode) {
        String prefix = switch (mode) {
            case IMPS -> "IMPS-RRN-";
            case NEFT -> "UTR-";
            case UPI -> "UPI-RRN-";
        };
        return prefix + System.currentTimeMillis() + "-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    }

    private Payment hydratePayment(Payment p) {
        if (p.getCustomer() != null) {
            p.getCustomer().getEmail();
            p.getCustomer().getPhoneNumber();
        }
        if (p.getSenderAccount() != null) {
            p.getSenderAccount().getAccountNumber();
        }
        if (p.getReceiverAccount() != null) {
            p.getReceiverAccount().getAccountNumber();
        }
        if (p.getBeneficiary() != null) {
            p.getBeneficiary().getId();
        }
        return p;
    }

    private void saveIdempotency(String key, InitiatePaymentRequest req, PaymentResponse response) {
        if (key != null && !key.isBlank()) {
            idempotencyService.saveRecord(key, req, 200, response);
        }
    }
}

