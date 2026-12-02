package com.fincore.nexus.service;

import com.fincore.nexus.dto.request.CreateBeneficiaryRequest;
import com.fincore.nexus.dto.request.VerifyBeneficiaryRequest;
import com.fincore.nexus.dto.response.BeneficiaryResponse;
import com.fincore.nexus.entity.Beneficiary;
import com.fincore.nexus.entity.BeneficiaryStatus;
import com.fincore.nexus.entity.BeneficiaryType;
import com.fincore.nexus.entity.Customer;
import com.fincore.nexus.exception.DuplicateResourceException;
import com.fincore.nexus.exception.ResourceNotFoundException;
import com.fincore.nexus.repository.BeneficiaryRepository;
import com.fincore.nexus.repository.CustomerRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class BeneficiaryService {

    private static final Pattern ACCOUNT_NUMBER_PATTERN = Pattern.compile("^(\\d{9,18}|\\d{4}-\\d{4}-\\d{4})$");
    private static final Pattern IFSC_PATTERN = Pattern.compile("^[A-Z]{4}0[A-Z0-9]{6}$");
    private static final Pattern UPI_PATTERN = Pattern.compile("^[a-zA-Z0-9._-]{2,256}@[a-zA-Z]{2,64}$");

    private final BeneficiaryRepository beneficiaryRepository;
    private final CustomerRepository customerRepository;
    private final AuditService auditService;

    public BeneficiaryService(BeneficiaryRepository beneficiaryRepository,
                              CustomerRepository customerRepository,
                              AuditService auditService) {
        this.beneficiaryRepository = beneficiaryRepository;
        this.customerRepository = customerRepository;
        this.auditService = auditService;
    }

    @Transactional
    public BeneficiaryResponse addBeneficiary(CreateBeneficiaryRequest req, String actor, String ip) {
        Customer customer = customerRepository.findById(req.customerId())
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found with ID: " + req.customerId()));

        Beneficiary beneficiary = new Beneficiary();
        beneficiary.setId(UUID.randomUUID());
        beneficiary.setCustomer(customer);
        beneficiary.setBeneficiaryName(req.beneficiaryName().trim());
        beneficiary.setBeneficiaryType(req.beneficiaryType());
        beneficiary.setBankName(req.bankName() != null ? req.bankName().trim() : null);
        beneficiary.setVerified(false);
        beneficiary.setStatus(BeneficiaryStatus.PENDING_VERIFICATION);

        if (req.beneficiaryType() == BeneficiaryType.BANK_ACCOUNT) {
            String accNum = req.accountNumber() != null ? req.accountNumber().trim() : "";
            String ifsc = req.ifscCode() != null ? req.ifscCode().trim().toUpperCase() : "";
            if (!ACCOUNT_NUMBER_PATTERN.matcher(accNum).matches()) {
                throw new IllegalArgumentException("Invalid beneficiary account number format. Expected 9-18 digits or XXXX-XXXX-XXXX");
            }
            if (!IFSC_PATTERN.matcher(ifsc).matches()) {
                throw new IllegalArgumentException("Invalid IFSC code format. Expected 11 characters e.g. FINC0000123");
            }
            if (beneficiaryRepository.existsByCustomerIdAndAccountNumberAndIfscCode(customer.getId(), accNum, ifsc)) {
                throw new DuplicateResourceException("Beneficiary with this account number and IFSC already exists for customer");
            }
            beneficiary.setAccountNumber(accNum);
            beneficiary.setIfscCode(ifsc);
        } else {
            String upiId = req.upiId() != null ? req.upiId().trim().toLowerCase() : "";
            if (!UPI_PATTERN.matcher(upiId).matches()) {
                throw new IllegalArgumentException("Invalid UPI ID / VPA format. Expected e.g. name@bank");
            }
            if (beneficiaryRepository.existsByCustomerIdAndUpiId(customer.getId(), upiId)) {
                throw new DuplicateResourceException("Beneficiary with this UPI ID already exists for customer");
            }
            beneficiary.setUpiId(upiId);
        }

        Beneficiary saved = beneficiaryRepository.save(beneficiary);

        auditService.logAction(actor, "BENEFICIARY_CREATE", "BENEFICIARY", saved.getId().toString(),
                "SUCCESS", ip, "Added " + saved.getBeneficiaryType() + " beneficiary " + saved.getBeneficiaryName());

        return BeneficiaryResponse.fromEntity(saved);
    }

    @Transactional
    public BeneficiaryResponse verifyBeneficiary(UUID id, VerifyBeneficiaryRequest req, String actor, String ip) {
        Beneficiary beneficiary = beneficiaryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Beneficiary not found with ID: " + id));

        boolean approved = req == null || req.approved();
        if (approved) {
            // Re-validate structural details before marking verified
            if (beneficiary.getBeneficiaryType() == BeneficiaryType.BANK_ACCOUNT) {
                if (beneficiary.getAccountNumber() == null || !ACCOUNT_NUMBER_PATTERN.matcher(beneficiary.getAccountNumber()).matches()
                        || beneficiary.getIfscCode() == null || !IFSC_PATTERN.matcher(beneficiary.getIfscCode()).matches()) {
                    throw new IllegalArgumentException("Beneficiary bank account or IFSC failed structural verification");
                }
            } else if (beneficiary.getUpiId() == null || !UPI_PATTERN.matcher(beneficiary.getUpiId()).matches()) {
                throw new IllegalArgumentException("Beneficiary UPI ID failed structural verification");
            }
            beneficiary.setVerified(true);
            beneficiary.setStatus(BeneficiaryStatus.VERIFIED);
            beneficiary.setVerifiedAt(Instant.now());
            beneficiary.setVerificationNotes(req != null && req.notes() != null ? req.notes() : "Beneficiary verified");
        } else {
            beneficiary.setVerified(false);
            beneficiary.setStatus(BeneficiaryStatus.REJECTED);
            beneficiary.setVerificationNotes(req.notes() != null ? req.notes() : "Beneficiary verification rejected");
        }

        Beneficiary saved = beneficiaryRepository.save(beneficiary);
        auditService.logAction(actor, "BENEFICIARY_VERIFY", "BENEFICIARY", id.toString(),
                "SUCCESS", ip, "Status=" + saved.getStatus());

        return BeneficiaryResponse.fromEntity(saved);
    }

    @Transactional(readOnly = true)
    public List<BeneficiaryResponse> listByCustomer(UUID customerId) {
        if (!customerRepository.existsById(customerId)) {
            throw new ResourceNotFoundException("Customer not found with ID: " + customerId);
        }
        return beneficiaryRepository.findByCustomerIdOrderByCreatedAtDesc(customerId)
                .stream()
                .map(BeneficiaryResponse::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public BeneficiaryResponse getById(UUID id) {
        Beneficiary beneficiary = beneficiaryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Beneficiary not found with ID: " + id));
        return BeneficiaryResponse.fromEntity(beneficiary);
    }

    @Transactional
    public void deleteBeneficiary(UUID id, String actor, String ip) {
        Beneficiary beneficiary = beneficiaryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Beneficiary not found with ID: " + id));
        beneficiaryRepository.delete(beneficiary);
        auditService.logAction(actor, "BENEFICIARY_DELETE", "BENEFICIARY", id.toString(),
                "SUCCESS", ip, "Deleted beneficiary " + beneficiary.getBeneficiaryName());
    }
}

