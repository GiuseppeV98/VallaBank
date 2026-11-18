
package com.vallabank.backend.security;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface CustomerCredentialsRepository
        extends JpaRepository<CustomerCredentials, UUID> {

    Optional<CustomerCredentials> findByCustomer_Email(
            String email
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT c
            FROM CustomerCredentials c
            JOIN c.customer customer
            WHERE customer.email = :email
            """)
    Optional<CustomerCredentials> lockByEmail(
            @Param("email") String email
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT c
            FROM CustomerCredentials c
            WHERE c.customerId = :customerId
            """)
    Optional<CustomerCredentials> lockByCustomerId(
            @Param("customerId") UUID customerId
    );
}
