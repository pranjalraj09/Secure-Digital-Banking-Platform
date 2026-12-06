package com.fincore.nexus.repository;

import com.fincore.nexus.entity.Customer;
import com.fincore.nexus.entity.KycStatus;
import org.springframework.data.jpa.repository.JpaRepository;


import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CustomerRepository extends JpaRepository<Customer, UUID> {

    Optional<Customer> findByEmail(String email);

    boolean existsByEmail(String email);

    List<Customer> findByKycStatus(KycStatus kycStatus);
}