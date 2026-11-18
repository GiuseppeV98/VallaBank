
package com.vallabank.backend.customer;

import com.vallabank.backend.account.Account;
import com.vallabank.backend.account.AccountRepository;
import com.vallabank.backend.security.CustomerCredentials;
import com.vallabank.backend.security.CustomerCredentialsRepository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CustomerDashboardIntegrationTest {

    private static final String PASSWORD = "PasswordValida123!";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private CustomerCredentialsRepository credentialsRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private record TestUser(Customer customer, String email) {}

    private TestUser createCustomer(boolean enabled) {

        String email = "dashboard-"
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

        if (enabled) {
            credentials.activate();
        }

        credentialsRepository.saveAndFlush(credentials);

        return new TestUser(customer, email);
    }

    private String createAccount(Customer customer) {

        // IBAN sintetico per il test del repository:
        // non passa dal servizio di apertura conti.
        String iban = "IT" + UUID.randomUUID()
                .toString()
                .replace("-", "")
                .substring(0, 25);

        accountRepository.saveAndFlush(
                new Account(customer, iban)
        );

        return iban;
    }

    @Test
    void endpointsRequireAuthentication() throws Exception {

        mockMvc.perform(get("/api/me"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/me/accounts"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void authenticatedCustomerCanReadOwnProfile()
            throws Exception {

        TestUser user = createCustomer(true);

        mockMvc.perform(
                get("/api/me")
                        .with(httpBasic(user.email(), PASSWORD))
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(
                        user.customer().getId().toString()
                ))
                .andExpect(jsonPath("$.firstName").value("Mario"))
                .andExpect(jsonPath("$.lastName").value("Rossi"))
                .andExpect(jsonPath("$.email").value(user.email()))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void wrongPasswordAndDisabledCustomerAreRejected()
            throws Exception {

        TestUser active = createCustomer(true);
        TestUser disabled = createCustomer(false);

        mockMvc.perform(
                get("/api/me")
                        .with(httpBasic(
                                active.email(),
                                "PasswordErrata123!"
                        ))
        ).andExpect(status().isUnauthorized());

        mockMvc.perform(
                get("/api/me")
                        .with(httpBasic(
                                disabled.email(),
                                PASSWORD
                        ))
        ).andExpect(status().isUnauthorized());
    }

    @Test
    void customerCanOnlySeeOwnAccounts()
            throws Exception {

        TestUser mario = createCustomer(true);
        TestUser luca = createCustomer(true);

        String iban1 = createAccount(mario.customer());
        String iban2 = createAccount(mario.customer());

        // Un conto appartenente a un altro cliente.
        createAccount(luca.customer());

        mockMvc.perform(
                get("/api/me/accounts")
                        .with(httpBasic(mario.email(), PASSWORD))
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath(
                        "$[*].iban",
                        containsInAnyOrder(iban1, iban2)
                ));
    }

    @Test
    void customerWithoutAccountsGetsEmptyList()
            throws Exception {

        TestUser user = createCustomer(true);

        mockMvc.perform(
                get("/api/me/accounts")
                        .with(httpBasic(user.email(), PASSWORD))
        )
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));
    }
}
