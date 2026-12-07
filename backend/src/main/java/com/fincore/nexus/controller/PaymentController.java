package com.fincore.nexus.controller;

import com.fincore.nexus.dto.request.InitiatePaymentRequest;
import com.fincore.nexus.dto.request.PaymentReviewRequest;
import com.fincore.nexus.dto.response.FraudAssessmentResponse;
import com.fincore.nexus.dto.response.PaymentResponse;
import com.fincore.nexus.dto.response.PaymentStatusResponse;
import com.fincore.nexus.security.AccountSecurityService;
import com.fincore.nexus.service.FraudDetectionService;
import com.fincore.nexus.service.PaymentSagaService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/payments")
@Tag(name = "Payment Services (IMPS / NEFT / UPI)", description = "Milestone 3: Saga-orchestrated payments, fraud detection, NEFT batching, and status tracking")
public class PaymentController {

    private final PaymentSagaService paymentSagaService;
    private final FraudDetectionService fraudDetectionService;
    private final AccountSecurityService accountSecurityService;

    public PaymentController(PaymentSagaService paymentSagaService,
                             FraudDetectionService fraudDetectionService,
                             AccountSecurityService accountSecurityService) {
        this.paymentSagaService = paymentSagaService;
        this.fraudDetectionService = fraudDetectionService;
        this.accountSecurityService = accountSecurityService;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('TELLER', 'ADMIN', 'MANAGER') or @accountSecurityService.isAccountOwner(authentication, #req.senderAccountId())")
    @Operation(summary = "Initiate Payment", description = "Execute IMPS, NEFT, or UPI payment through the Payment Saga with fraud check and notifications")
    public ResponseEntity<PaymentResponse> initiatePayment(
            @Valid @RequestBody InitiatePaymentRequest req,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            Authentication auth,
            HttpServletRequest request) {
        String actor = auth != null ? auth.getName() : "SYSTEM";
        return ResponseEntity.ok(paymentSagaService.initiatePayment(req, idempotencyKey, actor, request.getRemoteAddr()));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('TELLER', 'ADMIN', 'AUDITOR', 'MANAGER') or @accountSecurityService.isPaymentOwner(authentication, #id)")
    @Operation(summary = "Get Payment Details", description = "Retrieve payment details including fraud assessment")
    public ResponseEntity<PaymentResponse> getPaymentById(@PathVariable UUID id) {
        return ResponseEntity.ok(paymentSagaService.getPaymentById(id));
    }

    @GetMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('TELLER', 'ADMIN', 'AUDITOR','MANAGER') or @accountSecurityService.isPaymentOwner(authentication, #id)")
    @Operation(summary = "Get Payment Status", description = "Check payment and Saga execution status")
    public ResponseEntity<PaymentStatusResponse> getPaymentStatus(@PathVariable UUID id) {
        return ResponseEntity.ok(paymentSagaService.getPaymentStatus(id));
    }

    @GetMapping("/{id}/fraud-assessment")
    @PreAuthorize("hasAnyRole('TELLER', 'ADMIN', 'AUDITOR','MANAGER') or @accountSecurityService.isPaymentOwner(authentication, #id)")
    @Operation(summary = "Get Payment Fraud Assessment", description = "Retrieve risk score, risk decision, and reasons for the payment")
    public ResponseEntity<FraudAssessmentResponse> getFraudAssessment(@PathVariable UUID id) {
        return ResponseEntity.ok(fraudDetectionService.getByPaymentId(id));
    }

    @GetMapping("/history")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Get Payment History", description = "Retrieve paginated payment history filtered by customer or account")
    public ResponseEntity<Page<PaymentResponse>> getPaymentHistory(
            @RequestParam(required = false) UUID customerId,
            @RequestParam(required = false) UUID accountId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Authentication auth) {
        UUID effectiveCustomerId = customerId;
        if (!accountSecurityService.isStaff(auth)) {
            if (accountId != null) {
                if (!accountSecurityService.isAccountOwner(auth, accountId)) {
                    throw new AccessDeniedException("Cannot view payment history for another customer's account");
                }
            } else {
                UUID resolved = accountSecurityService.resolveCustomerId(auth)
                        .orElseThrow(() -> new AccessDeniedException("Cannot resolve customer identity"));
                if (customerId != null && !customerId.equals(resolved)) {
                    throw new AccessDeniedException("Cannot view payment history for another customer");
                }
                effectiveCustomerId = resolved;
            }
        }
        Pageable pageable = PageRequest.of(page, size);
        return ResponseEntity.ok(paymentSagaService.getPaymentHistory(effectiveCustomerId, accountId, pageable));
    }

    @PostMapping("/{id}/review")
    @PreAuthorize("hasAnyRole('TELLER', 'ADMIN','MANAGER')")
    @Operation(summary = "Review Held Payment", description = "Approve or reject an ON_HOLD payment after fraud review")
    public ResponseEntity<PaymentResponse> reviewHeldPayment(
            @PathVariable UUID id,
            @Valid @RequestBody PaymentReviewRequest req,
            Authentication auth,
            HttpServletRequest request) {
        String actor = auth != null ? auth.getName() : "SYSTEM";
        return ResponseEntity.ok(paymentSagaService.reviewHeldPayment(id, req, actor, request.getRemoteAddr()));
    }

    @PostMapping("/neft/process-batch")
    @PreAuthorize("hasAnyRole('TELLER', 'ADMIN','MANAGER')")
    @Operation(summary = "Process NEFT Batch", description = "Trigger simulated NEFT batch processing for queued PROCESSING payments")
    public ResponseEntity<List<PaymentResponse>> processNeftBatch(Authentication auth, HttpServletRequest request) {
        String actor = auth != null ? auth.getName() : "SYSTEM";
        return ResponseEntity.ok(paymentSagaService.processNeftBatch(actor, request.getRemoteAddr()));
    }
}

