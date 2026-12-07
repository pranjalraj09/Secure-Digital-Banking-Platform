package com.fincore.nexus.controller;

import com.fincore.nexus.config.LoanProperties;
import com.fincore.nexus.dto.request.LoanApplicationRequest;
import com.fincore.nexus.dto.request.LoanDecisionRequest;
import com.fincore.nexus.dto.request.LoanDisbursementRequest;
import com.fincore.nexus.dto.request.UpdateCollectionStatusRequest;
import com.fincore.nexus.dto.response.CreditAssessmentResponse;
import com.fincore.nexus.dto.response.EmiBatchResultResponse;
import com.fincore.nexus.dto.response.LoanApplicationResponse;
import com.fincore.nexus.dto.response.LoanCollectionResponse;
import com.fincore.nexus.dto.response.LoanDisbursementResponse;
import com.fincore.nexus.dto.response.LoanInstallmentResponse;
import com.fincore.nexus.dto.response.LoanRepaymentScheduleResponse;
import com.fincore.nexus.dto.response.NpaRecordResponse;
import com.fincore.nexus.service.CreditAssessmentService;
import com.fincore.nexus.service.EmiCalculationService;
import com.fincore.nexus.service.EmiCollectionService;
import com.fincore.nexus.service.LoanDisbursementSagaService;
import com.fincore.nexus.service.LoanService;
import com.fincore.nexus.service.NpaClassificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/loans")
@Tag(name = "Loan Origination & Servicing", description = "Milestone 2: Loan origination, credit assessment, EMI scheduling, Saga disbursement, collections, and NPA classification")
public class LoanController {

    private final LoanService loanService;
    private final CreditAssessmentService creditAssessmentService;
    private final EmiCalculationService emiCalculationService;
    private final LoanDisbursementSagaService disbursementSagaService;
    private final EmiCollectionService emiCollectionService;
    private final NpaClassificationService npaClassificationService;
    private final LoanProperties loanProperties;

    public LoanController(LoanService loanService,
                          CreditAssessmentService creditAssessmentService,
                          EmiCalculationService emiCalculationService,
                          LoanDisbursementSagaService disbursementSagaService,
                          EmiCollectionService emiCollectionService,
                          NpaClassificationService npaClassificationService,
                          LoanProperties loanProperties) {
        this.loanService = loanService;
        this.creditAssessmentService = creditAssessmentService;
        this.emiCalculationService = emiCalculationService;
        this.disbursementSagaService = disbursementSagaService;
        this.emiCollectionService = emiCollectionService;
        this.npaClassificationService = npaClassificationService;
        this.loanProperties = loanProperties;
    }

    @PostMapping("/apply")
    @PreAuthorize("hasAnyRole('TELLER', 'ADMIN') or @accountSecurityService.isCustomerOwner(authentication, #req.customerId())")
    @Operation(summary = "Apply for Loan", description = "Submit a new loan application for an existing customer and active disbursement account")
    public ResponseEntity<LoanApplicationResponse> applyForLoan(
            @Valid @RequestBody LoanApplicationRequest req,
            Authentication auth,
            HttpServletRequest request) {
        String actor = auth != null ? auth.getName() : "SYSTEM";
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(loanService.applyForLoan(req, actor, request.getRemoteAddr()));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('TELLER', 'ADMIN', 'AUDITOR', 'MANAGER')")
    @Operation(summary = "List Loans", description = "List all loan applications with pagination")
    public ResponseEntity<Page<LoanApplicationResponse>> listLoans(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = PageRequest.of(page, size);
        return ResponseEntity.ok(loanService.listLoans(pageable));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('TELLER', 'ADMIN', 'AUDITOR', 'MANAGER') or @accountSecurityService.isLoanOwner(authentication, #id)")
    @Operation(summary = "Get Loan Details", description = "Retrieve loan application details by ID")
    public ResponseEntity<LoanApplicationResponse> getLoanById(@PathVariable UUID id) {
        return ResponseEntity.ok(loanService.getLoanById(id));
    }

    @GetMapping("/customer/{customerId}")
    @PreAuthorize("hasAnyRole('TELLER', 'ADMIN', 'AUDITOR', 'MANAGER' ) or @accountSecurityService.isCustomerOwner(authentication, #customerId)")
    @Operation(summary = "Get Customer Loans", description = "Retrieve all loan applications for a customer")
    public ResponseEntity<List<LoanApplicationResponse>> getLoansByCustomer(@PathVariable UUID customerId) {
        return ResponseEntity.ok(loanService.getLoansByCustomerId(customerId));
    }

    @PostMapping("/{id}/assess")
    @PreAuthorize("hasAnyRole('TELLER', 'ADMIN' , 'MANAGER') or @accountSecurityService.isLoanOwner(authentication, #id)")
    @Operation(summary = "Assess Loan Creditworthiness", description = "Generate simulated credit score (300-900) and evaluate eligibility")
    public ResponseEntity<CreditAssessmentResponse> assessLoan(
            @PathVariable UUID id,
            Authentication auth,
            HttpServletRequest request) {
        String actor = auth != null ? auth.getName() : "SYSTEM";
        return ResponseEntity.ok(creditAssessmentService.assessLoan(id, actor, request.getRemoteAddr()));
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAnyRole('TELLER', 'ADMIN', 'MANAGER')")
    @Operation(summary = "Approve Loan", description = "Approve an eligible loan application")
    public ResponseEntity<LoanApplicationResponse> approveLoan(
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) LoanDecisionRequest req,
            Authentication auth,
            HttpServletRequest request) {
        String actor = auth != null ? auth.getName() : "SYSTEM";
        return ResponseEntity.ok(loanService.approveLoan(id, req, actor, request.getRemoteAddr()));
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAnyRole('TELLER', 'ADMIN', 'MANAGER')")
    @Operation(summary = "Reject Loan", description = "Reject a loan application with reason")
    public ResponseEntity<LoanApplicationResponse> rejectLoan(
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) LoanDecisionRequest req,
            Authentication auth,
            HttpServletRequest request) {
        String actor = auth != null ? auth.getName() : "SYSTEM";
        return ResponseEntity.ok(loanService.rejectLoan(id, req, actor, request.getRemoteAddr()));
    }

    @PostMapping("/{id}/disburse")
    @PreAuthorize("hasAnyRole('TELLER', 'ADMIN' , 'MANAGER')")
    @Operation(summary = "Disburse Approved Loan (Saga)", description = "Execute idempotent Saga disbursement workflow with automatic compensation on failure")
    public ResponseEntity<LoanDisbursementResponse> disburseLoan(
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) LoanDisbursementRequest req,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            Authentication auth,
            HttpServletRequest request) {
        String actor = auth != null ? auth.getName() : "SYSTEM";
        return ResponseEntity.ok(disbursementSagaService.disburseLoan(id, req, idempotencyKey, actor, request.getRemoteAddr()));
    }

    @GetMapping("/{id}/emi-schedule")
    @PreAuthorize("hasAnyRole('TELLER', 'ADMIN', 'AUDITOR' , 'MANAGER') or @accountSecurityService.isLoanOwner(authentication, #id)")
    @Operation(summary = "Get Loan EMI Repayment Schedule", description = "Retrieve persisted monthly EMI schedule with principal, interest, and remaining balance")
    public ResponseEntity<LoanRepaymentScheduleResponse> getEmiSchedule(@PathVariable UUID id) {
        return ResponseEntity.ok(emiCalculationService.getScheduleByLoanId(id));
    }

    @PostMapping("/{id}/emi/{installmentId}/pay")
    @PreAuthorize("hasRole('CUSTOMER') and @accountSecurityService.isLoanOwner(authentication, #id)")
    @Operation(summary = "Pay Due EMI", description = "Collect the earliest due installment from the customer's disbursement account")
    public ResponseEntity<LoanInstallmentResponse> payDueInstallment(@PathVariable UUID id,
                                                                     @PathVariable UUID installmentId,
                                                                     Authentication auth,
                                                                     HttpServletRequest request) {
        return ResponseEntity.ok(emiCollectionService.payDueInstallment(id, installmentId, auth.getName(), request.getRemoteAddr()));
    }

    @GetMapping("/emi-preview")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Preview EMI Schedule", description = "Calculate EMI, total interest, total repayment, and amortization schedule preview")
    public ResponseEntity<LoanRepaymentScheduleResponse> previewEmiSchedule(
            @RequestParam BigDecimal principal,
            @RequestParam(required = false) BigDecimal annualInterestRate,
            @RequestParam int tenureMonths) {
        var credit = loanProperties.getCredit();
        BigDecimal rate = annualInterestRate == null ? credit.getBaseInterestRate() : annualInterestRate;
        if (principal.compareTo(credit.getMinAmount()) < 0 || principal.compareTo(credit.getMaxAmount()) > 0) {
            throw new IllegalArgumentException("Loan principal is outside the permitted range");
        }
        if (tenureMonths < credit.getMinTenureMonths() || tenureMonths > credit.getMaxTenureMonths() || tenureMonths > 360) {
            throw new IllegalArgumentException("Loan tenure is outside the permitted range");
        }
        if (rate.signum() < 0 || rate.compareTo(BigDecimal.valueOf(40)) > 0) {
            throw new IllegalArgumentException("Annual interest rate must be between 0 and 40 percent");
        }
        return ResponseEntity.ok(emiCalculationService.previewSchedule(principal, rate, tenureMonths, LocalDate.now()));
    }

    @PostMapping("/emi/process-due")
    @PreAuthorize("hasAnyRole('TELLER', 'ADMIN' , 'MANAGER')")
    @Operation(summary = "Process Due EMIs", description = "Trigger automatic EMI debit for installments due on or before the specified date")
    public ResponseEntity<EmiBatchResultResponse> processDueEmis(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate processDate,
            Authentication auth,
            HttpServletRequest request) {
        String actor = auth != null ? auth.getName() : "SYSTEM";
        return ResponseEntity.ok(emiCollectionService.processDueInstallments(processDate, actor, request.getRemoteAddr()));
    }

    @GetMapping("/overdue")
    @PreAuthorize("hasAnyRole('TELLER', 'ADMIN', 'AUDITOR' , 'MANAGER')")
    @Operation(summary = "List Overdue Collections", description = "List overdue loan installments and collection records")
    public ResponseEntity<List<LoanCollectionResponse>> getOverdueLoans() {
        return ResponseEntity.ok(emiCollectionService.listOverdueCollections());
    }

    @GetMapping("/overdue/customer/{customerId}")
    @PreAuthorize("hasAnyRole('TELLER', 'ADMIN', 'AUDITOR', 'MANAGER') or @accountSecurityService.isCustomerOwner(authentication, #customerId)")
    @Operation(summary = "Get Customer Overdue Loans", description = "View overdue loan installments and collection tracking for a customer")
    public ResponseEntity<List<LoanCollectionResponse>> getOverdueByCustomer(@PathVariable UUID customerId) {
        return ResponseEntity.ok(emiCollectionService.listOverdueByCustomer(customerId));
    }

    @PatchMapping("/collections/{collectionId}")
    @PreAuthorize("hasAnyRole('TELLER', 'ADMIN' , 'MANAGER')")
    @Operation(summary = "Update Collection Status", description = "Record collection follow-up status and remarks")
    public ResponseEntity<LoanCollectionResponse> updateCollectionStatus(
            @PathVariable UUID collectionId,
            @Valid @RequestBody UpdateCollectionStatusRequest req,
            Authentication auth,
            HttpServletRequest request) {
        String actor = auth != null ? auth.getName() : "SYSTEM";
        return ResponseEntity.ok(emiCollectionService.updateCollectionStatus(collectionId, req, actor, request.getRemoteAddr()));
    }

    @GetMapping("/npa")
    @PreAuthorize("hasAnyRole('TELLER', 'ADMIN', 'AUDITOR' , 'MANAGER')")
    @Operation(summary = "List NPA Loans", description = "Retrieve all loans classified as Non-Performing Assets (>90 days overdue)")
    public ResponseEntity<List<NpaRecordResponse>> getNpaLoans() {
        return ResponseEntity.ok(npaClassificationService.getAllNpaLoans());
    }

    @PostMapping("/npa/classify")
    @PreAuthorize("hasAnyRole('TELLER', 'ADMIN' ,'MANAGER')")
    @Operation(summary = "Run NPA Classification", description = "Evaluate disbursed loans overdue >90 days and classify eligible loans as NPA")
    public ResponseEntity<List<NpaRecordResponse>> runNpaClassification(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate referenceDate,
            Authentication auth,
            HttpServletRequest request) {
        String actor = auth != null ? auth.getName() : "SYSTEM";
        return ResponseEntity.ok(npaClassificationService.classifyOverdueLoans(referenceDate, actor, request.getRemoteAddr()));
    }
}

