
package com.vallabank.backend.customer;

import com.vallabank.backend.security.CustomerCredentials;
import com.vallabank.backend.security.CustomerCredentialsRepository;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class CustomerAccountOpeningConcurrencyIntegrationTest {

    private static final String PASSWORD =
            "PasswordValida123!";

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private CustomerCredentialsRepository credentialsRepository;

    @Autowired
    private CustomerAccountOpeningService openingService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private final List<UUID> createdCustomerIds =
            new ArrayList<>();

    private record TestCustomer(
            UUID id,
            String email
    ) {}

    private record Attempt(
            int status,
            UUID accountId,
            String iban
    ) {}

    // 1. PREPARAZIONE DI UN CLIENTE DI TEST

    private TestCustomer createActiveCustomer() {

        String email = "concurrency-"
                + UUID.randomUUID()
                + "@example.com";

        TransactionTemplate transaction =
                new TransactionTemplate(transactionManager);

        TestCustomer result = transaction.execute(status -> {

            Customer customer = customerRepository.saveAndFlush(
                    new Customer("Mario", "Rossi", email)
            );

            CustomerCredentials credentials =
                    new CustomerCredentials(
                            customer,
                            passwordEncoder.encode(PASSWORD)
                    );

            credentials.activate();

            credentialsRepository.saveAndFlush(credentials);

            return new TestCustomer(
                    customer.getId(),
                    email
            );
        });

        assertNotNull(result);

        createdCustomerIds.add(result.id());

        return result;
    }

    // 2. ESECUZIONE DI UNA SINGOLA APERTURA

    private Attempt attempt(
            String email,
            UUID idempotencyKey
    ) {

        try {

            var result = openingService.openAccount(
                    email,
                    idempotencyKey
            );

            return new Attempt(
                    result.created() ? 201 : 200,
                    result.account().id(),
                    result.account().iban()
            );

        } catch (ResponseStatusException exception) {

            return new Attempt(
                    exception.getStatusCode().value(),
                    null,
                    null
            );
        }
    }

    // 3. AVVIO COORDINATO DI DUE RICHIESTE

    private List<Attempt> runConcurrently(
            String firstEmail,
            UUID firstKey,
            String secondEmail,
            UUID secondKey
    ) throws Exception {

        ExecutorService executor =
                Executors.newFixedThreadPool(2);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try {

            Future<Attempt> first = executor.submit(() -> {

                ready.countDown();

                if (!start.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException(
                            "Timeout avvio primo thread"
                    );
                }

                return attempt(firstEmail, firstKey);
            });

            Future<Attempt> second = executor.submit(() -> {

                ready.countDown();

                if (!start.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException(
                            "Timeout avvio secondo thread"
                    );
                }

                return attempt(secondEmail, secondKey);
            });

            assertTrue(
                    ready.await(10, TimeUnit.SECONDS),
                    "I thread non sono pronti"
            );

            start.countDown();

            return List.of(
                    first.get(20, TimeUnit.SECONDS),
                    second.get(20, TimeUnit.SECONDS)
            );

        } finally {

            start.countDown();

            executor.shutdownNow();

            assertTrue(
                    executor.awaitTermination(
                            10,
                            TimeUnit.SECONDS
                    ),
                    "Thread non terminati"
            );
        }
    }

    // 4. CONTEGGIO CONTI REALMENTE SALVATI

    private long countAccounts(UUID customerId) {

        Long count = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM accounts
                WHERE customer_id = ?
                """,
                Long.class,
                customerId
        );

        assertNotNull(count);
        return count;
    }

    // TEST 1: STESSA CHIAVE, DUE RICHIESTE

    @Test
    void sameKeyCreatesOnlyOneAccount() throws Exception {

        TestCustomer customer = createActiveCustomer();

        UUID key = UUID.randomUUID();

        List<Attempt> results = runConcurrently(
                customer.email(),
                key,
                customer.email(),
                key
        );

        Set<Integer> statuses = results.stream()
                .map(Attempt::status)
                .collect(Collectors.toSet());

        assertEquals(
                Set.of(201, 200),
                statuses
        );

        assertNotNull(results.get(0).accountId());

        assertEquals(
                results.get(0).accountId(),
                results.get(1).accountId()
        );

        assertEquals(
                results.get(0).iban(),
                results.get(1).iban()
        );

        assertEquals(
                1,
                countAccounts(customer.id())
        );

        Long savedRequests = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM customer_account_opening_requests
                WHERE customer_id = ?
                  AND idempotency_key = ?
                """,
                Long.class,
                customer.id(),
                key
        );

        assertNotNull(savedRequests);
        assertEquals(1L, savedRequests.longValue());
    }

    // TEST 2: DUE RICHIESTE DIVERSE AL LIMITE DEI CONTI

    @Test
    void concurrentRequestsCannotExceedThreeAccounts()
            throws Exception {

        TestCustomer customer = createActiveCustomer();

        openingService.openAccount(
                customer.email(),
                UUID.randomUUID()
        );

        openingService.openAccount(
                customer.email(),
                UUID.randomUUID()
        );

        assertEquals(
                2,
                countAccounts(customer.id())
        );

        List<Attempt> results = runConcurrently(
                customer.email(),
                UUID.randomUUID(),
                customer.email(),
                UUID.randomUUID()
        );

        Set<Integer> statuses = results.stream()
                .map(Attempt::status)
                .collect(Collectors.toSet());

        assertEquals(
                Set.of(201, 409),
                statuses
        );

        assertEquals(
                3,
                countAccounts(customer.id())
        );
    }

    // TEST 3: CLIENTI DIVERSI CON LA STESSA CHIAVE

    @Test
    void sameKeyForDifferentCustomersCreatesSeparateAccounts()
            throws Exception {

        TestCustomer mario = createActiveCustomer();
        TestCustomer luca = createActiveCustomer();

        UUID sharedKey = UUID.randomUUID();

        List<Attempt> results = runConcurrently(
                mario.email(),
                sharedKey,
                luca.email(),
                sharedKey
        );

        assertEquals(201, results.get(0).status());
        assertEquals(201, results.get(1).status());

        assertNotNull(results.get(0).accountId());
        assertNotNull(results.get(1).accountId());

        assertNotEquals(
                results.get(0).accountId(),
                results.get(1).accountId()
        );

        assertNotEquals(
                results.get(0).iban(),
                results.get(1).iban()
        );

        assertEquals(1, countAccounts(mario.id()));
        assertEquals(1, countAccounts(luca.id()));
    }

    // TEST 4: LA CHIAVE GIA' UTILIZZATA FUNZIONA ANCHE AL LIMITE

    @Test
    void replayStillWorksWhenCustomerHasThreeAccounts() {

        TestCustomer customer = createActiveCustomer();

        UUID firstKey = UUID.randomUUID();

        var first = openingService.openAccount(
                customer.email(),
                firstKey
        );

        openingService.openAccount(
                customer.email(),
                UUID.randomUUID()
        );

        openingService.openAccount(
                customer.email(),
                UUID.randomUUID()
        );

        assertEquals(3, countAccounts(customer.id()));

        var replay = openingService.openAccount(
                customer.email(),
                firstKey
        );

        assertFalse(replay.created());

        assertEquals(
                first.account().id(),
                replay.account().id()
        );

        assertEquals(3, countAccounts(customer.id()));
    }

    // 5. PULIZIA DEI DATI DI TEST

    @AfterEach
    void cleanup() {

        TransactionTemplate transaction =
                new TransactionTemplate(transactionManager);

        transaction.executeWithoutResult(status -> {

            for (UUID customerId : createdCustomerIds) {

                jdbcTemplate.update(
                        """
                        DELETE FROM customer_account_opening_requests
                        WHERE customer_id = ?
                        """,
                        customerId
                );

                jdbcTemplate.update(
                        """
                        DELETE FROM accounts
                        WHERE customer_id = ?
                        """,
                        customerId
                );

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
            }
        });

        createdCustomerIds.clear();
    }
}
