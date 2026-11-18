
package com.vallabank.backend.account;

import com.vallabank.backend.customer.Customer;
import com.vallabank.backend.customer.CustomerRepository;
import com.vallabank.backend.security.CustomerCredentials;
import com.vallabank.backend.security.CustomerCredentialsRepository;

import jakarta.servlet.ServletException;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@SpringBootTest
@AutoConfigureMockMvc
class AccountStatusHistoryRollbackIntegrationTest {

    private static final String PASSWORD =
            "PasswordValida123!";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private CustomerCredentialsRepository credentialsRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private DemoIbanGenerator ibanGenerator;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @MockitoBean
    private AccountStatusHistoryRepository historyRepository;

    @MockitoBean
    private JavaMailSender mailSender;

    private UUID customerId;
    private UUID accountId;
    private String email;

    @Test
    void auditFailureRollsBackAccountStatus() throws Exception {

        email = "rollback-" + UUID.randomUUID()
                + "@example.com";

        // FASE 1:
        // Creiamo e confermiamo i dati iniziali.
        TransactionTemplate transaction =
                new TransactionTemplate(transactionManager);

        transaction.executeWithoutResult(status -> {

            Customer customer = customerRepository.saveAndFlush(
                    new Customer("Mario", "Rossi", email)
            );

            customerId = customer.getId();

            CustomerCredentials credentials =
                    new CustomerCredentials(
                            customer,
                            passwordEncoder.encode(PASSWORD)
                    );

            credentials.activate();

            credentialsRepository.saveAndFlush(credentials);

            Account account = accountRepository.saveAndFlush(
                    new Account(
                            customer,
                            ibanGenerator.nextDemoIban()
                    )
            );

            accountId = account.getId();
        });

        // FASE 2:
        // Il conto è stato realmente salvato come ACTIVE.
        String initialStatus = jdbcTemplate.queryForObject(
                """
                SELECT status
                FROM accounts
                WHERE id = ?
                """,
                String.class,
                accountId
        );

        assertEquals("ACTIVE", initialStatus);

        // FASE 3:
        // Simuliamo un errore durante il salvataggio
        // dell'evento di audit.
        doThrow(
                new IllegalStateException(
                        "Errore audit simulato"
                )
        ).when(historyRepository).appendEvent(
                eq(accountId),
                eq(customerId),
                eq("ACTIVE"),
                eq("BLOCKED")
        );

        // FASE 4:
        // La richiesta deve fallire a causa del problema
        // simulato nel componente di audit.
        assertThrows(
                ServletException.class,
                () -> mockMvc.perform(
                        post(
                                "/api/me/accounts/{id}/block",
                                accountId
                        )
                                .with(httpBasic(email, PASSWORD))
                                .with(csrf())
                                .with(request -> {
                                    request.setRemoteAddr(
                                            "198.51.100.250"
                                    );
                                    return request;
                                })
                )
        );

        // FASE 5:
        // Rileggiamo direttamente da PostgreSQL.
        String finalStatus = jdbcTemplate.queryForObject(
                """
                SELECT status
                FROM accounts
                WHERE id = ?
                """,
                String.class,
                accountId
        );

        assertEquals(
                "ACTIVE",
                finalStatus,
                "Il cambio di stato deve essere annullato"
        );

        // FASE 6:
        // Nessun evento deve risultare registrato.
        Long events = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM account_status_history
                WHERE account_id = ?
                """,
                Long.class,
                accountId
        );

        assertNotNull(events);
        assertEquals(0L, events.longValue());
    }

    @AfterEach
    void cleanup() {

        if (customerId == null) {
            return;
        }

        TransactionTemplate transaction =
                new TransactionTemplate(transactionManager);

        transaction.executeWithoutResult(status -> {

            if (accountId != null) {

                jdbcTemplate.update(
                        """
                        DELETE FROM account_status_history
                        WHERE account_id = ?
                        """,
                        accountId
                );

                jdbcTemplate.update(
                        """
                        DELETE FROM accounts
                        WHERE id = ?
                        """,
                        accountId
                );
            }

            jdbcTemplate.update(
                    """
                    DELETE FROM customer_credentials
                    WHERE customer_id = ?
                    """,
                    customerId
            );

            jdbcTemplate.update(
                    """
                    DELETE FROM customers
                    WHERE id = ?
                    """,
                    customerId
            );
        });
    }
}
