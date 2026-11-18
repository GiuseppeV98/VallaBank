
package com.vallabank.backend.transaction;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;


import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface AccountTransactionRepository
        extends JpaRepository<AccountTransaction, UUID> {

    Page<AccountTransaction> findByAccount_Id(
            UUID accountId,
            Pageable pageable
    );
    List<AccountTransaction> findByTransferId(UUID transferId);

@Query(
    value = """
        SELECT t
        FROM AccountTransaction t
        JOIN FETCH t.account a
        JOIN a.customer c
        WHERE c.email = :email
        """,
    countQuery = """
        SELECT COUNT(t)
        FROM AccountTransaction t
        JOIN t.account a
        JOIN a.customer c
        WHERE c.email = :email
        """
)
Page<AccountTransaction> findAllByCustomerEmail(
        @Param("email") String email,
        Pageable pageable
);

}
