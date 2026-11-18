
package com.vallabank.backend.account;

import com.vallabank.backend.customer.Customer;
import com.vallabank.backend.customer.CustomerRepository;
import com.vallabank.backend.security.CustomerCredentials;
import com.vallabank.backend.security.CustomerCredentialsRepository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AccountStatusHistoryIntegrationTest {

    private static final String PASSWORD = "PasswordValida123!";

    private static final AtomicInteger NEXT_IP =
            new AtomicInteger(210);

    private final String testIp =
            "198.51.100." + NEXT_IP.getAndIncrement();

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

    @MockitoBean
    private JavaMailSender mailSender;

    private record TestUser(Customer customer, String email) {}

    private TestUser createUser() {

        String email = "history-"
                + UUID.randomUUID()
                + "@example.com";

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

        return new TestUser(customer, email);
    }

    private Account createAccount(TestUser user) {

        return accountRepository.saveAndFlush(
                new Account(
                        user.customer(),
                        ibanGenerator.nextDemoIban()
                )
        );
    }

    private ResultActions change(
            TestUser user,
            Account account,
            String action
    ) throws Exception {

        return mockMvc.perform(
                post(
                        "/api/me/accounts/{id}/{action}",
                        account.getId(),
                        action
                )
                        .with(httpBasic(user.email(), PASSWORD))
                        .with(csrf())
                        .with(request -> {
                            request.setRemoteAddr(testIp);
                            return request;
                        })
        );
    }

    private ResultActions history(
            TestUser user,
            UUID accountId,
            int page,
            int size
    ) throws Exception {

        return mockMvc.perform(
                get(
                        "/api/me/accounts/{id}/status-history",
                        accountId
                )
                        .param("page", String.valueOf(page))
                        .param("size", String.valueOf(size))
                        .with(httpBasic(user.email(), PASSWORD))
                        .with(request -> {
                            request.setRemoteAddr(testIp);
                            return request;
                        })
        );
    }

    private long countEvents(UUID accountId) {

        Long count = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM account_status_history
                WHERE account_id = ?
                """,
                Long.class,
                accountId
        );

        assertNotNull(count);
        return count;
    }

    @Test
    void blockingCreatesHistoryWithCorrectActor()
            throws Exception {

        TestUser user = createUser();
        Account account = createAccount(user);

        change(user, account, "block")
                .andExpect(status().isNoContent());

        assertEquals(1, countEvents(account.getId()));

        UUID recordedActor = jdbcTemplate.queryForObject(
                """
                SELECT actor_customer_id
                FROM account_status_history
                WHERE account_id = ?
                """,
                UUID.class,
                account.getId()
        );

        assertEquals(
                user.customer().getId(),
                recordedActor
        );

        history(user, account.getId(), 0, 20)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.events[0].oldStatus")
                        .value("ACTIVE"))
                .andExpect(jsonPath("$.events[0].newStatus")
                        .value("BLOCKED"))
                .andExpect(jsonPath("$.events[0].occurredAt")
                        .exists());
    }

    @Test
    void repeatedOperationsDoNotCreateDuplicateEvents()
            throws Exception {

        TestUser user = createUser();
        Account account = createAccount(user);

        change(user, account, "block")
                .andExpect(status().isNoContent());

        change(user, account, "block")
                .andExpect(status().isNoContent());

        assertEquals(1, countEvents(account.getId()));

        change(user, account, "unblock")
                .andExpect(status().isNoContent());

        change(user, account, "unblock")
                .andExpect(status().isNoContent());

        assertEquals(2, countEvents(account.getId()));

        change(user, account, "close")
                .andExpect(status().isNoContent());

        change(user, account, "close")
                .andExpect(status().isNoContent());

        assertEquals(3, countEvents(account.getId()));

        history(user, account.getId(), 0, 20)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.events[0].newStatus")
                        .value("CLOSED"));
    }

    @Test
    void invalidTransitionsDoNotProduceHistory()
            throws Exception {

        TestUser user = createUser();
        Account account = createAccount(user);

        account.deposit(new BigDecimal("10.00"));
        accountRepository.saveAndFlush(account);

        change(user, account, "close")
                .andExpect(status().isConflict());

        assertEquals(0, countEvents(account.getId()));

        change(user, account, "block")
                .andExpect(status().isNoContent());

        change(user, account, "close")
                .andExpect(status().isConflict());

        assertEquals(1, countEvents(account.getId()));
        assertEquals("BLOCKED", account.getStatus());
    }

    @Test
    void anotherCustomerCannotReadHistory()
            throws Exception {

        TestUser mario = createUser();
        TestUser luca = createUser();

        Account account = createAccount(mario);

        change(mario, account, "block")
                .andExpect(status().isNoContent());

        history(luca, account.getId(), 0, 20)
                .andExpect(status().isForbidden());

        history(mario, UUID.randomUUID(), 0, 20)
                .andExpect(status().isNotFound());

        mockMvc.perform(
                get(
                        "/api/me/accounts/{id}/status-history",
                        account.getId()
                )
                        .with(request -> {
                            request.setRemoteAddr(testIp);
                            return request;
                        })
        ).andExpect(status().isUnauthorized());
    }

    @Test
    void historyPaginationIsCorrect()
            throws Exception {

        TestUser user = createUser();
        Account account = createAccount(user);

        for (String action : new String[] {
                "block", "unblock",
                "block", "unblock",
                "close"
        }) {
            change(user, account, action)
                    .andExpect(status().isNoContent());
        }

        assertEquals(5, countEvents(account.getId()));

        history(user, account.getId(), 0, 2)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.events.length()").value(2))
                .andExpect(jsonPath("$.events[0].newStatus")
                        .value("CLOSED"));

        history(user, account.getId(), 1, 2)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.events.length()").value(2));

        history(user, account.getId(), 2, 2)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.events.length()").value(1));

        history(user, account.getId(), -1, 20)
                .andExpect(status().isBadRequest());

        history(user, account.getId(), 0, 101)
                .andExpect(status().isBadRequest());
    }

    @Test
    void unchangedAccountHasEmptyHistory()
            throws Exception {

        TestUser user = createUser();
        Account account = createAccount(user);

        history(user, account.getId(), 0, 20)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.events.length()").value(0))
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.totalPages").value(0));
    }
}
