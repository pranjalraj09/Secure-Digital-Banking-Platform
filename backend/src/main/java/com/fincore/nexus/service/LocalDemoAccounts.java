package com.fincore.nexus.service;

import com.fincore.nexus.dto.request.CreateAccountRequest;
import com.fincore.nexus.entity.AccountType;
import com.fincore.nexus.entity.Customer;
import com.fincore.nexus.repository.AccountRepository;
import com.fincore.nexus.repository.CustomerRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.UUID;

@Service
@ConditionalOnProperty(name = "banking.demo.enabled", havingValue = "true")
public class LocalDemoAccounts implements ApplicationRunner {

    public static final String CUSTOMER_EMAIL = "demo@fincore.test";
    public static final UUID CUSTOMER_ID = UUID.fromString("873a57ed-0f5a-4f69-9c80-7e648591e605");

    private final CustomerRepository customerRepository;
    private final AccountRepository accountRepository;
    private final AccountService accountService;
    private final TransactionTemplate transactionTemplate;

    public LocalDemoAccounts(CustomerRepository customerRepository, AccountRepository accountRepository,
                             AccountService accountService, PlatformTransactionManager transactionManager) {
        this.customerRepository = customerRepository;
        this.accountRepository = accountRepository;
        this.accountService = accountService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            transactionTemplate.executeWithoutResult(status -> seedAccounts());
        } catch (DataIntegrityViolationException concurrentInsert) {
            // The demo ID and email are unique. Re-read in a new transaction if another instance seeded first.
            transactionTemplate.executeWithoutResult(status -> seedAccounts());
        }
    }

    private void seedAccounts() {
        Customer customer = customerRepository.findByIdWithLock(CUSTOMER_ID)
                .orElseGet(() -> customerRepository.saveAndFlush(new Customer(CUSTOMER_ID, "John", "Snow",
                        CUSTOMER_EMAIL, "+1-202-555-0101", null, null, null, null, null, "IN")));
        if (!CUSTOMER_EMAIL.equals(customer.getEmail())) {
            throw new IllegalStateException("The reserved local demo customer ID belongs to a different record");
        }

        if (accountRepository.findByCustomerId(CUSTOMER_ID).isEmpty()) {
            accountService.createAccount(new CreateAccountRequest(CUSTOMER_ID, AccountType.SAVINGS, "INR",
                    new BigDecimal("84250.50")), "local-demo-setup", "127.0.0.1");
            accountService.createAccount(new CreateAccountRequest(CUSTOMER_ID, AccountType.CHECKING, "INR",
                    new BigDecimal("23100.00")), "local-demo-setup", "127.0.0.1");
        }
    }
}
