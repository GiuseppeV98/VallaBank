
package com.vallabank.backend.security;

import com.vallabank.backend.account.Account;
import com.vallabank.backend.account.AccountRepository;
import com.vallabank.backend.account.DemoIbanGenerator;
import com.vallabank.backend.customer.Customer;
import com.vallabank.backend.customer.CustomerRepository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "vallabank.security.public-max=2",
        "vallabank.security.auth-failures-max=50"
})
@AutoConfigureMockMvc
@Transactional
class FinalSecurityRegressionIntegrationTest {

    private static final String PASSWORD =
            "PasswordValida123!";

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

    @MockitoBean
    private JavaMailSender mailSender;

    // =====================================================
    // PREPARAZIONE DATI
    // =====================================================

    private record TestUser(
            Customer customer,
            String email
    ) {}

    private TestUser createUser() {

        String email = "security-final-"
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

    // =====================================================
    // TEST 1 - ACCESSO ANONIMO
    // =====================================================

    @Test
    void anonymousUsersCannotReadFinancialData()
            throws Exception {

        UUID accountId = UUID.randomUUID();

        mockMvc.perform(
                get(
                        "/api/me/accounts/{id}/reconciliation",
                        accountId
                )
        ).andExpect(status().isUnauthorized());

        mockMvc.perform(
                get(
                        "/api/me/accounts/{id}/status-history",
                        accountId
                )
        ).andExpect(status().isUnauthorized());

        mockMvc.perform(
                get("/api/me/summary")
        ).andExpect(status().isUnauthorized());
    }

    // =====================================================
    // TEST 2 - ISOLAMENTO TRA CLIENTI
    // =====================================================

    @Test
    void customerCannotAccessAnotherCustomersAccount()
            throws Exception {

        TestUser mario = createUser();
        TestUser luca = createUser();

        Account lucaAccount = createAccount(luca);

        // Mario non può leggere la riconciliazione di Luca.
        mockMvc.perform(
                get(
                        "/api/me/accounts/{id}/reconciliation",
                        lucaAccount.getId()
                )
                        .with(httpBasic(
                                mario.email(),
                                PASSWORD
                        ))
        ).andExpect(status().isForbidden());

        // Mario non può leggere lo storico di Luca.
        mockMvc.perform(
                get(
                        "/api/me/accounts/{id}/status-history",
                        lucaAccount.getId()
                )
                        .with(httpBasic(
                                mario.email(),
                                PASSWORD
                        ))
        ).andExpect(status().isForbidden());

        // Mario non può bloccare il conto di Luca.
        mockMvc.perform(
                post(
                        "/api/me/accounts/{id}/block",
                        lucaAccount.getId()
                )
                        .with(httpBasic(
                                mario.email(),
                                PASSWORD
                        ))
                        .with(csrf())
        ).andExpect(status().isForbidden());

        assertEquals(
                "ACTIVE",
                lucaAccount.getStatus()
        );
    }

    // =====================================================
    // TEST 3 - PROTEZIONE CSRF
    // =====================================================

    
    @Test
    void lifecycleChangesRequireCsrfToken()
            throws Exception {

        TestUser user = createUser();
        Account account = createAccount(user);

        // IP dedicato esclusivamente a questo test.
        // Evita interferenze con gli altri contatori.
        String testIp = "198.51.100.218";

        // PRIMA RICHIESTA:
        // Autenticazione presente, token CSRF assente.
        // Deve essere respinta con 403 Forbidden.

        mockMvc.perform(
                post(
                        "/api/me/accounts/{id}/block",
                        account.getId()
                )
                        .with(httpBasic(
                                user.email(),
                                PASSWORD
                        ))
                        .with(request -> {
                            request.setRemoteAddr(testIp);
                            return request;
                        })
        ).andExpect(status().isForbidden());

        // Verifichiamo che il conto non sia cambiato.
        assertEquals(
                "ACTIVE",
                account.getStatus()
        );

        // SECONDA RICHIESTA:
        // Autenticazione presente e token CSRF valido.
        // Deve essere consentita.

        mockMvc.perform(
                post(
                        "/api/me/accounts/{id}/block",
                        account.getId()
                )
                        .with(httpBasic(
                                user.email(),
                                PASSWORD
                        ))
                        .with(csrf())
                        .with(request -> {
                            request.setRemoteAddr(testIp);
                            return request;
                        })
        ).andExpect(status().isNoContent());

        // Il conto deve risultare bloccato.
        assertEquals(
                "BLOCKED",
                account.getStatus()
        );
    }


    // =====================================================
    // TEST 4 - CACHE DEI DATI FINANZIARI
    // =====================================================

    @Test
    void financialResponsesMustNotBeCached()
            throws Exception {

        TestUser user = createUser();
        Account account = createAccount(user);

        mockMvc.perform(
                get(
                        "/api/me/accounts/{id}/reconciliation",
                        account.getId()
                )
                        .with(httpBasic(
                                user.email(),
                                PASSWORD
                        ))
        )
                .andExpect(status().isOk())
                .andExpect(
                        header().string(
                                "Cache-Control",
                                containsString("no-store")
                        )
                );

        mockMvc.perform(
                get(
                        "/api/me/accounts/{id}/status-history",
                        account.getId()
                )
                        .with(httpBasic(
                                user.email(),
                                PASSWORD
                        ))
        )
                .andExpect(status().isOk())
                .andExpect(
                        header().string(
                                "Cache-Control",
                                containsString("no-store")
                        )
                );
    }

    // =====================================================
    // TEST 5 - RATE LIMITING NORMALIZZATO
    // =====================================================

    @Test
    void lifecycleEndpointsShareTheSameRateLimit()
            throws Exception {

        String testIp = "203.0.113.205";

        // Abbiamo configurato public-max=2
        // soltanto per questa classe di test.

        // Prima richiesta: passa il filtro di rate
        // limiting, ma viene rifiutata perché anonima.
        mockMvc.perform(
                post(
                        "/api/me/accounts/{id}/block",
                        UUID.randomUUID()
                )
                        .with(csrf())
                        .with(request -> {
                            request.setRemoteAddr(testIp);
                            return request;
                        })
        ).andExpect(status().isUnauthorized());

        // Seconda richiesta: cambia UUID e operazione,
        // ma utilizza lo stesso indirizzo IP.
        mockMvc.perform(
                post(
                        "/api/me/accounts/{id}/unblock",
                        UUID.randomUUID()
                )
                        .with(csrf())
                        .with(request -> {
                            request.setRemoteAddr(testIp);
                            return request;
                        })
        ).andExpect(status().isUnauthorized());

        // Terza richiesta: deve essere bloccata
        // dal SecurityMonitoringFilter prima di
        // raggiungere Spring Security.
        mockMvc.perform(
                post(
                        "/api/me/accounts/{id}/close",
                        UUID.randomUUID()
                )
                        .with(csrf())
                        .with(request -> {
                            request.setRemoteAddr(testIp);
                            return request;
                        })
        )
                .andExpect(status().is(429))
                .andExpect(
                        header().exists("Retry-After")
                );
    }
}
