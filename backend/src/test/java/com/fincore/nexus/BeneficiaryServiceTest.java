package com.fincore.nexus;

import com.fincore.nexus.dto.request.CreateBeneficiaryRequest;
import com.fincore.nexus.dto.request.VerifyBeneficiaryRequest;
import com.fincore.nexus.dto.response.BeneficiaryResponse;
import com.fincore.nexus.entity.Beneficiary;
import com.fincore.nexus.entity.BeneficiaryStatus;
import com.fincore.nexus.entity.BeneficiaryType;
import com.fincore.nexus.entity.Customer;
import com.fincore.nexus.repository.BeneficiaryRepository;
import com.fincore.nexus.repository.CustomerRepository;
import com.fincore.nexus.service.AuditService;
import com.fincore.nexus.service.BeneficiaryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BeneficiaryServiceTest {

    @Mock
    private BeneficiaryRepository beneficiaryRepository;
    @Mock
    private CustomerRepository customerRepository;
    @Mock
    private AuditService auditService;

    private BeneficiaryService beneficiaryService;
    private Customer customer;

    @BeforeEach
    void setUp() {
        beneficiaryService = new BeneficiaryService(beneficiaryRepository, customerRepository, auditService);
        customer = new Customer(UUID.randomUUID(), "Priya", "Nair", "priya@bank.com", "+91-9999988888",
                null, null, null, null, null, "IN");
    }

    @Test
    @DisplayName("Should create and verify bank account beneficiary with valid account number and IFSC")
    void testAddAndVerifyBankBeneficiary() {
        CreateBeneficiaryRequest req = new CreateBeneficiaryRequest(
                customer.getId(), "Rahul Sharma", BeneficiaryType.BANK_ACCOUNT,
                "123456789012", "finc0000123", "FinCore Bank", null);

        when(customerRepository.findById(customer.getId())).thenReturn(Optional.of(customer));
        when(beneficiaryRepository.existsByCustomerIdAndAccountNumberAndIfscCode(customer.getId(), "123456789012", "FINC0000123"))
                .thenReturn(false);
        when(beneficiaryRepository.save(any(Beneficiary.class))).thenAnswer(i -> i.getArgument(0));

        BeneficiaryResponse created = beneficiaryService.addBeneficiary(req, "priya@bank.com", "127.0.0.1");
        assertThat(created.ifscCode()).isEqualTo("FINC0000123");
        assertThat(created.verified()).isFalse();
        assertThat(created.status()).isEqualTo(BeneficiaryStatus.PENDING_VERIFICATION);

        Beneficiary savedEntity = new Beneficiary();
        savedEntity.setId(created.id());
        savedEntity.setCustomer(customer);
        savedEntity.setBeneficiaryName("Rahul Sharma");
        savedEntity.setBeneficiaryType(BeneficiaryType.BANK_ACCOUNT);
        savedEntity.setAccountNumber("123456789012");
        savedEntity.setIfscCode("FINC0000123");

        when(beneficiaryRepository.findById(created.id())).thenReturn(Optional.of(savedEntity));
        BeneficiaryResponse verified = beneficiaryService.verifyBeneficiary(
                created.id(), new VerifyBeneficiaryRequest(true, "Penny drop verified"), "teller", "127.0.0.1");

        assertThat(verified.verified()).isTrue();
        assertThat(verified.status()).isEqualTo(BeneficiaryStatus.VERIFIED);
    }

    @Test
    @DisplayName("Should create UPI beneficiary and reject invalid IFSC/UPI formats")
    void testUpiBeneficiaryAndValidation() {
        CreateBeneficiaryRequest upiReq = new CreateBeneficiaryRequest(
                customer.getId(), "Coffee Shop", BeneficiaryType.UPI,
                null, null, null, "Coffee.Shop@okaxis");

        when(customerRepository.findById(customer.getId())).thenReturn(Optional.of(customer));
        when(beneficiaryRepository.existsByCustomerIdAndUpiId(customer.getId(), "coffee.shop@okaxis")).thenReturn(false);
        when(beneficiaryRepository.save(any(Beneficiary.class))).thenAnswer(i -> i.getArgument(0));

        BeneficiaryResponse upiCreated = beneficiaryService.addBeneficiary(upiReq, "priya@bank.com", "127.0.0.1");
        assertThat(upiCreated.upiId()).isEqualTo("coffee.shop@okaxis");

        CreateBeneficiaryRequest badIfscReq = new CreateBeneficiaryRequest(
                customer.getId(), "Invalid", BeneficiaryType.BANK_ACCOUNT,
                "123456789012", "BADIFSC", "Bank", null);
        assertThatThrownBy(() -> beneficiaryService.addBeneficiary(badIfscReq, "priya", "127.0.0.1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("IFSC");
    }
}

