package com.vallabank.backend.security;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.springframework.beans.factory.annotation.Autowired;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;

import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageNotReadableException;

import org.springframework.mail.javamail.JavaMailSender;

import org.springframework.security.test.context.support.WithMockUser;

import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import org.springframework.transaction.annotation.Transactional;

import org.springframework.web.bind.MethodArgumentNotValidException;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

import static org.springframework.security.test.web.servlet.request
        .SecurityMockMvcRequestPostProcessors.csrf;

import static org.springframework.test.web.servlet.request
        .MockMvcRequestBuilders.post;

import static org.springframework.test.web.servlet.result
        .MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ExtendWith(OutputCaptureExtension.class)
@Transactional
class SecuritySensitiveLoggingIntegrationTest {

    // =====================================================
    // 1. DIPENDENZE
    // =====================================================

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JavaMailSender mailSender;

    // =====================================================
    // 2. ISOLAMENTO DEL RATE LIMITING
    // =====================================================

    private RequestPostProcessor remoteIp(String ip) {

        return request -> {

            request.setRemoteAddr(ip);

            return request;
        };
    }

    // =====================================================
    // 3. VERIFICA DEL CONTENUTO DEI LOG
    // =====================================================

    private void assertSafeValidationOutput(
            CapturedOutput output,
            String sensitiveValue
    ) {

        assertTrue(
                output.getAll().contains(
                        "Richiesta di sicurezza non valida: "
                        + "validazione fallita"
                ),
                "Il messaggio di validazione deve essere registrato"
        );

        assertFalse(
                output.getAll().contains(sensitiveValue),
                "Il valore sensibile non deve comparire nei log"
        );
    }

    // =====================================================
    // 4. PASSWORD NON VALIDA IN REGISTRAZIONE
    // =====================================================

    @Test
    void invalidRegistrationPasswordIsNotLogged(
            CapturedOutput output
    ) throws Exception {

        String sensitiveValue = "RegX7P9";

        String email =
                "logging-" + UUID.randomUUID()
                + "@example.com";

        String json = """
                {
                    "firstName": "Mario",
                    "lastName": "Rossi",
                    "email": "%s",
                    "password": "%s"
                }
                """.formatted(email, sensitiveValue);

        MvcResult result = mockMvc.perform(

                post("/api/onboarding/register")

                        .with(remoteIp("192.0.2.101"))

                        .contentType(
                                MediaType.APPLICATION_JSON
                        )

                        .content(json)
        )
        .andExpect(status().isBadRequest())
        .andReturn();

        assertInstanceOf(
                MethodArgumentNotValidException.class,
                result.getResolvedException()
        );

        assertEquals(
                "",
                result.getResponse().getContentAsString()
        );

        assertSafeValidationOutput(
                output,
                sensitiveValue
        );
    }

    // =====================================================
    // 5. PASSWORD NON VALIDA NEL RESET
    // =====================================================

    @Test
    void invalidResetPasswordIsNotLogged(
            CapturedOutput output
    ) throws Exception {

        String sensitiveValue = "ResetX8";

        String json = """
                {
                    "token":
                        "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
                    "newPassword": "%s"
                }
                """.formatted(sensitiveValue);

        MvcResult result = mockMvc.perform(

                post("/api/auth/password/reset")

                        .with(remoteIp("192.0.2.102"))

                        .contentType(
                                MediaType.APPLICATION_JSON
                        )

                        .content(json)
        )
        .andExpect(status().isBadRequest())
        .andReturn();

        assertInstanceOf(
                MethodArgumentNotValidException.class,
                result.getResolvedException()
        );

        assertEquals(
                "",
                result.getResponse().getContentAsString()
        );

        assertSafeValidationOutput(
                output,
                sensitiveValue
        );
    }

    // =====================================================
    // 6. PASSWORD NON VALIDA NEL CAMBIO PASSWORD
    // =====================================================

    @Test
    @WithMockUser(
            username = "logging@example.com",
            roles = "CUSTOMER"
    )
    void invalidChangedPasswordIsNotLogged(
            CapturedOutput output
    ) throws Exception {

        String sensitiveValue = "ChangeX9";

        String json = """
                {
                    "currentPassword": "DemoCurrentPassword123!",
                    "newPassword": "%s"
                }
                """.formatted(sensitiveValue);

        MvcResult result = mockMvc.perform(

                post("/api/auth/password/change")

                        .with(remoteIp("192.0.2.103"))

                        .with(csrf())

                        .contentType(
                                MediaType.APPLICATION_JSON
                        )

                        .content(json)
        )
        .andExpect(status().isBadRequest())
        .andReturn();

        assertInstanceOf(
                MethodArgumentNotValidException.class,
                result.getResolvedException()
        );

        assertEquals(
                "",
                result.getResponse().getContentAsString()
        );

        assertSafeValidationOutput(
                output,
                sensitiveValue
        );
    }

    // =====================================================
    // 7. RICHIESTA JSON MALFORMATA
    // =====================================================

    @Test
    void malformedSecurityRequestIsNotLogged(
            CapturedOutput output
    ) throws Exception {

        String sensitiveValue = "MalformedSecretX9";

        String malformedJson =
                "{\"email\":" + sensitiveValue + "}";

        MvcResult result = mockMvc.perform(

                post("/api/auth/password/forgot")

                        .with(remoteIp("192.0.2.104"))

                        .contentType(
                                MediaType.APPLICATION_JSON
                        )

                        .content(malformedJson)
        )
        .andExpect(status().isBadRequest())
        .andReturn();

        assertInstanceOf(
                HttpMessageNotReadableException.class,
                result.getResolvedException()
        );

        assertEquals(
                "",
                result.getResponse().getContentAsString()
        );

        assertTrue(
                output.getAll().contains(
                        "Richiesta di sicurezza non valida: "
                        + "corpo non leggibile"
                )
        );

        assertFalse(
                output.getAll().contains(sensitiveValue),
                "Il corpo non valido non deve comparire nei log"
        );
    }
}