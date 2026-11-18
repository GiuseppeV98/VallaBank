
package com.vallabank.backend.account;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Repository
public class AccountStatusHistoryRepository {

    private final JdbcTemplate jdbcTemplate;

    public AccountStatusHistoryRepository(
            JdbcTemplate jdbcTemplate
    ) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void appendEvent(
            UUID accountId,
            UUID actorCustomerId,
            String oldStatus,
            String newStatus
    ) {

        jdbcTemplate.update(
                """
                INSERT INTO account_status_history (
                    account_id,
                    actor_customer_id,
                    old_status,
                    new_status
                )
                VALUES (?, ?, ?, ?)
                """,
                accountId,
                actorCustomerId,
                oldStatus,
                newStatus
        );
    }

    public List<AccountStatusEventResponse> findLatest(
            UUID accountId,
            int size,
            long offset
    ) {

        return jdbcTemplate.query(
                """
                SELECT
                    id,
                    old_status,
                    new_status,
                    occurred_at
                FROM account_status_history
                WHERE account_id = ?
                ORDER BY occurred_at DESC, id DESC
                LIMIT ? OFFSET ?
                """,
                (rs, rowNum) -> new AccountStatusEventResponse(
                        rs.getLong("id"),
                        rs.getString("old_status"),
                        rs.getString("new_status"),
                        rs.getObject(
                                "occurred_at",
                                OffsetDateTime.class
                        )
                ),
                accountId,
                size,
                offset
        );
    }

    public long countByAccountId(UUID accountId) {

        Long count = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM account_status_history
                WHERE account_id = ?
                """,
                Long.class,
                accountId
        );

        if (count == null) {
            throw new IllegalStateException(
                    "Impossibile contare gli eventi del conto"
            );
        }

        return count;
    }
}
