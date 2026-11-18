
package com.vallabank.backend.account;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AccountRepository
        extends JpaRepository<Account, UUID> {

    Optional<Account> findByIban(String iban);

    boolean existsByIban(String iban);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Account a WHERE a.id = :id")
    Optional<Account> findByIdForUpdate(
            @Param("id") UUID id
    );

    @Query("""
            SELECT a
            FROM Account a
            JOIN FETCH a.customer c
            WHERE c.email = :email
            ORDER BY a.createdAt ASC
            """)
    List<Account> findAllByOwnerEmail(
            @Param("email") String email
    );
}
