package com.fincore.nexus.controller;

import com.fincore.nexus.security.DevJwtService;
import com.fincore.nexus.security.LocalRequest;
import com.fincore.nexus.security.UserRole;
import com.fincore.nexus.service.LocalDemoAccounts;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/auth")
@Tag(name = "Authentication & Security")
public class DemoAuthController {

    private static final String ADMIN_EMAIL = "admin@fincore.test";
    private static final String ADMIN_PASSWORD = "Admin@1234";
    private static final String CUSTOMER_PASSWORD = "Demo@1234";

    private final DevJwtService devJwtService;
    private final boolean demoEnabled;

    public DemoAuthController(DevJwtService devJwtService,
                              @Value("${banking.demo.enabled:false}") boolean demoEnabled) {
        this.devJwtService = devJwtService;
        this.demoEnabled = demoEnabled;
    }

    @PostMapping("/demo-login")
    @Operation(summary = "Sign in to the opt-in local banking demo")
    public ResponseEntity<DemoSession> signIn(@RequestBody DemoCredentials credentials, HttpServletRequest request) {
        if (!demoEnabled || !LocalRequest.isLoopback(request)) {
            return ResponseEntity.notFound().build();
        }

        if (LocalDemoAccounts.CUSTOMER_EMAIL.equalsIgnoreCase(credentials.email())
                && CUSTOMER_PASSWORD.equals(credentials.password())) {
            return session(LocalDemoAccounts.CUSTOMER_EMAIL, UserRole.CUSTOMER, LocalDemoAccounts.CUSTOMER_ID);
        }
        if (ADMIN_EMAIL.equalsIgnoreCase(credentials.email()) && ADMIN_PASSWORD.equals(credentials.password())) {
            return session(ADMIN_EMAIL, UserRole.ADMIN, null);
        }

        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
    }

    private ResponseEntity<DemoSession> session(String username, UserRole role, UUID customerId) {
        String token = devJwtService.generateToken(username, role.name(), customerId);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new DemoSession(token, "Bearer", username,
                role, customerId, devJwtService.getExpirationSeconds()));
    }

    public record DemoCredentials(String email, String password) {
    }

    public record DemoSession(String token, String tokenType, String username, UserRole role,
                              UUID customerId, long expiresInSeconds) {
    }
}
