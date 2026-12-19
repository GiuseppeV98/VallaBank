package com.vallabank.backend.security;

import com.vallabank.backend.customer.Customer;
import com.vallabank.backend.customer.CustomerRepository;
import com.jayway.jsonpath.JsonPath;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import org.springframework.test.context.transaction.TestTransaction;
import static org.junit.jupiter.api.Assertions.assertFalse;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CustomerSessionLoginIntegrationTest {

    // =====================================================
    // 1. COSTANTI E DIPENDENZE
    // =====================================================

    private static final String PASSWORD =
            "DemoSessionTest123!";
    private static final AtomicInteger NEXT_CLIENT = new AtomicInteger(40);

    private final String testClientAddress =
            "192.0.2." + NEXT_CLIENT.getAndIncrement();

    @MockitoBean
    private JavaMailSender mailSender;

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

    // =====================================================
    // 2. CREAZIONE DEL CLIENTE DI TEST
    // =====================================================

    private String createCustomer(boolean enabled) {

        String email =
                "session-" + UUID.randomUUID()
                + "@example.com";

        Customer customer = customerRepository.saveAndFlush(
                new Customer(
                        "Mario",
                        "Rossi",
                        email
                )
        );

        CustomerCredentials credentials =
                new CustomerCredentials(
                        customer,
                        passwordEncoder.encode(PASSWORD)
                );

        credentialsRepository.saveAndFlush(credentials);

        if (enabled) {

            int updated = jdbcTemplate.update(
                    """
                    UPDATE customer_credentials
                    SET enabled = TRUE
                    WHERE customer_id = ?
                    """,
                    customer.getId()
            );

            assertEquals(1, updated);
        }

        entityManager.clear();

        return email;
    }

    // =====================================================
    // 3. ISOLAMENTO DEL RATE LIMITING NEI TEST
    // =====================================================

    private RequestPostProcessor testClient() {

        return request -> {

            request.setRemoteAddr(testClientAddress);

            return request;
        };
    }

    // =====================================================
    // 4. COSTRUZIONE DELLA RICHIESTA LOGIN
    // =====================================================

    private MockHttpServletRequestBuilder loginRequest(
            String email,
            String password
    ) {

        return post("/api/auth/login")

                .with(testClient())

                .contentType(
                        MediaType.APPLICATION_FORM_URLENCODED
                )

                .param("email", email)

                .param("password", password);
    }

    // =====================================================
    // 5. TOKEN CSRF PUBBLICO
    // =====================================================

    @Test
    void anonymousClientCanObtainCsrfToken()
            throws Exception {

        mockMvc.perform(
                get("/api/auth/csrf")
                        .with(testClient())
        )
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.headerName").isString())
        .andExpect(jsonPath("$.parameterName").isString())
        .andExpect(jsonPath("$.token").isNotEmpty());
    }

    // =====================================================
    // 6. LOGIN REALE E PERSISTENZA DELLA SESSIONE
    // =====================================================

    @Test
    void validLoginCreatesAuthenticatedSession()
            throws Exception {

        String email = createCustomer(true);

        MvcResult csrfResult = mockMvc.perform(
                get("/api/auth/csrf")
                        .with(testClient())
        )
        .andExpect(status().isOk())
        .andReturn();

        MockHttpSession anonymousSession =
                (MockHttpSession)
                csrfResult.getRequest().getSession(false);

        assertNotNull(anonymousSession);

        String previousSessionId =
                anonymousSession.getId();

        String responseBody =
                csrfResult.getResponse()
                        .getContentAsString();

        String headerName =
                JsonPath.read(responseBody, "$.headerName");

        String token =
                JsonPath.read(responseBody, "$.token");

        MvcResult loginResult = mockMvc.perform(

                loginRequest(email, PASSWORD)

                        .session(anonymousSession)

                        .header(headerName, token)
        )
        .andExpect(status().isNoContent())
        .andReturn();

        MockHttpSession authenticatedSession =
                (MockHttpSession)
                loginResult.getRequest().getSession(false);

        assertNotNull(authenticatedSession);

        assertNotEquals(
                previousSessionId,
                authenticatedSession.getId()
        );

        mockMvc.perform(

                get("/api/me/summary")

                        .with(testClient())

                        .session(authenticatedSession)
        )
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.accountsCount").value(0));
    }

    // =====================================================
    // 7. PASSWORD ERRATA
    // =====================================================

    @Test
    void wrongPasswordReturns401()
            throws Exception {

        String email = createCustomer(true);

        mockMvc.perform(

                loginRequest(
                        email,
                        "WrongPassword123!"
                )
                .with(csrf())
        )
        .andExpect(status().isUnauthorized());
    }

    // =====================================================
    // 8. CLIENTE DISABILITATO
    // =====================================================

    @Test
    void disabledCustomerReturns401()
            throws Exception {

        String email = createCustomer(false);

        mockMvc.perform(

                loginRequest(email, PASSWORD)

                        .with(csrf())
        )
        .andExpect(status().isUnauthorized());
    }

    // =====================================================
    // 9. CLIENTE INESISTENTE
    // =====================================================

    @Test
    void unknownCustomerReturns401()
            throws Exception {

        String email =
                "unknown-" + UUID.randomUUID()
                + "@example.com";

        mockMvc.perform(

                loginRequest(email, PASSWORD)

                        .with(csrf())
        )
        .andExpect(status().isUnauthorized());
    }

    // =====================================================
    // 10. TOKEN CSRF ASSENTE
    // =====================================================

    @Test
    void loginWithoutCsrfReturns403()
            throws Exception {

        String email = createCustomer(true);

        mockMvc.perform(
                loginRequest(email, PASSWORD)
        )
        .andExpect(status().isForbidden());
    }

    // =====================================================
    // 11. TOKEN CSRF NON VALIDO
    // =====================================================

    @Test
    void loginWithInvalidCsrfReturns403()
            throws Exception {

        String email = createCustomer(true);

        mockMvc.perform(

                loginRequest(email, PASSWORD)

                        .with(csrf().useInvalidToken())
        )
        .andExpect(status().isForbidden());
    }

    // =====================================================
    // 12. ACCESSO ANONIMO SENZA POPUP BASIC
    // =====================================================

    @Test
    void anonymousApiRequestReturns401WithoutBasicChallenge()
            throws Exception {

        mockMvc.perform(

                get("/api/me/summary")

                        .with(testClient())
        )
        .andExpect(status().isUnauthorized())
        .andExpect(
                header().doesNotExist("WWW-Authenticate")
        );
    }
    // =====================================================
    // 13. SUPPORTO AL CICLO DI VITA DEL TOKEN CSRF
    // =====================================================

    private record CsrfSession(
            MockHttpSession session,
            String headerName,
            String token
    ) {}

    private CsrfSession obtainCsrfToken(
            MockHttpSession existingSession
    ) throws Exception {

        MockHttpServletRequestBuilder request =
                get("/api/auth/csrf")
                        .with(testClient());

        if (existingSession != null) {
            request.session(existingSession);
        }

        MvcResult result = mockMvc.perform(request)

                .andExpect(status().isOk())

                .andExpect(
                        jsonPath("$.headerName").isString()
                )

                .andExpect(
                        jsonPath("$.token").isNotEmpty()
                )

                .andReturn();

        MockHttpSession session =
                (MockHttpSession)
                result.getRequest().getSession(false);

        assertNotNull(session);

        String body =
                result.getResponse().getContentAsString();

        String headerName =
                JsonPath.read(body, "$.headerName");

        String token =
                JsonPath.read(body, "$.token");

        return new CsrfSession(
                session,
                headerName,
                token
        );
    }
    // =====================================================
    // 14. ROTAZIONE DEL TOKEN CSRF DOPO IL LOGIN
    // =====================================================

    @Test
    void csrfTokenMustBeRenewedAfterLogin()
            throws Exception {

        String email = createCustomer(true);

        // 1. Recupero del token della sessione anonima.

        CsrfSession beforeLogin =
                obtainCsrfToken(null);

        // 2. Login con il token CSRF iniziale.

        MvcResult loginResult = mockMvc.perform(

                loginRequest(email, PASSWORD)

                        .session(beforeLogin.session())

                        .header(
                                beforeLogin.headerName(),
                                beforeLogin.token()
                        )
        )
        .andExpect(status().isNoContent())
        .andReturn();

        MockHttpSession authenticatedSession =
                (MockHttpSession)
                loginResult.getRequest().getSession(false);

        assertNotNull(authenticatedSession);

        // 3. Il logout senza token deve essere rifiutato.

        mockMvc.perform(

                post("/api/auth/logout")

                        .with(testClient())

                        .session(authenticatedSession)
        )
        .andExpect(status().isForbidden());

        // 4. Recupero del nuovo token CSRF.

        CsrfSession afterLogin =
                obtainCsrfToken(authenticatedSession);

        // 5. Il vecchio token non deve più essere valido.

        mockMvc.perform(

                post("/api/auth/logout")

                        .with(testClient())

                        .session(authenticatedSession)

                        .header(
                                beforeLogin.headerName(),
                                beforeLogin.token()
                        )
        )
        .andExpect(status().isForbidden());

        // 6. La sessione deve essere ancora autenticata.

        mockMvc.perform(

                get("/api/me/summary")

                        .with(testClient())

                        .session(authenticatedSession)
        )
        .andExpect(status().isOk());

        // 7. Il nuovo token deve consentire il logout.

        mockMvc.perform(

                post("/api/auth/logout")

                        .with(testClient())

                        .session(authenticatedSession)

                        .header(
                                afterLogin.headerName(),
                                afterLogin.token()
                        )
        )
        .andExpect(status().isNoContent());

        // 8. La sessione deve essere stata invalidata.

        assertTrue(authenticatedSession.isInvalid());

        // 9. Senza autenticazione l'accesso è negato.

        mockMvc.perform(

                get("/api/me/summary")

                        .with(testClient())
        )
        .andExpect(status().isUnauthorized());
    }
    // =====================================================
    // 15. ISOLAMENTO CSRF TRA SESSIONI DIFFERENTI
    // =====================================================

    @Test
    void csrfTokenFromAnotherSessionIsRejected()
            throws Exception {

        String email = createCustomer(true);

        // 1. Creazione di due sessioni indipendenti.

        CsrfSession sessionA =
                obtainCsrfToken(null);

        CsrfSession sessionB =
                obtainCsrfToken(null);

        assertNotEquals(
                sessionA.session().getId(),
                sessionB.session().getId()
        );

        // 2. Tentativo di usare il token B nella sessione A.

        mockMvc.perform(

                loginRequest(email, PASSWORD)

                        .session(sessionA.session())

                        .header(
                                sessionB.headerName(),
                                sessionB.token()
                        )
        )
        .andExpect(status().isForbidden());

        // 3. La sessione A deve essere ancora anonima.

        mockMvc.perform(

                get("/api/me/summary")

                        .with(testClient())

                        .session(sessionA.session())
        )
        .andExpect(status().isUnauthorized());

        // 4. Login utilizzando il token corretto.

        MvcResult result = mockMvc.perform(

                loginRequest(email, PASSWORD)

                        .session(sessionA.session())

                        .header(
                                sessionA.headerName(),
                                sessionA.token()
                        )
        )
        .andExpect(status().isNoContent())
        .andReturn();

        MockHttpSession authenticatedSession =
                (MockHttpSession)
                result.getRequest().getSession(false);

        assertNotNull(authenticatedSession);

        // 5. La sessione A deve essere autenticata.

        mockMvc.perform(

                get("/api/me/summary")

                        .with(testClient())

                        .session(authenticatedSession)
        )
        .andExpect(status().isOk());

        // 6. La sessione B deve rimanere anonima.

        mockMvc.perform(

                get("/api/me/summary")

                        .with(testClient())

                        .session(sessionB.session())
        )
        .andExpect(status().isUnauthorized());
    }
    // =====================================================
    // 16. CREAZIONE DI UNA SESSIONE AUTENTICATA
    // =====================================================

    private MockHttpSession loginSession(
            String email,
            String password
    ) throws Exception {

        CsrfSession bootstrap =
                obtainCsrfToken(null);

        MvcResult result = mockMvc.perform(

                loginRequest(email, password)

                        .session(bootstrap.session())

                        .header(
                                bootstrap.headerName(),
                                bootstrap.token()
                        )
        )
        .andExpect(status().isNoContent())
        .andReturn();

        MockHttpSession session =
                (MockHttpSession)
                result.getRequest().getSession(false);

        assertNotNull(session);

        return session;
    }

    // =====================================================
    // 17. REVOCA DELLE SESSIONI DOPO CAMBIO PASSWORD
    // =====================================================

@Test
void passwordChangeRevokesExistingSessions()
            throws Exception {
        assertEquals(
        "vallabank_test",
        jdbcTemplate.queryForObject(
                "SELECT current_database()",
                String.class
                )
        );
        String email = createCustomer(true);

        String otherEmail = createCustomer(true);
        // Conferma realmente la creazione dei clienti.
        TestTransaction.flagForCommit();
        TestTransaction.end();

        // Le successive richieste HTTP devono operare
        // al di fuori della transazione gestita dal test.
        assertFalse(TestTransaction.isActive());
        String newPassword =
                "DemoSessionChanged456!";

        // 1. Due sessioni dello stesso cliente.

        MockHttpSession sessionA =
                loginSession(email, PASSWORD);

        MockHttpSession sessionB =
                loginSession(email, PASSWORD);

        // 2. Sessione appartenente a un altro cliente.

        MockHttpSession otherSession =
                loginSession(otherEmail, PASSWORD);

        assertNotEquals(
                sessionA.getId(),
                sessionB.getId()
        );

        // 3. Entrambe le sessioni devono essere valide.

        mockMvc.perform(

                get("/api/me/summary")

                        .with(testClient())

                        .session(sessionA)
        )
        .andExpect(status().isOk());

        mockMvc.perform(

                get("/api/me/summary")

                        .with(testClient())

                        .session(sessionB)
        )
        .andExpect(status().isOk());

        // 4. Recupero del token CSRF della sessione A.

        CsrfSession csrfSession =
                obtainCsrfToken(sessionA);

        // 5. Cambio password dalla sessione A.

        mockMvc.perform(

                post("/api/auth/password/change")

                        .with(testClient())

                        .session(sessionA)

                        .header(
                                csrfSession.headerName(),
                                csrfSession.token()
                        )

                        .contentType(
                                MediaType.APPLICATION_JSON
                        )

                        .content("""
                                {
                                    "currentPassword": "%s",
                                    "newPassword": "%s"
                                }
                                """.formatted(
                                        PASSWORD,
                                        newPassword
                                ))
        )
        .andExpect(status().is2xxSuccessful());

        // 6. La sessione B non deve più essere autorizzata.

        mockMvc.perform(

                get("/api/me/summary")

                        .with(testClient())

                        .session(sessionB)
        )
        .andExpect(status().isUnauthorized());

        // 7. Anche la sessione A deve perdere l'accesso.

        mockMvc.perform(

                get("/api/me/summary")

                        .with(testClient())

                        .session(sessionA)
        )
        .andExpect(status().isUnauthorized());

        // 8. L'altro cliente non deve essere disconnesso.

        mockMvc.perform(

                get("/api/me/summary")

                        .with(testClient())

                        .session(otherSession)
        )
        .andExpect(status().isOk());

        // 9. Nuovo login con la nuova password.

        MockHttpSession newSession =
                loginSession(email, newPassword);

        mockMvc.perform(

                get("/api/me/summary")

                        .with(testClient())

                        .session(newSession)
        )
        .andExpect(status().isOk());
    }

    // =====================================================
    // 18. RICHIESTA E RECUPERO DEL TOKEN DI RESET
    // =====================================================

    private String obtainPasswordResetToken(String email) throws Exception {
        mockMvc.perform(
                post("/api/auth/password/forgot")
                        .with(testClient())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "email": "%s"
                                }
                                """.formatted(email))
        ).andExpect(status().is2xxSuccessful());

        ArgumentCaptor<SimpleMailMessage> captor =
                ArgumentCaptor.forClass(SimpleMailMessage.class);

        verify(mailSender).send(captor.capture());

        SimpleMailMessage message = captor.getValue();
        assertNotNull(message);
        assertNotNull(message.getText());

        String[] lines = message.getText().split("\\R");
        assertTrue(lines.length >= 2);

        String token = lines[1].trim();
        assertFalse(token.isBlank());
        return token;
    }

    // =====================================================
    // 19. REVOCA DELLE SESSIONI DOPO RESET PASSWORD
    // =====================================================

    @Test
    void passwordResetRevokesExistingSessions() throws Exception {
        String email = createCustomer(true);
        String otherEmail = createCustomer(true);
        String newPassword = "DemoResetSession456!";

        MockHttpSession sessionA = loginSession(email, PASSWORD);
        MockHttpSession sessionB = loginSession(email, PASSWORD);
        MockHttpSession otherSession = loginSession(otherEmail, PASSWORD);

        assertNotEquals(sessionA.getId(), sessionB.getId());

        mockMvc.perform(get("/api/me/summary")
                .with(testClient()).session(sessionA))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/me/summary")
                .with(testClient()).session(sessionB))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/me/summary")
                .with(testClient()).session(otherSession))
                .andExpect(status().isOk());

        // Recupero reale del token, email simulata.
        String resetToken = obtainPasswordResetToken(email);

        mockMvc.perform(
                post("/api/auth/password/reset")
                        .with(testClient())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "token": "%s",
                                    "newPassword": "%s"
                                }
                                """.formatted(resetToken, newPassword))
        ).andExpect(status().is2xxSuccessful());

        // Forza la sincronizzazione con il DB nella transazione di test.
        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(get("/api/me/summary")
                .with(testClient()).session(sessionA))
                .andExpect(status().isUnauthorized());
        assertTrue(sessionA.isInvalid());

        mockMvc.perform(get("/api/me/summary")
                .with(testClient()).session(sessionB))
                .andExpect(status().isUnauthorized());
        assertTrue(sessionB.isInvalid());

        mockMvc.perform(get("/api/me/summary")
                .with(testClient()).session(otherSession))
                .andExpect(status().isOk());

        // La vecchia password non deve consentire un nuovo login.
        CsrfSession oldPasswordAttempt = obtainCsrfToken(null);
        mockMvc.perform(loginRequest(email, PASSWORD)
                .session(oldPasswordAttempt.session())
                .header(oldPasswordAttempt.headerName(), oldPasswordAttempt.token()))
                .andExpect(status().isUnauthorized());

        MockHttpSession newSession = loginSession(email, newPassword);
        mockMvc.perform(get("/api/me/summary")
                .with(testClient()).session(newSession))
                .andExpect(status().isOk());
    }

    // =====================================================
    // 20. CAMBIO PASSWORD FALLITO E SESSIONI VALIDE
    // =====================================================

    @Test
    void failedPasswordChangeDoesNotRevokeSessions() throws Exception {
        String email = createCustomer(true);
        MockHttpSession sessionA = loginSession(email, PASSWORD);
        MockHttpSession sessionB = loginSession(email, PASSWORD);

        UUID versionBefore = credentialsRepository
                .findByCustomer_Email(email).orElseThrow().getCredentialVersion();

        CsrfSession csrfSession = obtainCsrfToken(sessionA);

        mockMvc.perform(
                post("/api/auth/password/change")
                        .with(testClient())
                        .session(sessionA)
                        .header(csrfSession.headerName(), csrfSession.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "currentPassword": "WrongCurrentPassword123!",
                                    "newPassword": "DemoRejectedChange456!"
                                }
                                """)
        ).andExpect(status().isBadRequest());

        entityManager.flush();
        entityManager.clear();

        UUID versionAfter = credentialsRepository
                .findByCustomer_Email(email).orElseThrow().getCredentialVersion();
        assertEquals(versionBefore, versionAfter);

        mockMvc.perform(get("/api/me/summary")
                .with(testClient()).session(sessionA))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/me/summary")
                .with(testClient()).session(sessionB))
                .andExpect(status().isOk());

        assertFalse(sessionA.isInvalid());
        assertFalse(sessionB.isInvalid());
    }

    // =====================================================
    // 21. REVOCA DELLA SESSIONE DOPO DISABILITAZIONE
    // =====================================================

    @Test
    void disabledCredentialsRevokeExistingSession() throws Exception {
        String email = createCustomer(true);
        MockHttpSession session = loginSession(email, PASSWORD);

        mockMvc.perform(get("/api/me/summary")
                .with(testClient()).session(session))
                .andExpect(status().isOk());

        UUID customerId = credentialsRepository
                .findByCustomer_Email(email).orElseThrow().getCustomerId();

        entityManager.flush();
        int updated = jdbcTemplate.update("""
                UPDATE customer_credentials
                SET enabled = FALSE
                WHERE customer_id = ?
                """, customerId);
        assertEquals(1, updated);
        entityManager.clear();

        mockMvc.perform(get("/api/me/summary")
                .with(testClient()).session(session))
                .andExpect(status().isUnauthorized());
        assertTrue(session.isInvalid());

        CsrfSession bootstrap = obtainCsrfToken(null);
        mockMvc.perform(loginRequest(email, PASSWORD)
                .session(bootstrap.session())
                .header(bootstrap.headerName(), bootstrap.token()))
                .andExpect(status().isUnauthorized());
    }
}
