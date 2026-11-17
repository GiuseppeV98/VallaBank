
package com.vallabank.backend.security;

import com.vallabank.backend.customer.Customer;
import com.vallabank.backend.customer.CustomerRepository;

import org.junit.jupiter.api.Test;

import org.mockito.ArgumentCaptor;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;

import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CustomerOnboardingIntegrationTest {

    private static final String PASSWORD = "PasswordTest123!";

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

    @MockitoBean
    private JavaMailSender mailSender;

    private String newEmail() {
        return "registrazione-" + UUID.randomUUID()
                + "@example.com";
    }

    private String registrationJson(
            String email,
            String password
    ) {
        return """
                {
                    "firstName": "Mario",
                    "lastName": "Rossi",
                    "email": "%s",
                    "password": "%s"
                }
                """.formatted(email, password);
    }

    private String registerAndGetToken(String email)
            throws Exception {

        mockMvc.perform(
                post("/api/onboarding/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationJson(email, PASSWORD))
        ).andExpect(status().isAccepted());

        ArgumentCaptor<SimpleMailMessage> captor =
                ArgumentCaptor.forClass(
                        SimpleMailMessage.class
                );

        verify(mailSender).send(captor.capture());

        SimpleMailMessage message = captor.getValue();

        assertNotNull(message.getTo());
        assertEquals(email, message.getTo()[0]);

        String text = message.getText();
        assertNotNull(text);

        // Il codice si trova nella seconda riga dell'email
        String token = text.split("\\R")[1].trim();

        assertEquals(43, token.length());

        return token;
    }

    private void activateToken(String token)
            throws Exception {

        mockMvc.perform(
                post("/api/onboarding/activate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                "{\"token\":\"" + token + "\"}"
                        )
        ).andExpect(status().isNoContent());
    }

    @Test
    void registrationCreatesDisabledCredentialsAndHashesPassword()
            throws Exception {

        String email = newEmail();

        registerAndGetToken(email);

        Customer customer = customerRepository
                .findByEmail(email)
                .orElseThrow();

        CustomerCredentials credentials =
                credentialsRepository
                        .findById(customer.getId())
                        .orElseThrow();

        assertFalse(credentials.isEnabled());

        assertEquals("CUSTOMER", credentials.getRole());

        assertNotEquals(
                PASSWORD,
                credentials.getPasswordHash()
        );

        assertTrue(
                passwordEncoder.matches(
                        PASSWORD,
                        credentials.getPasswordHash()
                )
        );

        Integer tokenCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM customer_activation_tokens
                WHERE customer_id = ?
                  AND used_at IS NULL
                """,
                Integer.class,
                customer.getId()
        );

        assertEquals(1, tokenCount);
    }

    @Test
    void activationEnablesLoginAndTokenCannotBeReused()
            throws Exception {

        String email = newEmail();

        String token = registerAndGetToken(email);

        Customer customer = customerRepository
                .findByEmail(email)
                .orElseThrow();

        // Prima dell'attivazione: login negato
        mockMvc.perform(
                get("/api/customers/{id}", customer.getId())
                        .with(httpBasic(email, PASSWORD))
        ).andExpect(status().isUnauthorized());

        activateToken(token);

        CustomerCredentials credentials =
                credentialsRepository
                        .findById(customer.getId())
                        .orElseThrow();

        assertTrue(credentials.isEnabled());

        // Dopo l'attivazione: login riuscito
        mockMvc.perform(
                get("/api/customers/{id}", customer.getId())
                        .with(httpBasic(email, PASSWORD))
        ).andExpect(status().isOk());

        // Un token gia utilizzato deve essere rifiutato
        mockMvc.perform(
                post("/api/onboarding/activate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                "{\"token\":\"" + token + "\"}"
                        )
        ).andExpect(status().isBadRequest());
    }

    @Test
    void invalidTokenIsRejected()
            throws Exception {

        mockMvc.perform(
                post("/api/onboarding/activate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "token": "non-valido"
                                }
                                """)
        ).andExpect(status().isBadRequest());
    }

    @Test
    void expiredTokenIsRejected()
            throws Exception {

        String email = newEmail();

        String token = registerAndGetToken(email);

        Customer customer = customerRepository
                .findByEmail(email)
                .orElseThrow();

        // Simuliamo un token creato due ore fa
        // e scaduto un'ora fa
        jdbcTemplate.update(
                """
                UPDATE customer_activation_tokens
                SET created_at =
                        CURRENT_TIMESTAMP - INTERVAL '2 hours',
                    expires_at =
                        CURRENT_TIMESTAMP - INTERVAL '1 hour'
                WHERE customer_id = ?
                """,
                customer.getId()
        );

        mockMvc.perform(
                post("/api/onboarding/activate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                "{\"token\":\"" + token + "\"}"
                        )
        ).andExpect(status().isBadRequest());

        assertFalse(
                credentialsRepository
                        .findById(customer.getId())
                        .orElseThrow()
                        .isEnabled()
        );
    }

    @Test
    void duplicateRegistrationIsRejected()
            throws Exception {

        String email = newEmail();

        registerAndGetToken(email);

        mockMvc.perform(
                post("/api/onboarding/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationJson(email, PASSWORD))
        ).andExpect(status().isConflict());

        // Una registrazione duplicata non invia
        // una seconda email
        verifyNoMoreInteractions(mailSender);
    }

    @Test
    void existingCustomerCannotBeClaimedByRegistration()
            throws Exception {

        String email = newEmail();

        // Anagrafica esistente, senza credenziali
        Customer customer = customerRepository.saveAndFlush(
                new Customer("Luca", "Verdi", email)
        );

        mockMvc.perform(
                post("/api/onboarding/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationJson(email, PASSWORD))
        ).andExpect(status().isConflict());

        assertTrue(
                credentialsRepository
                        .findById(customer.getId())
                        .isEmpty()
        );

        verifyNoInteractions(mailSender);
    }

    @Test
    void weakPasswordIsRejected()
            throws Exception {

        mockMvc.perform(
                post("/api/onboarding/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                registrationJson(
                                        newEmail(),
                                        "123"
                                )
                        )
        ).andExpect(status().isBadRequest());

        verifyNoInteractions(mailSender);
    }
}
