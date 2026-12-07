package com.fincore.nexus.controller;

import com.fincore.nexus.dto.response.NotificationResponse;
import com.fincore.nexus.security.AccountSecurityService;
import com.fincore.nexus.service.NotificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/notifications")
@Tag(name = "Notifications", description = "Milestone 3: View email/SMS notification history and retry failed notifications")
public class NotificationController {

    private final NotificationService notificationService;
    private final AccountSecurityService accountSecurityService;

    public NotificationController(NotificationService notificationService,
                                  AccountSecurityService accountSecurityService) {
        this.notificationService = notificationService;
        this.accountSecurityService = accountSecurityService;
    }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "List Notifications", description = "List email and SMS notification history")
    public ResponseEntity<Page<NotificationResponse>> listNotifications(
            @RequestParam(required = false) UUID customerId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Authentication auth) {
        UUID effectiveCustomerId = customerId;
        if (!accountSecurityService.isStaff(auth)) {
            UUID resolved = accountSecurityService.resolveCustomerId(auth)
                    .orElseThrow(() -> new AccessDeniedException("Cannot resolve customer identity"));
            if (customerId != null && !customerId.equals(resolved)) {
                throw new AccessDeniedException("Cannot access another customer's notifications");
            }
            effectiveCustomerId = resolved;
        }
        Pageable pageable = PageRequest.of(page, size);
        return ResponseEntity.ok(notificationService.listNotifications(effectiveCustomerId, pageable));
    }

    @PostMapping("/{id}/retry")
    @PreAuthorize("hasAnyRole('TELLER', 'ADMIN','MANAGER') or @accountSecurityService.isNotificationOwner(authentication, #id)")
    @Operation(summary = "Retry Failed Notification", description = "Retry dispatching a failed email or SMS notification")
    public ResponseEntity<NotificationResponse> retryNotification(@PathVariable UUID id) {
        return ResponseEntity.ok(notificationService.retryNotification(id));
    }
}

