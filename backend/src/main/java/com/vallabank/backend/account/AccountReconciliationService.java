
package com.vallabank.backend.account;

import com.vallabank.backend.security.AccountOwnershipGuard;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.UUID;

@Service
public class AccountReconciliationService {

    private final AccountReconciliationRepository repository;
    private final AccountOwnershipGuard ownershipGuard;

    public AccountReconciliationService(
            AccountReconciliationRepository repository,
            AccountOwnershipGuard ownershipGuard
    ) {
        this.repository = repository;
        this.ownershipGuard = ownershipGuard;
    }

    @Transactional(
            readOnly = true,
            isolation = Isolation.REPEATABLE_READ
    )
    public AccountReconciliationResponse reconcile(
            UUID accountId
    ) {

        // 1. Verifica della proprietà del conto.
        ownershipGuard.requireAccountOwner(accountId);

        // 2. Lettura dei dati aggregati dal database.
        var totals = repository.calculateTotals(accountId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Account not found"
                ));

        // 3. Ricostruzione del saldo dai movimenti.
        BigDecimal calculatedBalance =
                totals.totalCredits()
                        .subtract(totals.totalDebits());

        // 4. Differenza rispetto al saldo registrato.
        BigDecimal difference =
                totals.recordedBalance()
                        .subtract(calculatedBalance);

        // 5. Verifica della corrispondenza.
        boolean consistent =
                difference.compareTo(BigDecimal.ZERO) == 0;

        // 6. Costruzione del risultato.
        return new AccountReconciliationResponse(
                totals.accountId(),
                totals.currency(),
                totals.accountStatus(),
                totals.movementCount(),
                totals.totalCredits(),
                totals.totalDebits(),
                calculatedBalance,
                totals.recordedBalance(),
                difference,
                consistent
        );
    }
}
