package com.vallabank.backend.security;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;

import org.springframework.http.MediaType;

import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import org.springframework.transaction.annotation.Transactional;

import static org.springframework.security.test.web.servlet.request
        .SecurityMockMvcRequestPostProcessors.csrf;

import static org.springframework.security.test.web.servlet.request
        .SecurityMockMvcRequestPostProcessors.httpBasic;

import static org.springframework.test.web.servlet.request
        .MockMvcRequestBuilders.get;

import static org.springframework.test.web.servlet.request
        .MockMvcRequestBuilders.post;

import static org.springframework.test.web.servlet.result
        .MockMvcResultMatchers.header;

import static org.springframework.test.web.servlet.result
        .MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "vallabank.security.public-max=3",
        "vallabank.security.auth-failures-max=3",
        "vallabank.security.window-seconds=900"
})
@AutoConfigureMockMvc
@Transactional
class SessionRateLimitIntegrationTest {

    // =====================================================
    // 1. DIPENDENZE
    // =====================================================

    @Autowired
    private MockMvc mockMvc;

    // =====================================================
    // 2. IDENTIFICAZIONE DEL CLIENTE DI TEST
    // =====================================================

    private RequestPostProcessor client(String address) {

        return request -> {

            request.setRemoteAddr(address);

            return request;
        };
    }

    // =====================================================
    // 3. VERIFICHE SESSIONE ANONIMA
    // =====================================================

    @Test
    void anonymousSessionChecksDoNotConsumeAuthenticationLimit()
            throws Exception {

        String address = "192.0.2.31";

        // Superiamo intenzionalmente il limite di 3.

        for (int i = 0; i < 5; i++) {

            mockMvc.perform(

                    get("/api/me")

                            .with(client(address))
            )
            .andExpect(status().isUnauthorized());
        }

        // Il contatore generale non deve essere esaurito.
        // La risposta attesa resta 401 e non 429.

        mockMvc.perform(

                get("/api/me/summary")

                        .with(client(address))
        )
        .andExpect(status().isUnauthorized());

        // Deve essere ancora possibile ottenere
        // un token CSRF per effettuare il login.

        mockMvc.perform(

                get("/api/auth/csrf")

                        .with(client(address))
        )
        .andExpect(status().isOk());
    }

    // =====================================================
    // 4. RATE LIMITING HTTP BASIC
    // =====================================================

    @Test
    void basicAuthenticationFailuresRemainRateLimited()
            throws Exception {

        String address = "192.0.2.32";

        // Tre tentativi HTTP Basic falliti.

        for (int i = 0; i < 3; i++) {

            mockMvc.perform(

                    get("/api/me")

                            .with(client(address))

                            .with(httpBasic(
                                    "missing@example.com",
                                    "InvalidTestPassword123!"
                            ))
            )
            .andExpect(status().isUnauthorized());
        }

        // Il quarto tentativo deve essere bloccato.

        mockMvc.perform(

                get("/api/me")

                        .with(client(address))

                        .with(httpBasic(
                                "missing@example.com",
                                "InvalidTestPassword123!"
                        ))
        )
        .andExpect(status().isTooManyRequests())
        .andExpect(
                header().string("Retry-After", "900")
        );

        // La verifica sessione senza Authorization
        // deve invece rimanere disponibile.

        mockMvc.perform(

                get("/api/me")

                        .with(client(address))
        )
        .andExpect(status().isUnauthorized());

        mockMvc.perform(

                get("/api/auth/csrf")

                        .with(client(address))
        )
        .andExpect(status().isOk());
    }

    // =====================================================
    // 5. RATE LIMITING LOGIN TRAMITE SESSIONE
    // =====================================================

    @Test
    void sessionLoginAttemptsAreRateLimited()
            throws Exception {

        String address = "192.0.2.33";

        for (int i = 0; i < 3; i++) {

            mockMvc.perform(

                    post("/api/auth/login")

                            .with(client(address))

                            .with(csrf())

                            .contentType(
                                    MediaType
                                        .APPLICATION_FORM_URLENCODED
                            )

                            .param(
                                    "email",
                                    "missing@example.com"
                            )

                            .param(
                                    "password",
                                    "InvalidTestPassword123!"
                            )
            )
            .andExpect(status().isUnauthorized());
        }

        // Il quarto tentativo supera il limite.

        mockMvc.perform(

                post("/api/auth/login")

                        .with(client(address))

                        .with(csrf())

                        .contentType(
                                MediaType
                                    .APPLICATION_FORM_URLENCODED
                        )

                        .param(
                                "email",
                                "missing@example.com"
                        )

                        .param(
                                "password",
                                "InvalidTestPassword123!"
                        )
        )
        .andExpect(status().isTooManyRequests())
        .andExpect(
                header().string("Retry-After", "900")
        );
    }
}