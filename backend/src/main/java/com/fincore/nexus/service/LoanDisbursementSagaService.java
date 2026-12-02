package com.fincore.nexus.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fincore.nexus.config.LoanProperties;
import com.fincore.nexus.dto.request.DepositRequest;
import com.fincore.nexus.dto.request.LoanDisbursementRequest;
import com.fincore.nexus.dto.request.WithdrawRequest;
import com.fincore.nexus.dto.response.LoanDisbursementResponse;
import com.fincore.nexus.dto.response.TransactionResponse;
import com.fincore.nexus.entity.Account;
import com.fincore.nexus.entity.AccountStatus;
import com.fincore.nexus.entity.DisbursementStatus;
import com.fincore.nexus.entity.IdempotencyRecord;
import com.fincore.nexus.entity.LoanApplication;
import com.fincore.nexus.entity.LoanDisbursement;
import com.fincore.nexus.entity.LoanStatus;
import com.fincore.nexus.entity.SagaStatus;
import com.fincore.nexus.entity.SagaTransaction;
import com.fincore.nexus.entity.SagaType;
import com.fincore.nexus.exception.InvalidLoanStateException;
import com.fincore.nexus.exception.ResourceNotFoundException;
import com.fincore.nexus.exception.SagaExecutionException;
import com.fincore.nexus.repository.AccountRepository;
import com.fincore.nexus.repository.LoanApplicationRepository;
import com.fincore.nexus.repository.LoanDisbursementRepository;
import com.fincore.nexus.repository.SagaTransactionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

@Service
public class LoanDisbursementSagaService {

    private static final Logger log = LoggerFactory.getLogger(LoanDisbursementSagaService.class);

    private final LoanApplicationRepository loanApplicationRepository;
    private final AccountRepository accountRepository;
    private final LoanDisbursementRepository loanDisbursementRepository;
    private final SagaTransactionRepository sagaTransactionRepository;
    private final TransactionService transactionService;
    private final EmiCalculationService emiCalculationService;
    private final IdempotencyService idempotencyService;
    private final AuditService auditService;
    private final SagaExecutor sagaExecutor;
    private final LoanProperties loanProperties;
    private final ObjectMapper objectMapper;

    public LoanDisbursementSagaService(LoanApplicationRepository loanApplicationRepository,
                                       AccountRepository accountRepository,
                                       LoanDisbursementRepository loanDisbursementRepository,
                                       SagaTransactionRepository sagaTransactionRepository,
                                       TransactionService transactionService,
                                       EmiCalculationService emiCalculationService,
                                       IdempotencyService idempotencyService,
                                       AuditService auditService,
                                       SagaExecutor sagaExecutor,
                                       LoanProperties loanProperties,
                                       ObjectMapper objectMapper) {
        this.loanApplicationRepository = loanApplicationRepository;
        this.accountRepository = accountRepository;
        this.loanDisbursementRepository = loanDisbursementRepository;
        this.sagaTransactionRepository = sagaTransactionRepository;
        this.transactionService = transactionService;
        this.emiCalculationService = emiCalculationService;
        this.idempotencyService = idempotencyService;
        this.auditService = auditService;
        this.sagaExecutor = sagaExecutor;
        this.loanProperties = loanProperties;
        this.objectMapper = objectMapper;
    }

    public LoanDisbursementResponse disburseLoan(UUID loanId,
                                                 LoanDisbursementRequest req,
                                                 String idempotencyKey,
                                                 String actor,
                                                 String ip) {
        String effectiveKey = (idempotencyKey != null && !idempotencyKey.isBlank())
                ? idempotencyKey.trim()
                : "LOAN-DISB-" + loanId;

        // Idempotency check via IdempotencyService
        Optional<IdempotencyRecord> cachedRecord = idempotencyService.getRecord(effectiveKey);
        if (cachedRecord.isPresent()) {
            idempotencyService.validateRequestHash(cachedRecord.get(), req != null ? req : loanId);
            try {
                return objectMapper.readValue(cachedRecord.get().getResponseBody(), LoanDisbursementResponse.class);
            } catch (Exception ex) {
                log.warn("Failed to deserialize cached disbursement idempotency record: {}", ex.getMessage());
            }
        }

        // Prevent duplicate disbursement by loan ID or idempotency key
        Optional<LoanDisbursement> existingByLoan = loanDisbursementRepository.findByLoanApplicationId(loanId);
        if (existingByLoan.isPresent() && existingByLoan.get().getStatus() == DisbursementStatus.COMPLETED) {
            return LoanDisbursementResponse.fromEntity(existingByLoan.get());
        }

        // STEP 1 & 2: Verify loan approval & customer account
        LoanApplication loan = loanApplicationRepository.findById(loanId)
                .orElseThrow(() -> new ResourceNotFoundException("Loan application not found with ID: " + loanId));

        if (loan.getStatus() == LoanStatus.DISBURSED && existingByLoan.isPresent()) {
            return LoanDisbursementResponse.fromEntity(existingByLoan.get());
        }
        if (loan.getStatus() != LoanStatus.APPROVED) {
            throw new InvalidLoanStateException("Only APPROVED loans can be disbursed. Current status: " + loan.getStatus());
        }

        Account customerAccount = accountRepository.findById(loan.getDisbursementAccount().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Customer disbursement account not found"));

        if (!customerAccount.getCustomer().getId().equals(loan.getCustomer().getId())) {
            throw new InvalidLoanStateException("Disbursement account does not belong to loan customer");
        }
        if (customerAccount.getStatus() != AccountStatus.ACTIVE) {
            throw new InvalidLoanStateException("Customer disbursement account is not ACTIVE: " + customerAccount.getStatus());
        }

        UUID fundingAccountId = resolveFundingAccountId(req);
        BigDecimal disbursementAmount = loan.getPrincipalAmount().setScale(2, RoundingMode.HALF_UP);

        // Initialize Saga and Disbursement record
        SagaTransaction saga = sagaExecutor.executeInNewTransaction(() -> {
            SagaTransaction s = new SagaTransaction(
                    UUID.randomUUID(), SagaType.LOAN_DISBURSEMENT, loanId, effectiveKey,
                    "STEP_1_2_VERIFIED", SagaStatus.IN_PROGRESS);
            return sagaTransactionRepository.save(s);
        });

        LoanDisbursement disbursement = sagaExecutor.executeInNewTransaction(() -> {
            LoanDisbursement d = existingByLoan.orElseGet(LoanDisbursement::new);
            if (d.getId() == null) {
                d.setId(UUID.randomUUID());
            }
            d.setLoanApplication(loan);
            d.setCustomerAccount(customerAccount);
            d.setFundingAccountId(fundingAccountId);
            d.setAmount(disbursementAmount);
            d.setStatus(DisbursementStatus.INITIATED);
            d.setIdempotencyKey(effectiveKey);
            d.setSagaId(saga.getId());
            d.setDisbursedBy(actor != null ? actor : "SYSTEM");
            d.setFailureReason(null);
            return loanDisbursementRepository.save(d);
        });

        UUID fundingDebitTxnId = null;
        UUID customerCreditTxnId = null;

        try {
            // STEP 3: Debit bank's loan funding/source account (if configured/provided)
            if (fundingAccountId != null) {
                String fundRef = "LN-FUND-" + loan.getApplicationNumber() + "-" + UUID.randomUUID().toString().substring(0, 6);
                TransactionResponse fundDebit = transactionService.withdraw(
                        fundingAccountId,
                        new WithdrawRequest(disbursementAmount, "Loan disbursement funding for " + loan.getApplicationNumber(), fundRef),
                        effectiveKey + "-FUND-DEBIT",
                        actor,
                        ip
                );
                fundingDebitTxnId = fundDebit.id();
                final UUID fTxnId = fundingDebitTxnId;
                sagaExecutor.runInNewTransaction(() -> {
                    disbursement.setFundingTransactionId(fTxnId);
                    disbursement.setStatus(DisbursementStatus.FUNDING_DEBITED);
                    loanDisbursementRepository.save(disbursement);

                    saga.recordStep("STEP_3_FUNDING_DEBITED", SagaStatus.IN_PROGRESS);
                    sagaTransactionRepository.save(saga);
                });
            } else {
                sagaExecutor.runInNewTransaction(() -> {
                    saga.recordStep("STEP_3_INTERNAL_POOL_RESERVED", SagaStatus.IN_PROGRESS);
                    sagaTransactionRepository.save(saga);
                });
            }

            // STEP 4: Credit customer's bank account
            String custRef = "LN-DISB-" + loan.getApplicationNumber() + "-" + UUID.randomUUID().toString().substring(0, 6);
            TransactionResponse custCredit = transactionService.deposit(
                    customerAccount.getId(),
                    new DepositRequest(disbursementAmount, "Loan disbursement credit for " + loan.getApplicationNumber(), custRef),
                    effectiveKey + "-CUST-CREDIT",
                    actor,
                    ip
            );
            customerCreditTxnId = custCredit.id();
            final UUID cTxnId = customerCreditTxnId;
            sagaExecutor.runInNewTransaction(() -> {
                disbursement.setCustomerTransactionId(cTxnId);
                disbursement.setStatus(DisbursementStatus.CUSTOMER_CREDITED);
                loanDisbursementRepository.save(disbursement);

                saga.recordStep("STEP_4_CUSTOMER_CREDITED", SagaStatus.IN_PROGRESS);
                sagaTransactionRepository.save(saga);
            });

            // STEP 5 & 6: Update loan status to DISBURSED, generate EMI schedule, complete disbursement
            LoanDisbursementResponse response = sagaExecutor.executeInNewTransaction(() -> {
                LoanApplication managedLoan = loanApplicationRepository.findByIdWithLock(loanId)
                        .orElseThrow(() -> new ResourceNotFoundException("Loan not found: " + loanId));
                managedLoan.setStatus(LoanStatus.DISBURSED);
                managedLoan.setDisbursedAt(Instant.now());
                managedLoan.setOutstandingBalance(disbursementAmount);
                loanApplicationRepository.save(managedLoan);

                emiCalculationService.generateAndSaveSchedule(managedLoan, LocalDate.now());

                Account managedAccount = accountRepository.findById(customerAccount.getId()).orElse(customerAccount);
                disbursement.setLoanApplication(managedLoan);
                disbursement.setCustomerAccount(managedAccount);
                disbursement.setStatus(DisbursementStatus.COMPLETED);
                LoanDisbursement savedDisp = loanDisbursementRepository.save(disbursement);

                saga.recordStep("STEP_5_6_DISBURSED_AND_SCHEDULED", SagaStatus.COMPLETED);
                sagaTransactionRepository.save(saga);
                return LoanDisbursementResponse.fromEntity(savedDisp);
            });

            auditService.logAction(actor, "LOAN_DISBURSE", "LOAN", loanId.toString(), "SUCCESS", ip,
                    String.format("Disbursed %s to account %s (saga: %s)", disbursementAmount, customerAccount.getAccountNumber(), saga.getId()));

            idempotencyService.saveRecord(effectiveKey, req != null ? req : loanId, 200, response);
            return response;

        } catch (Exception ex) {
            log.error("Loan disbursement saga failed for loan {}: {}. Executing compensations.", loanId, ex.getMessage());
            compensateDisbursement(loan, customerAccount.getId(), fundingAccountId, disbursementAmount,
                    fundingDebitTxnId, customerCreditTxnId, disbursement, saga, ex.getMessage(), actor, ip);
            throw new SagaExecutionException("Loan disbursement failed and was compensated: " + ex.getMessage(), ex);
        }
    }

    private void compensateDisbursement(LoanApplication loan,
                                        UUID customerAccountId,
                                        UUID fundingAccountId,
                                        BigDecimal amount,
                                        UUID fundingDebitTxnId,
                                        UUID customerCreditTxnId,
                                        LoanDisbursement disbursement,
                                        SagaTransaction saga,
                                        String failureReason,
                                        String actor,
                                        String ip) {
        UUID compTxnId = null;

        sagaExecutor.runInNewTransaction(() -> {
            saga.recordStep("COMPENSATING_STARTED", SagaStatus.COMPENSATING);
            saga.setFailureReason(failureReason);
            sagaTransactionRepository.save(saga);
        });

        // Reverse customer credit if Step 4 had succeeded
        if (customerCreditTxnId != null) {
            try {
                TransactionResponse reversal = transactionService.withdraw(
                        customerAccountId,
                        new WithdrawRequest(amount, "Compensation reversal for failed loan disbursement " + loan.getApplicationNumber(),
                                "COMP-CUST-" + UUID.randomUUID().toString().substring(0, 8)),
                        null,
                        actor,
                        ip
                );
                compTxnId = reversal.id();
            } catch (Exception compEx) {
                log.error("Failed to reverse customer credit during disbursement compensation for loan {}: {}",
                        loan.getId(), compEx.getMessage());
            }
        }

        // Refund bank funding account if Step 3 had succeeded
        if (fundingDebitTxnId != null && fundingAccountId != null) {
            try {
                TransactionResponse refund = transactionService.deposit(
                        fundingAccountId,
                        new DepositRequest(amount, "Compensation refund for failed loan disbursement " + loan.getApplicationNumber(),
                                "COMP-FUND-" + UUID.randomUUID().toString().substring(0, 8)),
                        null,
                        actor,
                        ip
                );
                if (compTxnId == null) {
                    compTxnId = refund.id();
                }
            } catch (Exception compEx) {
                log.error("Failed to refund funding account during disbursement compensation for loan {}: {}",
                        loan.getId(), compEx.getMessage());
            }
        }

        final UUID finalCompTxnId = compTxnId;
        sagaExecutor.runInNewTransaction(() -> {
            disbursement.setStatus(DisbursementStatus.COMPENSATED);
            disbursement.setCompensationTransactionId(finalCompTxnId);
            disbursement.setFailureReason(failureReason);
            loanDisbursementRepository.save(disbursement);

            saga.recordStep("COMPENSATION_COMPLETED", SagaStatus.COMPENSATED);
            sagaTransactionRepository.save(saga);
        });

        auditService.logAction(actor, "LOAN_DISBURSE_COMPENSATED", "LOAN", loan.getId().toString(), "FAILURE", ip,
                "Disbursement rolled back: " + failureReason);
    }

    private UUID resolveFundingAccountId(LoanDisbursementRequest req) {
        if (req != null && req.fundingAccountId() != null) {
            Account account = accountRepository.findById(req.fundingAccountId())
                    .orElseThrow(() -> new ResourceNotFoundException("Funding account not found with ID: " + req.fundingAccountId()));
            return account.getId();
        }
        String configuredAccNumber = loanProperties.getDisbursement().getFundingAccountNumber();
        if (configuredAccNumber != null && !configuredAccNumber.isBlank()) {
            Optional<Account> found = accountRepository.findByAccountNumber(configuredAccNumber.trim());
            if (found.isPresent()) {
                return found.get().getId();
            }
            if (loanProperties.getDisbursement().isRequireFundingAccount()) {
                throw new ResourceNotFoundException("Configured loan funding account not found: " + configuredAccNumber);
            }
        } else if (loanProperties.getDisbursement().isRequireFundingAccount()) {
            throw new IllegalStateException("A bank loan funding account is required for disbursement");
        }
        return null;
    }
}

