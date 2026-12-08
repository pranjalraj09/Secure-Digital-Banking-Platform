package com.fincore.nexus;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fincore.nexus.dto.request.CreateBeneficiaryRequest;
import com.fincore.nexus.dto.request.DepositRequest;
import com.fincore.nexus.dto.request.InitiatePaymentRequest;
import com.fincore.nexus.dto.request.LoanApplicationRequest;
import com.fincore.nexus.dto.request.LoanDecisionRequest;
import com.fincore.nexus.dto.request.LoanDisbursementRequest;
import com.fincore.nexus.dto.request.VerifyBeneficiaryRequest;
import com.fincore.nexus.dto.request.WithdrawRequest;
import com.fincore.nexus.entity.Account;
import com.fincore.nexus.entity.AccountType;
import com.fincore.nexus.entity.BeneficiaryType;
import com.fincore.nexus.entity.Customer;
import com.fincore.nexus.entity.KycStatus;
import com.fincore.nexus.entity.LoanType;
import com.fincore.nexus.entity.PaymentMode;
import com.fincore.nexus.entity.RiskLevel;
import com.fincore.nexus.repository.AccountRepository;
import com.fincore.nexus.repository.BeneficiaryRepository;
import com.fincore.nexus.repository.CreditAssessmentRepository;
import com.fincore.nexus.repository.CustomerRepository;
import com.fincore.nexus.repository.FraudAssessmentRepository;
import com.fincore.nexus.repository.LoanApplicationRepository;
import com.fincore.nexus.repository.LoanCollectionRepository;
import com.fincore.nexus.repository.LoanDisbursementRepository;
import com.fincore.nexus.repository.LoanInstallmentRepository;
import com.fincore.nexus.repository.LoanRepaymentScheduleRepository;
import com.fincore.nexus.repository.NPARecordRepository;
import com.fincore.nexus.repository.NotificationRepository;
import com.fincore.nexus.repository.PaymentRepository;
import com.fincore.nexus.repository.ReconciliationRecordRepository;
import com.fincore.nexus.repository.SagaTransactionRepository;
import com.fincore.nexus.repository.SettlementEntryRepository;
import com.fincore.nexus.repository.SettlementRepository;
import com.fincore.nexus.repository.TransactionRepository;
import com.fincore.nexus.security.DevJwtService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Milestone2And3IntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private DevJwtService devJwtService;

    @Autowired
    private CustomerRepository customerRepository;
    @Autowired
    private AccountRepository accountRepository;
    @Autowired
    private TransactionRepository transactionRepository;
    @Autowired
    private LoanCollectionRepository loanCollectionRepository;
    @Autowired
    private NPARecordRepository npaRecordRepository;
    @Autowired
    private LoanDisbursementRepository loanDisbursementRepository;
    @Autowired
    private LoanInstallmentRepository loanInstallmentRepository;
    @Autowired
    private LoanRepaymentScheduleRepository loanRepaymentScheduleRepository;
    @Autowired
    private CreditAssessmentRepository creditAssessmentRepository;
    @Autowired
    private LoanApplicationRepository loanApplicationRepository;
    @Autowired
    private NotificationRepository notificationRepository;
    @Autowired
    private ReconciliationRecordRepository reconciliationRecordRepository;
    @Autowired
    private SettlementEntryRepository settlementEntryRepository;
    @Autowired
    private SettlementRepository settlementRepository;
    @Autowired
    private FraudAssessmentRepository fraudAssessmentRepository;
    @Autowired
    private PaymentRepository paymentRepository;
    @Autowired
    private BeneficiaryRepository beneficiaryRepository;
    @Autowired
    private SagaTransactionRepository sagaTransactionRepository;

    private Customer alice;
    private Customer bob;
    private Account aliceAccount;
    private Account bobAccount;
    private Account bankFundingAccount;

    private String tellerToken;
    private String aliceToken;
    private String bobToken;

    @BeforeEach
    void setUp() {
        cleanAllTables();

        alice = new Customer(UUID.randomUUID(), "Alice", "Prime", "alice.m2@fincore.bank", "+1-555-0101",
                null, null, null, null, null, "USA");
        alice.setKycStatus(KycStatus.VERIFIED);
        alice.setRiskLevel(RiskLevel.LOW);
        customerRepository.save(alice);

        bob = new Customer(UUID.randomUUID(), "Bob", "User", "bob.m2@fincore.bank", "+1-555-0102",
                null, null, null, null, null, "USA");
        bob.setKycStatus(KycStatus.VERIFIED);
        bob.setRiskLevel(RiskLevel.LOW);
        customerRepository.save(bob);

        aliceAccount = new Account(UUID.randomUUID(), "1001-2001-3001", alice, AccountType.SAVINGS, "USD",
                BigDecimal.valueOf(15000.00));
        accountRepository.save(aliceAccount);

        bobAccount = new Account(UUID.randomUUID(), "1002-2002-3002", bob, AccountType.CHECKING, "USD",
                BigDecimal.valueOf(2000.00));
        accountRepository.save(bobAccount);

        bankFundingAccount = new Account(UUID.randomUUID(), "9999-0000-0001", alice, AccountType.CHECKING, "USD",
                BigDecimal.valueOf(500000.00));
        accountRepository.save(bankFundingAccount);

        tellerToken = "Bearer " + devJwtService.generateToken("teller@fincore.bank", "TELLER", null);
        aliceToken = "Bearer " + devJwtService.generateToken("alice.m2@fincore.bank", "CUSTOMER", alice.getId());
        bobToken = "Bearer " + devJwtService.generateToken("bob.m2@fincore.bank", "CUSTOMER", bob.getId());
    }

    @AfterEach
    void tearDown() {
        cleanAllTables();
    }

    private void cleanAllTables() {
        // Clean child tables before parent tables
        notificationRepository.deleteAll();
        reconciliationRecordRepository.deleteAll();
        settlementEntryRepository.deleteAll();
        settlementRepository.deleteAll();
        fraudAssessmentRepository.deleteAll();
        paymentRepository.deleteAll();
        beneficiaryRepository.deleteAll();
        loanCollectionRepository.deleteAll();
        npaRecordRepository.deleteAll();
        loanDisbursementRepository.deleteAll();
        loanInstallmentRepository.deleteAll();
        loanRepaymentScheduleRepository.deleteAll();
        creditAssessmentRepository.deleteAll();
        loanApplicationRepository.deleteAll();
        sagaTransactionRepository.deleteAll();
        transactionRepository.deleteAll();
        accountRepository.deleteAll();
        customerRepository.deleteAll();
    }

    @Test
    @DisplayName("End-to-End Loan Origination, Disbursement, Overdue Collection, and EMI Recovery")
    void testLoanEndToEndWorkflow() throws Exception {
        String adminToken = "Bearer " + devJwtService.generateToken("admin@fincore.bank", "ADMIN", null);
        LoanApplicationRequest applyReq = new LoanApplicationRequest(
                alice.getId(), aliceAccount.getId(), LoanType.PERSONAL,
                BigDecimal.valueOf(12000.00), BigDecimal.valueOf(12.00), 12,
                BigDecimal.valueOf(7500.00), "Equipment purchase");

        MvcResult applyResult = mockMvc.perform(post("/api/loans/apply")
                        .header("Authorization", aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(applyReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("APPLIED"))
                .andReturn();

        UUID loanId = UUID.fromString(objectMapper.readTree(applyResult.getResponse().getContentAsString()).get("id").asText());

        mockMvc.perform(get("/api/loans").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(loanId.toString()))
                .andExpect(jsonPath("$.content[0].status").value("APPLIED"));

        // Bob cannot view Alice's loan
        mockMvc.perform(get("/api/loans/" + loanId).header("Authorization", bobToken))
                .andExpect(status().isForbidden());

        // Customer cannot approve their own loan
        mockMvc.perform(post("/api/loans/" + loanId + "/approve")
                        .header("Authorization", aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoanDecisionRequest("Self approve"))))
                .andExpect(status().isForbidden());

        // Credit Assessment
        mockMvc.perform(post("/api/loans/" + loanId + "/assess")
                        .header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eligible").value(true))
                .andExpect(jsonPath("$.assessmentResult").value("ELIGIBLE"));

        // Approve Loan
        mockMvc.perform(post("/api/loans/" + loanId + "/approve")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoanDecisionRequest("Underwriting passed"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));

        mockMvc.perform(get("/api/loans/customer/" + alice.getId()).header("Authorization", aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(loanId.toString()))
                .andExpect(jsonPath("$[0].status").value("APPROVED"));

        // Disburse Loan with Idempotency-Key
        LoanDisbursementRequest disbReq = new LoanDisbursementRequest(bankFundingAccount.getId(), "Disbursement");
        mockMvc.perform(post("/api/loans/" + loanId + "/disburse")
                        .header("Authorization", adminToken)
                        .header("Idempotency-Key", "INT-DISB-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(disbReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.amount").value(12000.00));

        mockMvc.perform(get("/api/loans/" + loanId).header("Authorization", aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISBURSED"));

        // Verify EMI schedule persisted
        mockMvc.perform(get("/api/loans/" + loanId + "/emi-schedule")
                        .header("Authorization", aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.monthlyEmi").value(1066.19))
                .andExpect(jsonPath("$.installments.length()").value(12));

        mockMvc.perform(get("/api/loans/emi-preview")
                        .header("Authorization", aliceToken)
                        .param("principal", "12000").param("tenureMonths", "12"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.annualInterestRate").value(12.50));
        mockMvc.perform(get("/api/loans/emi-preview")
                        .header("Authorization", aliceToken)
                        .param("principal", "12000").param("tenureMonths", "361"))
                .andExpect(status().isBadRequest());

        // Verify customer account credited (15000 + 12000 = 27000)
        Account updatedAlice = accountRepository.findById(aliceAccount.getId()).orElseThrow();
        assertThat(updatedAlice.getBalance()).isEqualByComparingTo("27000.00");

        var firstInstallment = loanInstallmentRepository.findByLoanApplicationIdOrderByInstallmentNumberAsc(loanId).getFirst();
        String dueDate = firstInstallment.getDueDate().toString();
        String accountRoute = "/api/accounts/" + aliceAccount.getId();
        String installmentRoute = "/api/loans/" + loanId + "/emi/";

        mockMvc.perform(post(installmentRoute + firstInstallment.getId() + "/pay").header("Authorization", bobToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(installmentRoute + firstInstallment.getId() + "/pay").header("Authorization", aliceToken))
                .andExpect(status().isUnprocessableEntity());

        mockMvc.perform(post(accountRoute + "/transactions/withdraw")
                        .header("Authorization", aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new WithdrawRequest(new BigDecimal("27000.00"), "Empty test account", null))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/loans/emi/process-due")
                        .header("Authorization", tellerToken)
                        .param("processDate", dueDate))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paidCount").value(0))
                .andExpect(jsonPath("$.overdueCount").value(1));

        var collection = loanCollectionRepository.findByLoanInstallmentId(firstInstallment.getId()).orElseThrow();
        mockMvc.perform(patch("/api/loans/collections/" + collection.getId())
                        .header("Authorization", tellerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"IN_PROGRESS","remarks":"Sample follow-up"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));

        mockMvc.perform(post(accountRoute + "/transactions/deposit")
                        .header("Authorization", aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new DepositRequest(new BigDecimal("1500.00"), "Fund due EMI", null))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/loans/emi/process-due")
                        .header("Authorization", tellerToken)
                        .param("processDate", dueDate))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paidCount").value(1))
                .andExpect(jsonPath("$.overdueCount").value(0));

        mockMvc.perform(post("/api/loans/emi/process-due")
                        .header("Authorization", tellerToken)
                        .param("processDate", dueDate))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalDueProcessed").value(0));

        mockMvc.perform(get("/api/loans/overdue/customer/" + alice.getId()).header("Authorization", aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        assertThat(accountRepository.findById(aliceAccount.getId()).orElseThrow().getBalance())
                .isEqualByComparingTo("433.81");

        var installments = loanInstallmentRepository.findByLoanApplicationIdOrderByInstallmentNumberAsc(loanId);
        var second = installments.get(1);
        var third = installments.get(2);
        // Move these test installments into the due window without changing the application clock.
        second.setDueDate(LocalDate.now().minusDays(1));
        third.setDueDate(LocalDate.now());
        loanInstallmentRepository.save(second);
        loanInstallmentRepository.save(third);

        mockMvc.perform(post(installmentRoute + third.getId() + "/pay").header("Authorization", aliceToken))
                .andExpect(status().isUnprocessableEntity());
        mockMvc.perform(post(installmentRoute + second.getId() + "/pay").header("Authorization", aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OVERDUE"));

        mockMvc.perform(post(accountRoute + "/transactions/deposit")
                        .header("Authorization", aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new DepositRequest(new BigDecimal("1500.00"), "Fund customer EMI payment", null))))
                .andExpect(status().isOk());
        var paid = mockMvc.perform(post(installmentRoute + second.getId() + "/pay").header("Authorization", aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"))
                .andReturn();
        String paidTransactionId = objectMapper.readTree(paid.getResponse().getContentAsString()).get("paidTransactionId").asText();
        mockMvc.perform(post(installmentRoute + second.getId() + "/pay").header("Authorization", aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paidTransactionId").value(paidTransactionId));

        assertThat(loanCollectionRepository.findByLoanInstallmentId(second.getId()).orElseThrow().getStatus().name())
                .isEqualTo("RESOLVED");
        assertThat(loanInstallmentRepository.findById(third.getId()).orElseThrow().getStatus().name()).isEqualTo("PENDING");
        assertThat(accountRepository.findById(aliceAccount.getId()).orElseThrow().getBalance())
                .isEqualByComparingTo("867.62");
    }

    @Test
    @DisplayName("End-to-End Beneficiary Ownership, IMPS/NEFT/UPI Payments, Settlement, Reconciliation & Notifications")
    void testPaymentAndSettlementEndToEnd() throws Exception {
        // 1. Alice adds and verifies a beneficiary
        CreateBeneficiaryRequest benReq = new CreateBeneficiaryRequest(
                alice.getId(), "Bob Checking", BeneficiaryType.BANK_ACCOUNT,
                bobAccount.getAccountNumber(), "FINC0000101", "FinCore", null);

        MvcResult benResult = mockMvc.perform(post("/api/beneficiaries")
                        .header("Authorization", aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(benReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.verified").value(false))
                .andReturn();

        UUID benId = UUID.fromString(objectMapper.readTree(benResult.getResponse().getContentAsString()).get("id").asText());

        // Bob cannot verify or delete Alice's beneficiary
        mockMvc.perform(post("/api/beneficiaries/" + benId + "/verify")
                        .header("Authorization", bobToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new VerifyBeneficiaryRequest(true, "Hack"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/beneficiaries/" + benId).header("Authorization", bobToken))
                .andExpect(status().isForbidden());

        // Alice verifies her beneficiary
        mockMvc.perform(post("/api/beneficiaries/" + benId + "/verify")
                        .header("Authorization", aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new VerifyBeneficiaryRequest(true, "Verified"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verified").value(true));

        // 2. IMPS Payment
        InitiatePaymentRequest impsReq = new InitiatePaymentRequest(
                aliceAccount.getId(), bobAccount.getId(), null, null, null, benId,
                PaymentMode.IMPS, BigDecimal.valueOf(500.00), "USD", "IMPS test");

        MvcResult impsRes = mockMvc.perform(post("/api/payments")
                        .header("Authorization", aliceToken)
                        .header("Idempotency-Key", "INT-PAY-IMPS-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(impsReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.paymentMode").value("IMPS"))
                .andReturn();

        UUID impsPaymentId = UUID.fromString(objectMapper.readTree(impsRes.getResponse().getContentAsString()).get("id").asText());

        // Check payment status & fraud assessment
        mockMvc.perform(get("/api/payments/" + impsPaymentId + "/status").header("Authorization", aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.sagaStatus").value("COMPLETED"));

        mockMvc.perform(get("/api/payments/" + impsPaymentId + "/fraud-assessment").header("Authorization", aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.decision").value("ALLOW"));

        // 3. NEFT Payment + Batch processing
        InitiatePaymentRequest neftReq = new InitiatePaymentRequest(
                aliceAccount.getId(), bobAccount.getId(), null, null, null, benId,
                PaymentMode.NEFT, BigDecimal.valueOf(300.00), "USD", "NEFT test");

        mockMvc.perform(post("/api/payments")
                        .header("Authorization", aliceToken)
                        .header("Idempotency-Key", "INT-PAY-NEFT-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(neftReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PROCESSING"));

        mockMvc.perform(post("/api/payments/neft/process-batch")
                        .header("Authorization", tellerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("SUCCESS"));

        // 4. T+0 Settlement & Reconciliation
        MvcResult stlResult = mockMvc.perform(post("/api/settlements/process")
                        .header("Authorization", tellerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SETTLED"))
                .andExpect(jsonPath("$.transactionCount").value(2))
                .andExpect(jsonPath("$.totalDebitAmount").value(800.00))
                .andReturn();

        JsonNode stlJson = objectMapper.readTree(stlResult.getResponse().getContentAsString());
        assertThat(stlJson.get("totalCreditAmount").decimalValue()).isEqualByComparingTo("800.00");

        mockMvc.perform(post("/api/settlements/reconcile")
                        .header("Authorization", tellerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("MATCHED"))
                .andExpect(jsonPath("$.mismatchCount").value(0));

        // 5. Notifications generated for Alice
        mockMvc.perform(get("/api/notifications")
                        .header("Authorization", aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(4)); // 2 payments * (EMAIL + SMS)
    }
}

