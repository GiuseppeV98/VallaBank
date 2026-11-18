
package com.vallabank.backend.customer;

import com.vallabank.backend.account.Account;
import com.vallabank.backend.account.AccountRepository;
import com.vallabank.backend.account.AccountResponse;
import com.vallabank.backend.account.DemoIbanGenerator;
import com.vallabank.backend.security.CustomerCredentials;
import com.vallabank.backend.security.CustomerCredentialsRepository;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
public class CustomerAccountOpeningService {

    private static final int MAX_ACCOUNTS = 3;

    private final CustomerRepository customerRepository;
    private final CustomerCredentialsRepository credentialsRepository;
    private final AccountRepository accountRepository;
    private final DemoIbanGenerator ibanGenerator;
    private final JdbcTemplate jdbcTemplate;

    public CustomerAccountOpeningService(
            CustomerRepository customerRepository,
            CustomerCredentialsRepository credentialsRepository,
            AccountRepository accountRepository,
            DemoIbanGenerator ibanGenerator,
            JdbcTemplate jdbcTemplate
    ) {
        this.customerRepository = customerRepository;
        this.credentialsRepository = credentialsRepository;
        this.accountRepository = accountRepository;
        this.ibanGenerator = ibanGenerator;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public OpeningResult openAccount(
            String authenticatedEmail,
            UUID idempotencyKey
    ) {

        // FASE 1: identificazione e lock del proprietario.
        Customer customer = customerRepository
                .lockByEmail(authenticatedEmail)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "Cliente non disponibile"
                ));

        // FASE 2: verifica che le credenziali siano attive.
        boolean enabled = credentialsRepository
                .findByCustomer_Email(authenticatedEmail)
                .filter(CustomerCredentials::isEnabled)
                .isPresent();

        if (!enabled) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Cliente non abilitato"
            );
        }

        // FASE 3: controllo idempotenza.
        List<UUID> previousAccounts = jdbcTemplate.query(
                """
                SELECT account_id
                FROM customer_account_opening_requests
                WHERE customer_id = ?
                  AND idempotency_key = ?
                """,
                (rs, rowNum) ->
                        rs.getObject("account_id", UUID.class),
                customer.getId(),
                idempotencyKey
        );

        if (!previousAccounts.isEmpty()) {

            UUID existingAccountId = previousAccounts.getFirst();

            Account existingAccount = accountRepository
                    .findById(existingAccountId)
                    .orElseThrow(() -> new IllegalStateException(
                            "Apertura precedente non consistente"
                    ));

            return new OpeningResult(
                    toResponse(existingAccount),
                    false
            );
        }

        // FASE 4: numero massimo di conti.
        int currentAccounts = accountRepository
                .findAllByOwnerEmail(authenticatedEmail)
                .size();

        if (currentAccounts >= MAX_ACCOUNTS) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Numero massimo di conti raggiunto"
            );
        }

        // FASE 5: generazione identificativo dimostrativo.
        String iban = ibanGenerator.nextDemoIban();

        // FASE 6: creazione e salvataggio del conto.
        Account account = new Account(customer, iban);

        Account saved = accountRepository.saveAndFlush(account);

        // FASE 7: memorizzazione della chiave di idempotenza.
        jdbcTemplate.update(
                """
                INSERT INTO customer_account_opening_requests
                    (customer_id, idempotency_key, account_id)
                VALUES (?, ?, ?)
                """,
                customer.getId(),
                idempotencyKey,
                saved.getId()
        );

        // FASE 8: risultato per il controller.
        return new OpeningResult(
                toResponse(saved),
                true
        );
    }

    private AccountResponse toResponse(Account account) {

        return new AccountResponse(
                account.getId(),
                account.getCustomer().getId(),
                account.getIban(),
                account.getAccountType(),
                account.getCurrency(),
                account.getBalance(),
                account.getStatus()
        );
    }

    public record OpeningResult(
            AccountResponse account,
            boolean created
    ) {}
}
