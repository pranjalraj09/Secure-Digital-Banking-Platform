package com.fincore.nexus.repository;

import com.fincore.nexus.entity.KycSubmission;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface KycSubmissionRepository extends JpaRepository<KycSubmission, UUID> {

    Optional<SubmissionMetadata> findMetadataByCustomerId(UUID customerId);

    Optional<KycSubmission> findByCustomerIdAndSubmissionId(UUID customerId, UUID submissionId);

    interface SubmissionMetadata {
        UUID getSubmissionId();

        Instant getSubmittedAt();
    }
}
