
package com.vallabank.backend.account;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class AccountReconciliationRepository {

    private final JdbcTemplate jdbcTemplate;

    public AccountReconciliationRepository(
            JdbcTemplate jdbcTemplate
    ) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public record AccountTotals(
            UUID accountId,
            String currency,
            String accountStatus,
            BigDecimal recordedBalance,
            long movementCount,
            BigDecimal totalCredits,
            BigDecimal totalDebits
    ) {}

    public Optional<AccountTotals> calculateTotals(
            UUID accountId
    ) {

        List<AccountTotals> results = jdbcTemplate.query(
                """
                SELECT
                    a.id AS account_id,
                    a.currency,
                    a.status AS account_status,
                    a.balance AS recorded_balance,

                    COUNT(t.id) AS movement_count,

                    COALESCE(
                        SUM(t.amount) FILTER (
                            WHERE t.transaction_type IN (
                                'DEPOSIT',
                                'TRANSFER_IN'
                            )
                        ),
                        0
                    ) AS total_credits,

                    COALESCE(
                        SUM(t.amount) FILTER (
                            WHERE t.transaction_type IN (
                                'WITHDRAWAL',
                                'TRANSFER_OUT'
                            )
                        ),
                        0
                    ) AS total_debits

                FROM accounts a

                LEFT JOIN account_transactions t
                    ON t.account_id = a.id

                WHERE a.id = ?

                GROUP BY
                    a.id,
                    a.currency,
                    a.status,
                    a.balance
                """,
                (rs, rowNum) -> new AccountTotals(
                        rs.getObject("account_id", UUID.class),
                        rs.getString("currency").strip(),
                        rs.getString("account_status"),
                        rs.getBigDecimal("recorded_balance"),
                        rs.getLong("movement_count"),
                        rs.getBigDecimal("total_credits"),
                        rs.getBigDecimal("total_debits")
                ),
                accountId
        );

        return results.stream().findFirst();
    }
}
