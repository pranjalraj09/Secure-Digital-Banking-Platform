package com.fincore.nexus.service;

import com.fincore.nexus.dto.request.KycUpdateRequest;
import com.fincore.nexus.dto.response.KycResponse;
import com.fincore.nexus.entity.Customer;
import com.fincore.nexus.entity.KycStatus;
import com.fincore.nexus.entity.KycSubmission;
import com.fincore.nexus.exception.KycSubmissionConflictException;
import com.fincore.nexus.exception.ResourceNotFoundException;
import com.fincore.nexus.repository.CustomerRepository;
import com.fincore.nexus.repository.KycSubmissionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

@Service
public class KycService {

    private static final Logger log = LoggerFactory.getLogger(KycService.class);
    private static final int MAX_DOCUMENT_SIZE = 2 * 1024 * 1024;
    private static final byte[] PDF_SIGNATURE = HexFormat.of().parseHex("255044462d");
    private static final byte[] JPEG_SIGNATURE = HexFormat.of().parseHex("ffd8ff");
    private static final byte[] PNG_SIGNATURE = HexFormat.of().parseHex("89504e470d0a1a0a");

    private final CustomerRepository customerRepository;
    private final KycSubmissionRepository submissionRepository;
    private final AuditService auditService;

    public KycService(CustomerRepository customerRepository, KycSubmissionRepository submissionRepository, AuditService auditService) {
        this.customerRepository = customerRepository;
        this.submissionRepository = submissionRepository;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<KycResponse> getCustomersByKycStatus(KycStatus status) {
        return customerRepository.findByKycStatus(status)
                .stream()
                .map(KycResponse::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public KycResponse getKycStatus(UUID customerId) {
        Customer customer = customerRepository.findById(customerId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found with ID: " + customerId));
        return response(customer, submissionRepository.findMetadataByCustomerId(customerId).orElse(null));
    }

    @Transactional
    public KycResponse submitDocuments(UUID customerId, MultipartFile identity, MultipartFile address, String actor, String ip)
            throws IOException {
        byte[] identityContent = readDocument(identity);
        byte[] addressContent = readDocument(address);
        KycSubmission submission = new KycSubmission(customerId, identityContent, documentExtension(identityContent),
                addressContent, documentExtension(addressContent));

        Customer customer = customerRepository.findByIdWithLock(customerId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found with ID: " + customerId));
        if (customer.getKycStatus() == KycStatus.PENDING && submissionRepository.existsById(customerId)) {
            throw new KycSubmissionConflictException("Your documents are already awaiting review.");
        }
        customer.setKycStatus(KycStatus.PENDING);
        customer.setKycNotes(null);
        submissionRepository.save(submission);
        auditService.logAction(actor, "KYC_DOCUMENTS_SUBMITTED", "CUSTOMER", customerId.toString(), "SUCCESS", ip, null);
        return KycResponse.fromEntity(customer, submission.getSubmissionId(), submission.getSubmittedAt());
    }

    @Transactional(readOnly = true)
    public KycSubmission.Document getDocument(UUID customerId, UUID submissionId, String type) {
        KycSubmission submission = submissionRepository.findByCustomerIdAndSubmissionId(customerId, submissionId)
                .orElseThrow(() -> new ResourceNotFoundException("KYC document not found."));
        return submission.getDocument(type);
    }

    @Transactional
    public KycResponse updateKycStatus(UUID customerId, KycUpdateRequest req, String actor, String ip) {
        Customer customer = customerRepository.findByIdWithLock(customerId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found with ID: " + customerId));
        KycSubmissionRepository.SubmissionMetadata submission = submissionRepository.findMetadataByCustomerId(customerId).orElse(null);
        if (req.submissionId() != null && (submission == null || !req.submissionId().equals(submission.getSubmissionId()))) {
            throw new KycSubmissionConflictException("The customer's documents changed. Reload the review before saving.");
        }

        KycStatus oldStatus = customer.getKycStatus();
        customer.setKycStatus(req.status());
        if (req.notes() != null && !req.notes().isBlank()) {
            customer.setKycNotes(req.notes());
        }
        if (req.riskLevel() != null) {
            customer.setRiskLevel(req.riskLevel());
        }

        Customer updated = customerRepository.save(customer);

        String metadata = String.format("{\"oldStatus\":\"%s\",\"newStatus\":\"%s\",\"riskLevel\":\"%s\"}",
                oldStatus, req.status(), updated.getRiskLevel());

        auditService.logAction(actor, "KYC_STATUS_UPDATE", "CUSTOMER", customerId.toString(), "SUCCESS", ip, metadata);

        log.info("KYC status updated for customer {}: {} -> {}", customerId, oldStatus, req.status());
        return response(updated, submission);
    }

    private KycResponse response(Customer customer, KycSubmissionRepository.SubmissionMetadata submission) {
        return submission == null ? KycResponse.fromEntity(customer)
                : KycResponse.fromEntity(customer, submission.getSubmissionId(), submission.getSubmittedAt());
    }

    private byte[] readDocument(MultipartFile document) throws IOException {
        if (document.isEmpty() || document.getSize() > MAX_DOCUMENT_SIZE) {
            throw new IllegalArgumentException("Each KYC document must be a file of up to 2 MB.");
        }
        return document.getBytes();
    }

    private String documentExtension(byte[] content) {
        if (startsWith(content, PDF_SIGNATURE)) {
            return "pdf";
        }
        if (startsWith(content, JPEG_SIGNATURE)) {
            return "jpg";
        }
        if (startsWith(content, PNG_SIGNATURE)) {
            return "png";
        }
        throw new IllegalArgumentException("KYC documents must be PDF, JPEG, or PNG files.");
    }

    private boolean startsWith(byte[] content, byte[] signature) {
        return content.length > signature.length && Arrays.equals(content, 0, signature.length, signature, 0, signature.length);
    }
}
