
package com.vallabank.backend.security;

import com.vallabank.backend.account.Account;
import com.vallabank.backend.account.AccountRepository;
import com.vallabank.backend.customer.Customer;
import com.vallabank.backend.customer.CustomerRepository;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AccountOwnershipIntegrationTest {

    private static final String PASSWORD = "TestPassword123!";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private CustomerCredentialsRepository credentialsRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private PasswordEncoder encoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManager entityManager;

    private Customer enabledCustomer() {

        String email = "owner-" + UUID.randomUUID()
                + "@example.com";

        Customer customer = customerRepository.saveAndFlush(
                new Customer("Cliente", "Test", email)
        );

        credentialsRepository.saveAndFlush(
                new CustomerCredentials(
                        customer,
                        encoder.encode(PASSWORD)
                )
        );

        int updated = jdbcTemplate.update(
                "UPDATE customer_credentials " +
                "SET enabled = TRUE WHERE customer_id = ?",
                customer.getId()
        );

        assertEquals(1, updated);

        entityManager.flush();
        entityManager.clear();

        return customer;
    }

    private Account createAccount(Customer customer) {

        Customer managedCustomer =
                customerRepository.getReferenceById(customer.getId());

        return accountRepository.saveAndFlush(
                new Account(managedCustomer, testIban())
        );
    }

    private String testIban() {

        long number = Math.floorMod(
                UUID.randomUUID().getMostSignificantBits(),
                1_000_000_000_000L
        );

        String bban = "X0542811101"
                + String.format(Locale.ROOT, "%012d", number);

        String rearranged = bban + "IT00";

        int remainder = 0;

        for (char c : rearranged.toCharArray()) {

            if (c >= '0' && c <= '9') {
                remainder = (remainder * 10 + c - '0') % 97;
            } else {
                remainder = (remainder * 100 + c - 'A' + 10) % 97;
            }
        }

        return "IT"
                + String.format(Locale.ROOT, "%02d", 98 - remainder)
                + bban;
    }

    @Test
    void customerCanReadOwnAccountAndProfileButNotOthers()
            throws Exception {

        Customer alice = enabledCustomer();
        Customer bob = enabledCustomer();

        Account aliceAccount = createAccount(alice);
        Account bobAccount = createAccount(bob);

        mockMvc.perform(
                get("/api/accounts/{id}", aliceAccount.getId())
                        .with(httpBasic(alice.getEmail(), PASSWORD))
        ).andExpect(status().isOk());

        mockMvc.perform(
                get("/api/accounts/{id}", bobAccount.getId())
                        .with(httpBasic(alice.getEmail(), PASSWORD))
        ).andExpect(status().isForbidden());

        mockMvc.perform(
                get("/api/customers/{id}", alice.getId())
                        .with(httpBasic(alice.getEmail(), PASSWORD))
        ).andExpect(status().isOk());

        mockMvc.perform(
                get("/api/customers/{id}", bob.getId())
                        .with(httpBasic(alice.getEmail(), PASSWORD))
        ).andExpect(status().isForbidden());
    }

    @Test
    void customerCanMoveOwnMoneyAndCannotAccessOthers()
            throws Exception {

        Customer alice = enabledCustomer();
        Customer bob = enabledCustomer();

        Account own = createAccount(alice);
        Account other = createAccount(bob);

        mockMvc.perform(
                post("/api/accounts/{id}/deposits", own.getId())
                        .with(httpBasic(alice.getEmail(), PASSWORD))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":100.00}")
        ).andExpect(status().isCreated());

        mockMvc.perform(
                post("/api/accounts/{id}/withdrawals", own.getId())
                        .with(httpBasic(alice.getEmail(), PASSWORD))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":10.00}")
        ).andExpect(status().isCreated());

        mockMvc.perform(
                get("/api/accounts/{id}/transactions", own.getId())
                        .with(httpBasic(alice.getEmail(), PASSWORD))
        ).andExpect(status().isOk());

        mockMvc.perform(
                post("/api/accounts/{id}/deposits", other.getId())
                        .with(httpBasic(alice.getEmail(), PASSWORD))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":10.00}")
        ).andExpect(status().isForbidden());

        mockMvc.perform(
                post("/api/accounts/{id}/withdrawals", other.getId())
                        .with(httpBasic(alice.getEmail(), PASSWORD))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":10.00}")
        ).andExpect(status().isForbidden());

        mockMvc.perform(
                get("/api/accounts/{id}/transactions", other.getId())
                        .with(httpBasic(alice.getEmail(), PASSWORD))
        ).andExpect(status().isForbidden());
    }

    @Test
    void transferAllowsOtherDestinationButRejectsForeignSource()
            throws Exception {

        Customer alice = enabledCustomer();
        Customer bob = enabledCustomer();

        Account source = createAccount(alice);
        Account destination = createAccount(bob);

        mockMvc.perform(
                post("/api/accounts/{id}/deposits", source.getId())
                        .with(httpBasic(alice.getEmail(), PASSWORD))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":100.00}")
        ).andExpect(status().isCreated());

        String transferJson = """
                {
                    "fromAccountId": "%s",
                    "toAccountId": "%s",
                    "amount": 25.00
                }
                """.formatted(source.getId(), destination.getId());

        mockMvc.perform(
                post("/api/transfers")
                        .with(httpBasic(alice.getEmail(), PASSWORD))
                        .with(csrf())
                        .header(
                                "Idempotency-Key",
                                UUID.randomUUID().toString()
                        )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(transferJson)
        ).andExpect(status().isCreated());

        mockMvc.perform(
                post("/api/transfers")
                        .with(httpBasic(bob.getEmail(), PASSWORD))
                        .with(csrf())
                        .header(
                                "Idempotency-Key",
                                UUID.randomUUID().toString()
                        )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(transferJson)
        ).andExpect(status().isForbidden());
    }

    @Test
    void customersCannotCreateOtherCustomersOrAccounts()
            throws Exception {

        Customer alice = enabledCustomer();

        mockMvc.perform(
                post("/api/customers")
                        .with(httpBasic(alice.getEmail(), PASSWORD))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "firstName": "Nuovo",
                                    "lastName": "Cliente",
                                    "email": "nuovo@example.com"
                                }
                                """)
        ).andExpect(status().isForbidden());

        String accountJson = """
                {
                    "customerId": "%s",
                    "iban": "%s"
                }
                """.formatted(alice.getId(), testIban());

        mockMvc.perform(
                post("/api/accounts")
                        .with(httpBasic(alice.getEmail(), PASSWORD))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(accountJson)
        ).andExpect(status().isForbidden());
    }
}
