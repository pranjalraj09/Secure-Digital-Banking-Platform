package com.fincore.nexus.entity;

import com.fincore.nexus.exception.ResourceNotFoundException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "kyc_submissions")
public class KycSubmission {

    @Id
    @Column(name = "customer_id")
    private UUID customerId;

    @Column(name = "submission_id", nullable = false, unique = true)
    private UUID submissionId;

    @Column(name = "submitted_at", nullable = false)
    private Instant submittedAt;

    @Column(name = "identity_document", nullable = false, columnDefinition = "bytea")
    private byte[] identityDocument;

    @Column(name = "identity_extension", nullable = false, length = 3)
    private String identityExtension;

    @Column(name = "address_document", nullable = false, columnDefinition = "bytea")
    private byte[] addressDocument;

    @Column(name = "address_extension", nullable = false, length = 3)
    private String addressExtension;

    protected KycSubmission() {
    }

    public KycSubmission(UUID customerId, byte[] identityDocument, String identityExtension,
                         byte[] addressDocument, String addressExtension) {
        this.customerId = customerId;
        this.submissionId = UUID.randomUUID();
        this.submittedAt = Instant.now();
        this.identityDocument = identityDocument;
        this.identityExtension = identityExtension;
        this.addressDocument = addressDocument;
        this.addressExtension = addressExtension;
    }

    public UUID getSubmissionId() {
        return submissionId;
    }

    public Instant getSubmittedAt() {
        return submittedAt;
    }

    public Document getDocument(String type) {
        return switch (type) {
            case "identity" -> new Document("identity", identityExtension, identityDocument);
            case "address" -> new Document("address", addressExtension, addressDocument);
            default -> throw new ResourceNotFoundException("KYC document not found.");
        };
    }

    public record Document(String type, String extension, byte[] content) {
        public String filename() {
            return type + "." + extension;
        }
    }
}
