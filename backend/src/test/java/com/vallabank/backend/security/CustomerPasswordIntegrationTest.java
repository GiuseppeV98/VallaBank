
package com.vallabank.backend.security;

import com.vallabank.backend.customer.Customer;
import com.vallabank.backend.customer.CustomerRepository;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CustomerPasswordIntegrationTest {

    private static final String OLD_PASSWORD = "PasswordOriginal123!";
    private static final String NEW_PASSWORD = "PasswordAggiornata456!";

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

    private record TestCustomer(UUID id, String email) {}

    private TestCustomer createCustomer(boolean enabled) {

        String email = "password-"
                + UUID.randomUUID()
                + "@example.com";

        Customer customer = customerRepository.saveAndFlush(
                new Customer("Mario", "Rossi", email)
        );

        CustomerCredentials credentials =
                new CustomerCredentials(
                        customer,
                        passwordEncoder.encode(OLD_PASSWORD)
                );

        if (enabled) {
            credentials.activate();
        }

        credentialsRepository.saveAndFlush(credentials);

        return new TestCustomer(customer.getId(), email);
    }

    private String changeJson(String current, String replacement) {
        return """
                {
                    "currentPassword": "%s",
                    "newPassword": "%s"
                }
                """.formatted(current, replacement);
    }

    private String resetJson(String token, String replacement) {
        return """
                {
                    "token": "%s",
                    "newPassword": "%s"
                }
                """.formatted(token, replacement);
    }

    private void requestReset(String email) throws Exception {
        mockMvc.perform(
                post("/api/auth/password/forgot")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                "{\"email\":\"" + email + "\"}"
                        )
        ).andExpect(status().isAccepted());
    }

    private String tokenFromEmail(SimpleMailMessage message) {
        assertNotNull(message.getText());

        String token = message.getText()
                .split("\\R")[1]
                .trim();

        assertEquals(43, token.length());
        return token;
    }

    private String requestAndCaptureToken(String email)
            throws Exception {

        requestReset(email);

        ArgumentCaptor<SimpleMailMessage> captor =
                ArgumentCaptor.forClass(SimpleMailMessage.class);

        verify(mailSender).send(captor.capture());

        return tokenFromEmail(captor.getValue());
    }

    @Test
    void changeRequiresAuthenticationAndCsrf() throws Exception {

        TestCustomer customer = createCustomer(true);
        String json = changeJson(
                OLD_PASSWORD,
                NEW_PASSWORD
        );

        // Senza autenticazione: 401
        mockMvc.perform(
                post("/api/auth/password/change")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json)
        ).andExpect(status().isUnauthorized());

        // Autenticato, ma senza CSRF: 403
        mockMvc.perform(
                post("/api/auth/password/change")
                        .with(httpBasic(
                                customer.email(),
                                OLD_PASSWORD
                        ))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json)
        ).andExpect(status().isForbidden());
    }

    @Test
    void wrongCurrentPasswordIsRejected() throws Exception {

        TestCustomer customer = createCustomer(true);

        mockMvc.perform(
                post("/api/auth/password/change")
                        .with(httpBasic(
                                customer.email(),
                                OLD_PASSWORD
                        ))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                changeJson(
                                        "PasswordSbagliata123!",
                                        NEW_PASSWORD
                                )
                        )
        ).andExpect(status().isBadRequest());

        CustomerCredentials credentials = credentialsRepository
                .findById(customer.id())
                .orElseThrow();

        assertTrue(passwordEncoder.matches(
                OLD_PASSWORD,
                credentials.getPasswordHash()
        ));
    }

    @Test
    void successfulChangeInvalidatesOldPassword() throws Exception {

        TestCustomer customer = createCustomer(true);

        mockMvc.perform(
                post("/api/auth/password/change")
                        .with(httpBasic(
                                customer.email(),
                                OLD_PASSWORD
                        ))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                changeJson(
                                        OLD_PASSWORD,
                                        NEW_PASSWORD
                                )
                        )
        ).andExpect(status().isNoContent());

        // La vecchia password non autentica più.
        mockMvc.perform(
                get("/api/customers/{id}", customer.id())
                        .with(httpBasic(
                                customer.email(),
                                OLD_PASSWORD
                        ))
        ).andExpect(status().isUnauthorized());

        // La nuova password autentica correttamente.
        mockMvc.perform(
                get("/api/customers/{id}", customer.id())
                        .with(httpBasic(
                                customer.email(),
                                NEW_PASSWORD
                        ))
        ).andExpect(status().isOk());
    }

    @Test
    void unknownEmailReceivesUniformResponse() throws Exception {

        requestReset("inesistente-" + UUID.randomUUID()
                + "@example.com");

        verifyNoInteractions(mailSender);
    }

    @Test
    void validResetChangesPasswordAndCannotBeReused()
            throws Exception {

        TestCustomer customer = createCustomer(true);

        String token = requestAndCaptureToken(
                customer.email()
        );

        String storedHash = jdbcTemplate.queryForObject(
                """
                SELECT token_hash
                FROM customer_password_reset_tokens
                WHERE customer_id = ?
                """,
                String.class,
                customer.id()
        );

        assertNotNull(storedHash);
        assertNotEquals(token, storedHash);
        assertEquals(64, storedHash.length());

        String body = resetJson(
                token,
                NEW_PASSWORD
        );

        mockMvc.perform(
                post("/api/auth/password/reset")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
        ).andExpect(status().isNoContent());

        // Il token è monouso.
        mockMvc.perform(
                post("/api/auth/password/reset")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
        ).andExpect(status().isBadRequest());

        mockMvc.perform(
                get("/api/customers/{id}", customer.id())
                        .with(httpBasic(
                                customer.email(),
                                OLD_PASSWORD
                        ))
        ).andExpect(status().isUnauthorized());

        mockMvc.perform(
                get("/api/customers/{id}", customer.id())
                        .with(httpBasic(
                                customer.email(),
                                NEW_PASSWORD
                        ))
        ).andExpect(status().isOk());
    }

    @Test
    void expiredResetTokenIsRejected() throws Exception {

        TestCustomer customer = createCustomer(true);

        String token = requestAndCaptureToken(
                customer.email()
        );

        jdbcTemplate.update(
                """
                UPDATE customer_password_reset_tokens
                SET created_at =
                    CURRENT_TIMESTAMP - INTERVAL '2 hours',
                    expires_at =
                    CURRENT_TIMESTAMP - INTERVAL '1 hour'
                WHERE customer_id = ?
                """,
                customer.id()
        );

        mockMvc.perform(
                post("/api/auth/password/reset")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                resetJson(token, NEW_PASSWORD)
                        )
        ).andExpect(status().isBadRequest());

        CustomerCredentials credentials = credentialsRepository
                .findById(customer.id())
                .orElseThrow();

        assertTrue(passwordEncoder.matches(
                OLD_PASSWORD,
                credentials.getPasswordHash()
        ));
    }

    @Test
    void newerResetTokenInvalidatesPreviousToken()
            throws Exception {

        TestCustomer customer = createCustomer(true);

        requestReset(customer.email());
        requestReset(customer.email());

        ArgumentCaptor<SimpleMailMessage> captor =
                ArgumentCaptor.forClass(SimpleMailMessage.class);

        verify(mailSender, times(2))
                .send(captor.capture());

        String firstToken = tokenFromEmail(
                captor.getAllValues().get(0)
        );

        String secondToken = tokenFromEmail(
                captor.getAllValues().get(1)
        );

        assertNotEquals(firstToken, secondToken);

        mockMvc.perform(
                post("/api/auth/password/reset")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                resetJson(firstToken, NEW_PASSWORD)
                        )
        ).andExpect(status().isBadRequest());

        mockMvc.perform(
                post("/api/auth/password/reset")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                resetJson(secondToken, NEW_PASSWORD)
                        )
        ).andExpect(status().isNoContent());
    }

    @Test
    void passwordExceedingBcryptByteLimitIsRejected()
            throws Exception {

        TestCustomer customer = createCustomer(true);

        // 40 caratteri, ma 80 byte in UTF-8.
        String oversizedPassword = "é".repeat(40);

        mockMvc.perform(
                post("/api/auth/password/change")
                        .with(httpBasic(
                                customer.email(),
                                OLD_PASSWORD
                        ))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                changeJson(
                                        OLD_PASSWORD,
                                        oversizedPassword
                                )
                        )
        ).andExpect(status().isBadRequest());
    }

    @Test
    void disabledCustomerDoesNotReceiveResetEmail()
            throws Exception {

        TestCustomer customer = createCustomer(false);

        requestReset(customer.email());

        verifyNoInteractions(mailSender);
    }
}
