package com.fincore.nexus.controller;

import com.fincore.nexus.dto.response.ReconciliationRecordResponse;
import com.fincore.nexus.dto.response.SettlementResponse;
import com.fincore.nexus.service.SettlementService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.UUID;

@RestController
@RequestMapping("/api/settlements")
@Tag(name = "Settlement & Reconciliation", description = "Milestone 3: T+0 same-day settlement engine and reconciliation reports")
public class SettlementController {

    private final SettlementService settlementService;

    public SettlementController(SettlementService settlementService) {
        this.settlementService = settlementService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('TELLER', 'ADMIN', 'AUDITOR','MANAGER')")
    @Operation(summary = "List Settlements", description = "List T+0 settlement batches")
    public ResponseEntity<Page<SettlementResponse>> listSettlements(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = PageRequest.of(page, size);
        return ResponseEntity.ok(settlementService.listSettlements(pageable));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('TELLER', 'ADMIN', 'AUDITOR','MANAGER')")
    @Operation(summary = "Get Settlement Details", description = "Retrieve settlement batch with debit and credit entries")
    public ResponseEntity<SettlementResponse> getSettlementById(@PathVariable UUID id) {
        return ResponseEntity.ok(settlementService.getSettlementById(id));
    }

    @PostMapping("/process")
    @PreAuthorize("hasAnyRole('ADMIN', 'TELLER','MANAGER')")
    @Operation(summary = "Run T+0 Settlement", description = "Execute T+0 same-day settlement for eligible successful payments")
    public ResponseEntity<SettlementResponse> runT0Settlement(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate settlementDate,
            Authentication auth,
            HttpServletRequest request) {
        String actor = auth != null ? auth.getName() : "SYSTEM";
        return ResponseEntity.ok(settlementService.runT0Settlement(settlementDate, actor, request.getRemoteAddr()));
    }

    @PostMapping("/reconcile")
    @PreAuthorize("hasAnyRole('ADMIN', 'TELLER', 'AUDITOR','MANAGER')")
    @Operation(summary = "Run Settlement Reconciliation", description = "Compare payment transactions, settlement records, debit and credit entries")
    public ResponseEntity<ReconciliationRecordResponse> reconcile(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate reconciliationDate,
            Authentication auth,
            HttpServletRequest request) {
        String actor = auth != null ? auth.getName() : "SYSTEM";
        return ResponseEntity.ok(settlementService.reconcile(reconciliationDate, actor, request.getRemoteAddr()));
    }

    @GetMapping("/reconciliation-report")
    @PreAuthorize("hasAnyRole('TELLER', 'ADMIN', 'AUDITOR','MANAGER')")
    @Operation(summary = "Get Reconciliation Reports", description = "Retrieve paginated reconciliation audit reports")
    public ResponseEntity<Page<ReconciliationRecordResponse>> getReconciliationReport(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = PageRequest.of(page, size);
        return ResponseEntity.ok(settlementService.getReconciliationReports(pageable));
    }
}

