
package com.vallabank.backend.security;

import com.vallabank.backend.customer.Customer;
import com.vallabank.backend.customer.CustomerRepository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CustomerHttpBasicIntegrationTest {

    private static final String PASSWORD = "TestPassword123!";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private CustomerCredentialsRepository credentialsRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @PersistenceContext
    private EntityManager entityManager;

    private String createCustomerWithCredentials(boolean enabled) {

        String email = "auth-" + UUID.randomUUID()
                + "@example.com";

        Customer customer = customerRepository.saveAndFlush(
                new Customer("Mario", "Rossi", email)
        );

        CustomerCredentials credentials =
                new CustomerCredentials(
                        customer,
                        passwordEncoder.encode(PASSWORD)
                );

        credentialsRepository.saveAndFlush(credentials);

        // Abilitazione esclusivamente per il test.
        if (enabled) {
            int updated = jdbcTemplate.update(
                    "UPDATE customer_credentials " +
                    "SET enabled = TRUE " +
                    "WHERE customer_id = ?",
                    customer.getId()
            );

            assertEquals(1, updated);
        }

        // Evita di leggere valori in cache prima dell'UPDATE.
        entityManager.clear();

        return email;
    }

    @Test
    void enabledCustomerWithCorrectPasswordIsAuthenticated()
            throws Exception {

        String email = createCustomerWithCredentials(true);

        mockMvc.perform(
                get("/api/accounts/{id}", UUID.randomUUID())
                        .with(httpBasic(email, PASSWORD))
        )
        .andExpect(status().isNotFound());
    }

    @Test
    void wrongPasswordReturns401() throws Exception {

        String email = createCustomerWithCredentials(true);

        mockMvc.perform(
                get("/api/accounts/{id}", UUID.randomUUID())
                        .with(httpBasic(email, "PasswordErrata!"))
        )
        .andExpect(status().isUnauthorized());
    }

    @Test
    void disabledCustomerReturns401() throws Exception {

        String email = createCustomerWithCredentials(false);

        mockMvc.perform(
                get("/api/accounts/{id}", UUID.randomUUID())
                        .with(httpBasic(email, PASSWORD))
        )
        .andExpect(status().isUnauthorized());
    }

    @Test
    void unknownCustomerReturns401() throws Exception {

        mockMvc.perform(
                get("/api/accounts/{id}", UUID.randomUUID())
                        .with(httpBasic(
                                "inesistente@example.com",
                                PASSWORD
                        ))
        )
        .andExpect(status().isUnauthorized());
    }
}
