package com.fincore.nexus;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.fincore.nexus.dto.request.DepositRequest;
import com.fincore.nexus.dto.request.InitiatePaymentRequest;
import com.fincore.nexus.dto.request.WithdrawRequest;
import com.fincore.nexus.dto.response.PaymentResponse;
import com.fincore.nexus.dto.response.TransactionResponse;
import com.fincore.nexus.entity.Account;
import com.fincore.nexus.entity.AccountStatus;
import com.fincore.nexus.entity.AccountType;
import com.fincore.nexus.entity.Customer;
import com.fincore.nexus.entity.FraudAssessment;
import com.fincore.nexus.entity.FraudRiskDecision;
import com.fincore.nexus.entity.FraudRiskLevel;
import com.fincore.nexus.entity.IdempotencyRecord;
import com.fincore.nexus.entity.NotificationEventType;
import com.fincore.nexus.entity.Payment;
import com.fincore.nexus.entity.PaymentMode;
import com.fincore.nexus.entity.PaymentStatus;
import com.fincore.nexus.entity.SagaStatus;
import com.fincore.nexus.entity.SagaTransaction;
import com.fincore.nexus.entity.TransactionStatus;
import com.fincore.nexus.entity.TransactionType;
import com.fincore.nexus.exception.AccountFrozenException;
import com.fincore.nexus.repository.AccountRepository;
import com.fincore.nexus.repository.BeneficiaryRepository;
import com.fincore.nexus.repository.FraudAssessmentRepository;
import com.fincore.nexus.repository.PaymentRepository;
import com.fincore.nexus.repository.SagaTransactionRepository;
import com.fincore.nexus.service.AuditService;
import com.fincore.nexus.service.FraudDetectionService;
import com.fincore.nexus.service.IdempotencyService;
import com.fincore.nexus.service.NotificationService;
import com.fincore.nexus.service.PaymentSagaService;
import com.fincore.nexus.service.SagaExecutor;
import com.fincore.nexus.service.TransactionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentSagaServiceTest {

    @Mock
    private PaymentRepository paymentRepository;
    @Mock
    private AccountRepository accountRepository;
    @Mock
    private BeneficiaryRepository beneficiaryRepository;
    @Mock
    private FraudAssessmentRepository fraudAssessmentRepository;
    @Mock
    private SagaTransactionRepository sagaTransactionRepository;
    @Mock
    private FraudDetectionService fraudDetectionService;
    @Mock
    private TransactionService transactionService;
    @Mock
    private NotificationService notificationService;
    @Mock
    private IdempotencyService idempotencyService;
    @Mock
    private AuditService auditService;

    private PaymentSagaService paymentSagaService;
    private ObjectMapper objectMapper;

    private Customer senderCustomer;
    private Account senderAccount;
    private Account receiverAccount;

    private final Map<UUID, Payment> paymentStore = new ConcurrentHashMap<>();
    private final Map<UUID, SagaTransaction> sagaStore = new ConcurrentHashMap<>();

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
        paymentSagaService = new PaymentSagaService(
                paymentRepository, accountRepository, beneficiaryRepository,
                fraudAssessmentRepository, sagaTransactionRepository,
                fraudDetectionService, transactionService, notificationService,
                idempotencyService, auditService, new SagaExecutor(), objectMapper);

        senderCustomer = new Customer(UUID.randomUUID(), "Alice", "Sender", "alice@bank.com", "+1-555-1000",
                null, null, null, null, null, "USA");
        senderAccount = new Account(UUID.randomUUID(), "1111-2222-3333", senderCustomer, AccountType.CHECKING, "USD",
                BigDecimal.valueOf(10000.00));
        senderAccount.setStatus(AccountStatus.ACTIVE);

        Customer receiverCustomer = new Customer(UUID.randomUUID(), "Bob", "Receiver", "bob@bank.com", "+1-555-2000",
                null, null, null, null, null, "USA");
        receiverAccount = new Account(UUID.randomUUID(), "4444-5555-6666", receiverCustomer, AccountType.SAVINGS, "USD",
                BigDecimal.valueOf(1000.00));
        receiverAccount.setStatus(AccountStatus.ACTIVE);

        lenient().when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> {
            Payment p = inv.getArgument(0);
            paymentStore.put(p.getId(), p);
            return p;
        });
        lenient().when(paymentRepository.findById(any(UUID.class))).thenAnswer(inv ->
                Optional.ofNullable(paymentStore.get(inv.getArgument(0))));
        lenient().when(paymentRepository.findByIdWithLock(any(UUID.class))).thenAnswer(inv ->
                Optional.ofNullable(paymentStore.get(inv.getArgument(0))));

        lenient().when(sagaTransactionRepository.save(any(SagaTransaction.class))).thenAnswer(inv -> {
            SagaTransaction s = inv.getArgument(0);
            sagaStore.put(s.getId(), s);
            return s;
        });
        lenient().when(sagaTransactionRepository.findById(any(UUID.class))).thenAnswer(inv ->
                Optional.ofNullable(sagaStore.get(inv.getArgument(0))));
    }

    private void mockLowRiskFraud() {
        when(fraudDetectionService.evaluateAndSave(any(Payment.class), any())).thenAnswer(inv -> {
            Payment p = inv.getArgument(0);
            FraudAssessment fa = new FraudAssessment();
            fa.setId(UUID.randomUUID());
            fa.setPayment(p);
            fa.setCustomer(p.getCustomer());
            fa.setRiskScore(10);
            fa.setRiskLevel(FraudRiskLevel.LOW);
            fa.setDecision(FraudRiskDecision.ALLOW);
            fa.setReasons("Normal transaction");
            return fa;
        });
    }

    @Test
    @DisplayName("IMPS: Should execute immediate debit, credit, Saga completion, and notification")
    void testImpsPaymentSuccessSaga() {
        mockLowRiskFraud();
        when(accountRepository.findById(senderAccount.getId())).thenReturn(Optional.of(senderAccount));
        when(accountRepository.findById(receiverAccount.getId())).thenReturn(Optional.of(receiverAccount));

        UUID debitTxnId = UUID.randomUUID();
        UUID creditTxnId = UUID.randomUUID();
        when(transactionService.withdraw(eq(senderAccount.getId()), any(WithdrawRequest.class), any(), any(), any()))
                .thenReturn(new TransactionResponse(debitTxnId, senderAccount.getId(), senderAccount.getAccountNumber(),
                        TransactionType.WITHDRAWAL, BigDecimal.valueOf(500), BigDecimal.valueOf(10000),
                        BigDecimal.valueOf(9500), TransactionStatus.COMPLETED, "Debit", "DR", null, Instant.now()));
        when(transactionService.deposit(eq(receiverAccount.getId()), any(DepositRequest.class), any(), any(), any()))
                .thenReturn(new TransactionResponse(creditTxnId, receiverAccount.getId(), receiverAccount.getAccountNumber(),
                        TransactionType.DEPOSIT, BigDecimal.valueOf(500), BigDecimal.valueOf(1000),
                        BigDecimal.valueOf(1500), TransactionStatus.COMPLETED, "Credit", "CR", null, Instant.now()));

        InitiatePaymentRequest req = new InitiatePaymentRequest(
                senderAccount.getId(), receiverAccount.getId(), null, null, null, null,
                PaymentMode.IMPS, BigDecimal.valueOf(500.00), "USD", "IMPS transfer");

        PaymentResponse resp = paymentSagaService.initiatePayment(req, "PAY-IDEMP-1", "alice@bank.com", "127.0.0.1");

        assertThat(resp.status()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(resp.paymentMode()).isEqualTo(PaymentMode.IMPS);
        assertThat(resp.externalReference()).startsWith("IMPS-RRN-");
        assertThat(resp.debitTransactionId()).isEqualTo(debitTxnId);
        assertThat(resp.creditTransactionId()).isEqualTo(creditTxnId);
        assertThat(sagaStore.get(resp.sagaId()).getStatus()).isEqualTo(SagaStatus.COMPLETED);
        verify(notificationService).notifyPaymentEvent(any(Payment.class), eq(NotificationEventType.PAYMENT_SUCCESS));
    }

    @Test
    @DisplayName("NEFT: Should queue as PROCESSING with batch ID and complete on NEFT batch processing")
    void testNeftPaymentAndBatchProcessing() {
        mockLowRiskFraud();
        when(accountRepository.findById(senderAccount.getId())).thenReturn(Optional.of(senderAccount));
        when(accountRepository.findById(receiverAccount.getId())).thenReturn(Optional.of(receiverAccount));

        UUID debitTxnId = UUID.randomUUID();
        UUID creditTxnId = UUID.randomUUID();
        when(transactionService.withdraw(eq(senderAccount.getId()), any(WithdrawRequest.class), any(), any(), any()))
                .thenReturn(new TransactionResponse(debitTxnId, senderAccount.getId(), senderAccount.getAccountNumber(),
                        TransactionType.WITHDRAWAL, BigDecimal.valueOf(750), BigDecimal.valueOf(10000),
                        BigDecimal.valueOf(9250), TransactionStatus.COMPLETED, "NEFT Debit", "DR", null, Instant.now()));

        InitiatePaymentRequest req = new InitiatePaymentRequest(
                senderAccount.getId(), receiverAccount.getId(), null, null, null, null,
                PaymentMode.NEFT, BigDecimal.valueOf(750.00), "USD", "NEFT batch transfer");

        PaymentResponse queued = paymentSagaService.initiatePayment(req, "NEFT-KEY-1", "alice", "127.0.0.1");

        assertThat(queued.status()).isEqualTo(PaymentStatus.PROCESSING);
        assertThat(queued.neftBatchId()).startsWith("NEFT-BATCH-");
        assertThat(queued.externalReference()).startsWith("UTR-");

        // Now run NEFT batch processor
        when(paymentRepository.findByPaymentModeAndStatusOrderByCreatedAtAsc(PaymentMode.NEFT, PaymentStatus.PROCESSING))
                .thenReturn(List.of(paymentStore.get(queued.id())));
        when(transactionService.deposit(eq(receiverAccount.getId()), any(DepositRequest.class), any(), any(), any()))
                .thenReturn(new TransactionResponse(creditTxnId, receiverAccount.getId(), receiverAccount.getAccountNumber(),
                        TransactionType.DEPOSIT, BigDecimal.valueOf(750), BigDecimal.valueOf(1000),
                        BigDecimal.valueOf(1750), TransactionStatus.COMPLETED, "NEFT Credit", "CR", null, Instant.now()));

        List<PaymentResponse> settled = paymentSagaService.processNeftBatch("SYSTEM", "127.0.0.1");

        assertThat(settled).hasSize(1);
        assertThat(settled.get(0).status()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(settled.get(0).creditTransactionId()).isEqualTo(creditTxnId);
    }

    @Test
    @DisplayName("UPI: Should validate VPA and process simulated UPI payment")
    void testUpiPaymentSuccess() {
        mockLowRiskFraud();
        when(accountRepository.findById(senderAccount.getId())).thenReturn(Optional.of(senderAccount));
        when(transactionService.withdraw(eq(senderAccount.getId()), any(WithdrawRequest.class), any(), any(), any()))
                .thenReturn(new TransactionResponse(UUID.randomUUID(), senderAccount.getId(), senderAccount.getAccountNumber(),
                        TransactionType.WITHDRAWAL, BigDecimal.valueOf(120), BigDecimal.valueOf(10000),
                        BigDecimal.valueOf(9880), TransactionStatus.COMPLETED, "UPI Debit", "DR", null, Instant.now()));

        InitiatePaymentRequest req = new InitiatePaymentRequest(
                senderAccount.getId(), null, null, null, "merchant@okicici", null,
                PaymentMode.UPI, BigDecimal.valueOf(120.00), "USD", "Merchant UPI");

        PaymentResponse resp = paymentSagaService.initiatePayment(req, "UPI-KEY-1", "alice", "127.0.0.1");

        assertThat(resp.status()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(resp.paymentMode()).isEqualTo(PaymentMode.UPI);
        assertThat(resp.receiverUpiId()).isEqualTo("merchant@okicici");
        assertThat(resp.externalReference()).startsWith("UPI-RRN-");
    }

    @Test
    @DisplayName("Should compensate/refund sender debit when receiver credit fails")
    void testFailedCreditTriggersDebitCompensation() {
        mockLowRiskFraud();
        when(accountRepository.findById(senderAccount.getId())).thenReturn(Optional.of(senderAccount));
        when(accountRepository.findById(receiverAccount.getId())).thenReturn(Optional.of(receiverAccount));

        UUID debitTxnId = UUID.randomUUID();
        UUID refundTxnId = UUID.randomUUID();
        when(transactionService.withdraw(eq(senderAccount.getId()), any(WithdrawRequest.class), any(), any(), any()))
                .thenReturn(new TransactionResponse(debitTxnId, senderAccount.getId(), senderAccount.getAccountNumber(),
                        TransactionType.WITHDRAWAL, BigDecimal.valueOf(400), BigDecimal.valueOf(10000),
                        BigDecimal.valueOf(9600), TransactionStatus.COMPLETED, "Debit", "DR", null, Instant.now()));

        // Receiver credit fails
        when(transactionService.deposit(eq(receiverAccount.getId()), any(DepositRequest.class), any(), any(), any()))
                .thenThrow(new AccountFrozenException("Receiver account is frozen"));

        // Compensation refunds sender
        when(transactionService.deposit(eq(senderAccount.getId()), any(DepositRequest.class), any(), any(), any()))
                .thenReturn(new TransactionResponse(refundTxnId, senderAccount.getId(), senderAccount.getAccountNumber(),
                        TransactionType.DEPOSIT, BigDecimal.valueOf(400), BigDecimal.valueOf(9600),
                        BigDecimal.valueOf(10000), TransactionStatus.COMPLETED, "Refund", "REF", null, Instant.now()));

        InitiatePaymentRequest req = new InitiatePaymentRequest(
                senderAccount.getId(), receiverAccount.getId(), null, null, null, null,
                PaymentMode.IMPS, BigDecimal.valueOf(400.00), "USD", "Frozen receiver test");

        PaymentResponse resp = paymentSagaService.initiatePayment(req, "COMP-KEY-1", "alice", "127.0.0.1");

        assertThat(resp.status()).isEqualTo(PaymentStatus.REVERSED);
        assertThat(resp.reversalTransactionId()).isEqualTo(refundTxnId);
        assertThat(sagaStore.get(resp.sagaId()).getStatus()).isEqualTo(SagaStatus.COMPENSATED);
        verify(transactionService).deposit(eq(senderAccount.getId()), any(DepositRequest.class), any(), any(), any());
        verify(notificationService).notifyPaymentEvent(any(Payment.class), eq(NotificationEventType.PAYMENT_FAILED));
    }

    @Test
    @DisplayName("Idempotency: Should return cached payment response without re-executing debit")
    void testPaymentIdempotency() throws Exception {
        PaymentResponse cachedResp = new PaymentResponse(
                UUID.randomUUID(), "PAY-CACHED", "IDEMP-123", senderCustomer.getId(),
                senderAccount.getId(), senderAccount.getAccountNumber(), receiverAccount.getId(),
                receiverAccount.getAccountNumber(), null, null, null, PaymentMode.IMPS,
                BigDecimal.valueOf(250.00), "USD", PaymentStatus.SUCCESS, "Cached",
                "IMPS-RRN-1", null, null, UUID.randomUUID(), UUID.randomUUID(), null,
                UUID.randomUUID(), null, null, Instant.now(), Instant.now());

        IdempotencyRecord record = new IdempotencyRecord("IDEMP-123", "hash", 200,
                objectMapper.writeValueAsString(cachedResp));

        when(idempotencyService.getRecord("IDEMP-123")).thenReturn(Optional.of(record));

        InitiatePaymentRequest req = new InitiatePaymentRequest(
                senderAccount.getId(), receiverAccount.getId(), null, null, null, null,
                PaymentMode.IMPS, BigDecimal.valueOf(250.00), "USD", "Cached");

        PaymentResponse resp = paymentSagaService.initiatePayment(req, "IDEMP-123", "alice", "127.0.0.1");

        assertThat(resp.paymentReference()).isEqualTo("PAY-CACHED");
        verify(transactionService, never()).withdraw(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("Notification failure must NOT corrupt committed SUCCESS payment")
    void testNotificationFailurePreservesSuccessPayment() {
        mockLowRiskFraud();
        when(accountRepository.findById(senderAccount.getId())).thenReturn(Optional.of(senderAccount));
        when(transactionService.withdraw(eq(senderAccount.getId()), any(WithdrawRequest.class), any(), any(), any()))
                .thenReturn(new TransactionResponse(UUID.randomUUID(), senderAccount.getId(), senderAccount.getAccountNumber(),
                        TransactionType.WITHDRAWAL, BigDecimal.valueOf(99), BigDecimal.valueOf(10000),
                        BigDecimal.valueOf(9901), TransactionStatus.COMPLETED, "UPI", "DR", null, Instant.now()));

        doThrow(new RuntimeException("SMTP server unreachable"))
                .when(notificationService).notifyPaymentEvent(any(), any());

        InitiatePaymentRequest req = new InitiatePaymentRequest(
                senderAccount.getId(), null, null, null, "friend@upi", null,
                PaymentMode.UPI, BigDecimal.valueOf(99.00), "USD", "Gift");

        PaymentResponse resp = paymentSagaService.initiatePayment(req, "NOTIF-FAIL-1", "alice", "127.0.0.1");

        assertThat(resp.status()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(sagaStore.get(resp.sagaId()).getStatus()).isEqualTo(SagaStatus.COMPLETED);
    }
}

