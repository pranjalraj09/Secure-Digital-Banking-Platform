package com.fincore.nexus.controller;

import com.fincore.nexus.dto.request.CreateBeneficiaryRequest;
import com.fincore.nexus.dto.request.VerifyBeneficiaryRequest;
import com.fincore.nexus.dto.response.BeneficiaryResponse;
import com.fincore.nexus.security.AccountSecurityService;
import com.fincore.nexus.service.BeneficiaryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/beneficiaries")
@Tag(name = "Beneficiary Management", description = "Milestone 3: Manage and verify bank account and UPI beneficiaries with ownership enforcement")
public class BeneficiaryController {

    private final BeneficiaryService beneficiaryService;
    private final AccountSecurityService accountSecurityService;

    public BeneficiaryController(BeneficiaryService beneficiaryService,
                                 AccountSecurityService accountSecurityService) {
        this.beneficiaryService = beneficiaryService;
        this.accountSecurityService = accountSecurityService;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('TELLER', 'ADMIN') or @accountSecurityService.isCustomerOwner(authentication, #req.customerId())")
    @Operation(summary = "Add Beneficiary", description = "Register a new bank account (account number + IFSC) or UPI beneficiary")
    public ResponseEntity<BeneficiaryResponse> addBeneficiary(
            @Valid @RequestBody CreateBeneficiaryRequest req,
            Authentication auth,
            HttpServletRequest request) {
        String actor = auth != null ? auth.getName() : "SYSTEM";
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(beneficiaryService.addBeneficiary(req, actor, request.getRemoteAddr()));
    }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "List Customer Beneficiaries", description = "List beneficiaries for the specified or authenticated customer")
    public ResponseEntity<List<BeneficiaryResponse>> listBeneficiaries(
            @RequestParam(required = false) UUID customerId,
            Authentication auth) {
        UUID effectiveCustomerId = customerId;
        if (!accountSecurityService.isStaff(auth)) {
            UUID resolved = accountSecurityService.resolveCustomerId(auth)
                    .orElseThrow(() -> new AccessDeniedException("Cannot resolve customer identity"));
            if (customerId != null && !customerId.equals(resolved)) {
                throw new AccessDeniedException("Cannot access another customer's beneficiaries");
            }
            effectiveCustomerId = resolved;
        } else if (effectiveCustomerId == null) {
            throw new IllegalArgumentException("customerId query parameter is required for staff queries");
        }
        return ResponseEntity.ok(beneficiaryService.listByCustomer(effectiveCustomerId));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('TELLER', 'ADMIN', 'AUDITOR') or @accountSecurityService.isBeneficiaryOwner(authentication, #id)")
    @Operation(summary = "Get Beneficiary", description = "Retrieve beneficiary details by ID")
    public ResponseEntity<BeneficiaryResponse> getBeneficiary(@PathVariable UUID id) {
        return ResponseEntity.ok(beneficiaryService.getById(id));
    }

    @PostMapping("/{id}/verify")
    @PreAuthorize("hasAnyRole('TELLER', 'ADMIN') or @accountSecurityService.isBeneficiaryOwner(authentication, #id)")
    @Operation(summary = "Verify Beneficiary", description = "Validate and verify beneficiary account/IFSC or UPI details")
    public ResponseEntity<BeneficiaryResponse> verifyBeneficiary(
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) VerifyBeneficiaryRequest req,
            Authentication auth,
            HttpServletRequest request) {
        String actor = auth != null ? auth.getName() : "SYSTEM";
        return ResponseEntity.ok(beneficiaryService.verifyBeneficiary(id, req, actor, request.getRemoteAddr()));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('TELLER', 'ADMIN') or @accountSecurityService.isBeneficiaryOwner(authentication, #id)")
    @Operation(summary = "Delete Beneficiary", description = "Remove a beneficiary belonging to the customer")
    public ResponseEntity<Void> deleteBeneficiary(
            @PathVariable UUID id,
            Authentication auth,
            HttpServletRequest request) {
        String actor = auth != null ? auth.getName() : "SYSTEM";
        beneficiaryService.deleteBeneficiary(id, actor, request.getRemoteAddr());
        return ResponseEntity.noContent().build();
    }
}

