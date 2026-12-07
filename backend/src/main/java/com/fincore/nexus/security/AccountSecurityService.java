package com.fincore.nexus.security;

import com.fincore.nexus.entity.Account;
import com.fincore.nexus.entity.Beneficiary;
import com.fincore.nexus.entity.Customer;
import com.fincore.nexus.entity.LoanApplication;
import com.fincore.nexus.entity.Notification;
import com.fincore.nexus.entity.Payment;
import com.fincore.nexus.repository.AccountRepository;
import com.fincore.nexus.repository.BeneficiaryRepository;
import com.fincore.nexus.repository.CustomerRepository;
import com.fincore.nexus.repository.LoanApplicationRepository;
import com.fincore.nexus.repository.NotificationRepository;
import com.fincore.nexus.repository.PaymentRepository;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.UUID;

@Service("accountSecurityService")
public class AccountSecurityService {

    private final AccountRepository accountRepository;
    private final CustomerRepository customerRepository;
    private final LoanApplicationRepository loanApplicationRepository;
    private final PaymentRepository paymentRepository;
    private final BeneficiaryRepository beneficiaryRepository;
    private final NotificationRepository notificationRepository;

    public AccountSecurityService(AccountRepository accountRepository,
                                  CustomerRepository customerRepository,
                                  LoanApplicationRepository loanApplicationRepository,
                                  PaymentRepository paymentRepository,
                                  BeneficiaryRepository beneficiaryRepository,
                                  NotificationRepository notificationRepository) {
        this.accountRepository = accountRepository;
        this.customerRepository = customerRepository;
        this.loanApplicationRepository = loanApplicationRepository;
        this.paymentRepository = paymentRepository;
        this.beneficiaryRepository = beneficiaryRepository;
        this.notificationRepository = notificationRepository;
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public boolean isCustomerOwner(Authentication authentication, UUID customerId) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return false;
        }

        // Tellers and Admins have broad authorized access
        if (hasStaffRole(authentication)) {
            return true;
        }

        String username = authentication.getName();
        Optional<Customer> customerOpt = customerRepository.findById(customerId);
        if (customerOpt.isEmpty()) {
            return false;
        }

        Customer customer = customerOpt.get();
        return username.equalsIgnoreCase(customer.getEmail()) || username.equalsIgnoreCase(customer.getId().toString());
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public boolean isAccountOwner(Authentication authentication, UUID accountId) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return false;
        }

        // Tellers and Admins have broad authorized access
        if (hasStaffRole(authentication)) {
            return true;
        }

        String username = authentication.getName();
        Optional<Account> accountOpt = accountRepository.findById(accountId);
        if (accountOpt.isEmpty() || accountOpt.get().getCustomer() == null) {
            return false;
        }

        Customer customer = accountOpt.get().getCustomer();
        return username.equalsIgnoreCase(customer.getEmail()) || username.equalsIgnoreCase(customer.getId().toString());
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public boolean isAccountNumberOwner(Authentication authentication, String accountNumber) {
        if (authentication == null || !authentication.isAuthenticated() || accountNumber == null) {
            return false;
        }

        if (hasStaffRole(authentication)) {
            return true;
        }

        String username = authentication.getName();
        Optional<Account> accountOpt = accountRepository.findByAccountNumber(accountNumber.trim());
        if (accountOpt.isEmpty() || accountOpt.get().getCustomer() == null) {
            return false;
        }

        Customer customer = accountOpt.get().getCustomer();
        return username.equalsIgnoreCase(customer.getEmail()) || username.equalsIgnoreCase(customer.getId().toString());
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public boolean isTransferSourceAuthorized(Authentication authentication, com.fincore.nexus.dto.request.TransferRequest req) {
        if (req == null) {
            return false;
        }
        if (hasStaffRole(authentication)) {
            return true;
        }
        if (req.sourceAccountId() != null) {
            return isAccountOwner(authentication, req.sourceAccountId());
        }
        if (req.sourceAccountNumber() != null && !req.sourceAccountNumber().isBlank()) {
            return isAccountNumberOwner(authentication, req.sourceAccountNumber());
        }
        return false;
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public boolean isLoanOwner(Authentication authentication, UUID loanId) {
        if (authentication == null || !authentication.isAuthenticated() || loanId == null) {
            return false;
        }
        if (hasStaffRole(authentication)) {
            return true;
        }
        String username = authentication.getName();
        Optional<LoanApplication> loanOpt = loanApplicationRepository.findById(loanId);
        if (loanOpt.isEmpty() || loanOpt.get().getCustomer() == null) {
            return false;
        }
        Customer customer = loanOpt.get().getCustomer();
        return username.equalsIgnoreCase(customer.getEmail()) || username.equalsIgnoreCase(customer.getId().toString());
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public boolean isPaymentOwner(Authentication authentication, UUID paymentId) {
        if (authentication == null || !authentication.isAuthenticated() || paymentId == null) {
            return false;
        }
        if (hasStaffRole(authentication)) {
            return true;
        }
        String username = authentication.getName();
        Optional<Payment> paymentOpt = paymentRepository.findById(paymentId);
        if (paymentOpt.isEmpty() || paymentOpt.get().getCustomer() == null) {
            return false;
        }
        Customer customer = paymentOpt.get().getCustomer();
        return username.equalsIgnoreCase(customer.getEmail()) || username.equalsIgnoreCase(customer.getId().toString());
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public boolean isBeneficiaryOwner(Authentication authentication, UUID beneficiaryId) {
        if (authentication == null || !authentication.isAuthenticated() || beneficiaryId == null) {
            return false;
        }
        if (hasStaffRole(authentication)) {
            return true;
        }
        String username = authentication.getName();
        Optional<Beneficiary> benOpt = beneficiaryRepository.findById(beneficiaryId);
        if (benOpt.isEmpty() || benOpt.get().getCustomer() == null) {
            return false;
        }
        Customer customer = benOpt.get().getCustomer();
        return username.equalsIgnoreCase(customer.getEmail()) || username.equalsIgnoreCase(customer.getId().toString());
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public boolean isNotificationOwner(Authentication authentication, UUID notificationId) {
        if (authentication == null || !authentication.isAuthenticated() || notificationId == null) {
            return false;
        }
        if (hasStaffRole(authentication)) {
            return true;
        }
        String username = authentication.getName();
        Optional<Notification> notifOpt = notificationRepository.findById(notificationId);
        if (notifOpt.isEmpty() || notifOpt.get().getCustomer() == null) {
            return false;
        }
        Customer customer = notifOpt.get().getCustomer();
        return username.equalsIgnoreCase(customer.getEmail()) || username.equalsIgnoreCase(customer.getId().toString());
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public boolean isStaff(Authentication authentication) {
        return authentication != null && authentication.isAuthenticated() && hasStaffRole(authentication);
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public Optional<UUID> resolveCustomerId(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return Optional.empty();
        }
        String username = authentication.getName();
        Optional<Customer> byEmail = customerRepository.findByEmail(username);
        if (byEmail.isPresent()) {
            return Optional.of(byEmail.get().getId());
        }
        try {
            return Optional.of(UUID.fromString(username));
        } catch (IllegalArgumentException ignored) {
            return Optional.empty();
        }
    }

    private boolean hasStaffRole(Authentication authentication) {
        for (GrantedAuthority authority : authentication.getAuthorities()) {
            String role = authority.getAuthority();
            if ("ROLE_ADMIN".equals(role) || "ROLE_TELLER".equals(role) || "ROLE_AUDITOR".equals(role) || "ROLE_MANAGER".equals(role)) {
                return true;
            }
        }
        return false;
    }
}
