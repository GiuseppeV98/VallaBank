
package com.vallabank.backend.account;

import com.vallabank.backend.customer.Customer;
import com.vallabank.backend.customer.CustomerRepository;
import com.vallabank.backend.security.CustomerCredentials;
import com.vallabank.backend.security.CustomerCredentialsRepository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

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
class AccountLifecycleIntegrationTest {

    private static final String PASSWORD =
            "PasswordValida123!";

    private static final AtomicInteger NEXT_IP =
            new AtomicInteger(140);

    private final String testIp =
            "192.0.2." + NEXT_IP.getAndIncrement();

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

        String email = "lifecycle-"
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

    private ResultActions lifecycle(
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

    private ResultActions deposit(
            TestUser user,
            Account account,
            String amount
    ) throws Exception {

        return mockMvc.perform(
                post("/api/accounts/{id}/deposits", account.getId())
                        .with(httpBasic(user.email(), PASSWORD))
                        .with(csrf())
                        .with(request -> {
                            request.setRemoteAddr(testIp);
                            return request;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                "{\"amount\":" + amount + "}"
                        )
        );
    }

    private ResultActions withdraw(
            TestUser user,
            Account account,
            String amount
    ) throws Exception {

        return mockMvc.perform(
                post("/api/accounts/{id}/withdrawals", account.getId())
                        .with(httpBasic(user.email(), PASSWORD))
                        .with(csrf())
                        .with(request -> {
                            request.setRemoteAddr(testIp);
                            return request;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                "{\"amount\":" + amount + "}"
                        )
        );
    }

    private ResultActions transfer(
            TestUser user,
            Account source,
            Account destination
    ) throws Exception {

        String json = """
                {
                    "fromAccountId": "%s",
                    "toAccountId": "%s",
                    "amount": 5.00
                }
                """.formatted(
                        source.getId(),
                        destination.getId()
                );

        return mockMvc.perform(
                post("/api/transfers")
                        .with(httpBasic(user.email(), PASSWORD))
                        .with(csrf())
                        .with(request -> {
                            request.setRemoteAddr(testIp);
                            return request;
                        })
                        .header(
                                "Idempotency-Key",
                                UUID.randomUUID().toString()
                        )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json)
        );
    }

    @Test
    void authenticationAndCsrfAreRequired() throws Exception {

        TestUser user = createUser();
        Account account = createAccount(user);

        mockMvc.perform(
                post("/api/me/accounts/{id}/block", account.getId())
                        .with(csrf())
                        .with(request -> {
                            request.setRemoteAddr(testIp);
                            return request;
                        })
        ).andExpect(status().isUnauthorized());

        mockMvc.perform(
                post("/api/me/accounts/{id}/block", account.getId())
                        .with(httpBasic(user.email(), PASSWORD))
                        .with(request -> {
                            request.setRemoteAddr(testIp);
                            return request;
                        })
        ).andExpect(status().isForbidden());

        assertEquals("ACTIVE", account.getStatus());
    }

    @Test
    void ownerCanBlockAccountAndReadHistory() throws Exception {

        TestUser user = createUser();
        Account account = createAccount(user);

        lifecycle(user, account, "block")
                .andExpect(status().isNoContent());

        lifecycle(user, account, "block")
                .andExpect(status().isNoContent());

        assertEquals("BLOCKED", account.getStatus());

        mockMvc.perform(
                get("/api/accounts/{id}", account.getId())
                        .with(httpBasic(user.email(), PASSWORD))
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BLOCKED"));

        mockMvc.perform(
                get("/api/accounts/{id}/transactions", account.getId())
                        .with(httpBasic(user.email(), PASSWORD))
        ).andExpect(status().isOk());

        Long auditCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM security_audit_events
                WHERE event_type = 'ACCOUNT_LIFECYCLE'
                  AND http_status = 204
                """,
                Long.class
        );

        assertNotNull(auditCount);
        assertTrue(auditCount >= 1);
    }

    @Test
    void blockedAccountRejectsMoneyMovements() throws Exception {

        TestUser user = createUser();

        Account first = createAccount(user);
        Account second = createAccount(user);

        deposit(user, first, "20.00")
                .andExpect(status().isCreated());

        deposit(user, second, "20.00")
                .andExpect(status().isCreated());

        lifecycle(user, first, "block")
                .andExpect(status().isNoContent());

        deposit(user, first, "10.00")
                .andExpect(status().isConflict());

        withdraw(user, first, "5.00")
                .andExpect(status().isConflict());

        transfer(user, first, second)
                .andExpect(status().isConflict());

        transfer(user, second, first)
                .andExpect(status().isConflict());

        assertEquals("BLOCKED", first.getStatus());
        assertEquals(0, first.getBalance()
                .compareTo(new java.math.BigDecimal("20.00")));
    }

    @Test
    void unblockingRestoresNormalOperations() throws Exception {

        TestUser user = createUser();
        Account account = createAccount(user);

        lifecycle(user, account, "block")
                .andExpect(status().isNoContent());

        lifecycle(user, account, "unblock")
                .andExpect(status().isNoContent());

        lifecycle(user, account, "unblock")
                .andExpect(status().isNoContent());

        assertEquals("ACTIVE", account.getStatus());

        deposit(user, account, "15.00")
                .andExpect(status().isCreated());

        withdraw(user, account, "5.00")
                .andExpect(status().isCreated());

        assertEquals(
                0,
                account.getBalance().compareTo(
                        new java.math.BigDecimal("10.00")
                )
        );
    }

    @Test
    void closingRequiresZeroBalanceAndActiveState()
            throws Exception {

        TestUser user = createUser();
        Account account = createAccount(user);

        deposit(user, account, "30.00")
                .andExpect(status().isCreated());

        lifecycle(user, account, "close")
                .andExpect(status().isConflict());

        assertEquals("ACTIVE", account.getStatus());

        withdraw(user, account, "30.00")
                .andExpect(status().isCreated());

        lifecycle(user, account, "block")
                .andExpect(status().isNoContent());

        lifecycle(user, account, "close")
                .andExpect(status().isConflict());

        assertEquals("BLOCKED", account.getStatus());
    }

    @Test
    void closedAccountIsTerminalAndPreservesHistory()
            throws Exception {

        TestUser user = createUser();

        Account closed = createAccount(user);
        Account active = createAccount(user);

        deposit(user, closed, "10.00")
                .andExpect(status().isCreated());

        withdraw(user, closed, "10.00")
                .andExpect(status().isCreated());

        deposit(user, active, "20.00")
                .andExpect(status().isCreated());

        lifecycle(user, closed, "close")
                .andExpect(status().isNoContent());

        lifecycle(user, closed, "close")
                .andExpect(status().isNoContent());

        assertEquals("CLOSED", closed.getStatus());

        lifecycle(user, closed, "block")
                .andExpect(status().isConflict());

        lifecycle(user, closed, "unblock")
                .andExpect(status().isConflict());

        deposit(user, closed, "5.00")
                .andExpect(status().isConflict());

        withdraw(user, closed, "5.00")
                .andExpect(status().isConflict());

        transfer(user, active, closed)
                .andExpect(status().isConflict());

        transfer(user, closed, active)
                .andExpect(status().isConflict());

        mockMvc.perform(
                get("/api/accounts/{id}/transactions", closed.getId())
                        .with(httpBasic(user.email(), PASSWORD))
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        assertEquals(
                0,
                closed.getBalance().compareTo(
                        java.math.BigDecimal.ZERO
                )
        );
    }

    @Test
    void customerCannotChangeAnotherCustomersAccount()
            throws Exception {

        TestUser mario = createUser();
        TestUser luca = createUser();

        Account otherAccount = createAccount(luca);

        lifecycle(mario, otherAccount, "block")
                .andExpect(status().isForbidden());

        lifecycle(mario, otherAccount, "unblock")
                .andExpect(status().isForbidden());

        lifecycle(mario, otherAccount, "close")
                .andExpect(status().isForbidden());

        assertEquals("ACTIVE", otherAccount.getStatus());
    }

    @Test
    void missingAccountReturns404() throws Exception {

        TestUser user = createUser();

        UUID missingId = UUID.randomUUID();

        for (String action : new String[] {
                "block", "unblock", "close"
        }) {

            mockMvc.perform(
                    post(
                            "/api/me/accounts/{id}/{action}",
                            missingId,
                            action
                    )
                            .with(httpBasic(user.email(), PASSWORD))
                            .with(csrf())
                            .with(request -> {
                                request.setRemoteAddr(testIp);
                                return request;
                            })
            ).andExpect(status().isNotFound());
        }
    }
}
