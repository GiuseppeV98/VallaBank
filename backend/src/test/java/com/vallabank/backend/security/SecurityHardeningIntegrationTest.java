package com.vallabank.backend.security;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;

import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;

import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@DirtiesContext(
        classMode = DirtiesContext.ClassMode.BEFORE_EACH_TEST_METHOD
)
class SecurityHardeningIntegrationTest {

    // =====================================================
    // 1. DIPENDENZE
    // =====================================================

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private JavaMailSender mailSender;

    // =====================================================
    // 2. METODI DI SUPPORTO
    // =====================================================

    private RequestPostProcessor remoteIp(String ip) {

        return request -> {

            request.setRemoteAddr(ip);

            return request;
        };
    }

    private String forgotJson() {

        return """
                {
                    "email": "unknown@example.com"
                }
                """;
    }

    // =====================================================
    // 3. RATE LIMITING DELLE API PUBBLICHE
    // =====================================================

    @Test
    void publicRateLimitReturns429() throws Exception {

        String ip = "192.0.2.90";

        // Le prime 20 richieste vengono accettate.

        for (int i = 0; i < 20; i++) {

            mockMvc.perform(

                    post("/api/auth/password/forgot")
                            .with(remoteIp(ip))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(forgotJson())

            ).andExpect(status().isAccepted());
        }

        // La ventunesima richiesta viene bloccata.

        mockMvc.perform(

                post("/api/auth/password/forgot")
                        .with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(forgotJson())

        )
        .andExpect(status().isTooManyRequests())
        .andExpect(
                header().string("Retry-After", "900")
        );

        // Il blocco deve essere registrato nell'audit.

        Long count = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM security_audit_events
                WHERE event_type = 'RATE_LIMIT'
                  AND http_status = 429
                """,
                Long.class
        );

        assertNotNull(count);

        assertTrue(count >= 1L);
    }

    // =====================================================
    // 4. RATE LIMITING DELLE AUTENTICAZIONI FALLITE
    // =====================================================

    @Test
    void repeatedAuthenticationFailuresAreLimited()
            throws Exception {

        String ip = "192.0.2.91";

        // Le prime 20 richieste devono restituire HTTP 401.

        for (int i = 0; i < 20; i++) {

            mockMvc.perform(

                    get("/api/me/summary")
                            .with(remoteIp(ip))

            ).andExpect(status().isUnauthorized());
        }

        // La ventunesima richiesta deve essere bloccata.

        mockMvc.perform(

                get("/api/me/summary")
                        .with(remoteIp(ip))

        )
        .andExpect(status().isTooManyRequests())
        .andExpect(
                header().string("Retry-After", "900")
        );

        // Verifica della registrazione dei fallimenti.

        Long failures = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM security_audit_events
                WHERE event_type = 'AUTH_FAILURE'
                  AND http_status = 401
                """,
                Long.class
        );

        assertNotNull(failures);

        assertTrue(failures >= 20L);
    }

    // =====================================================
    // 5. REGISTRAZIONE DEGLI EVENTI DI SICUREZZA
    // =====================================================

    @Test
    void registrationCreatesAuditEvent() throws Exception {

        String email =
                "audit-" + UUID.randomUUID()
                + "@example.com";

        String json = """
                {
                    "firstName": "Mario",
                    "lastName": "Rossi",
                    "email": "%s",
                    "password": "PasswordValida123!"
                }
                """.formatted(email);

        mockMvc.perform(

                post("/api/onboarding/register")
                        .with(remoteIp("192.0.2.92"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json)

        ).andExpect(status().isAccepted());

        Long count = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM security_audit_events
                WHERE event_type = 'REGISTER_REQUEST'
                  AND http_status = 202
                """,
                Long.class
        );

        assertEquals(1L, count);
    }
}