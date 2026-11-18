
package com.vallabank.backend.customer;

import com.vallabank.backend.account.Account;
import com.vallabank.backend.account.AccountRepository;
import com.vallabank.backend.security.CustomerCredentials;
import com.vallabank.backend.security.CustomerCredentialsRepository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CustomerSummaryIntegrationTest {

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
    private PasswordEncoder passwordEncoder;

    @MockitoBean
    private JavaMailSender mailSender;

    private record TestUser(
            Customer customer,
            String email
    ) {}

    private TestUser createCustomer() {

        String email = "summary-"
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

    private Account createAccount(
            Customer customer,
            String currency,
            String amount,
            String status
    ) {

        String iban = "IT"
                + UUID.randomUUID().toString()
                        .replace("-", "")
                        .substring(0, 25);

        Account account = new Account(customer, iban);

        // Solo per creare dati di test in valute diverse.
        ReflectionTestUtils.setField(
                account, "currency", currency
        );

        BigDecimal value = new BigDecimal(amount);

        if (value.signum() > 0) {
            account.deposit(value);
        }

        // Impostiamo lo stato dopo il deposito.
        ReflectionTestUtils.setField(
                account, "status", status
        );

        return accountRepository.saveAndFlush(account);
    }

    @Test
    void unauthenticatedRequestIsRejected() throws Exception {

        mockMvc.perform(
                get("/api/me/summary")
                        .with(request -> {
                            request.setRemoteAddr("198.51.100.91");
                            return request;
                        })
        ).andExpect(status().isUnauthorized());
    }

    @Test
    void customerWithoutAccountsGetsEmptySummary()
            throws Exception {

        TestUser user = createCustomer();

        mockMvc.perform(
                get("/api/me/summary")
                        .with(httpBasic(user.email(), PASSWORD))
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountsCount").value(0))
                .andExpect(jsonPath("$.activeAccounts").value(0))
                .andExpect(jsonPath(
                        "$.balancesByCurrency.length()"
                ).value(0));
    }

    @Test
    void summaryIncludesOnlyOwnAccountBalances()
            throws Exception {

        TestUser mario = createCustomer();
        TestUser luca = createCustomer();

        createAccount(
                mario.customer(),
                "EUR", "125.30", "ACTIVE"
        );

        createAccount(
                mario.customer(),
                "EUR", "74.70", "ACTIVE"
        );

        // Questo saldo NON deve essere incluso.
        createAccount(
                luca.customer(),
                "EUR", "999.00", "ACTIVE"
        );

        mockMvc.perform(
                get("/api/me/summary")
                        .with(httpBasic(mario.email(), PASSWORD))
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountsCount").value(2))
                .andExpect(jsonPath("$.activeAccounts").value(2))
                .andExpect(jsonPath(
                        "$.balancesByCurrency.length()"
                ).value(1))
                .andExpect(jsonPath(
                        "$.balancesByCurrency[0].currency"
                ).value("EUR"))
                .andExpect(jsonPath(
                        "$.balancesByCurrency[0].accounts"
                ).value(2))
                .andExpect(jsonPath(
                        "$.balancesByCurrency[0].totalBalance"
                ).value(200.00));
    }

    @Test
    void differentCurrenciesAreNotMixed()
            throws Exception {

        TestUser user = createCustomer();

        createAccount(
                user.customer(),
                "EUR", "100.00", "ACTIVE"
        );

        createAccount(
                user.customer(),
                "USD", "50.00", "ACTIVE"
        );

        mockMvc.perform(
                get("/api/me/summary")
                        .with(httpBasic(user.email(), PASSWORD))
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountsCount").value(2))
                .andExpect(jsonPath(
                        "$.balancesByCurrency.length()"
                ).value(2))
                .andExpect(jsonPath(
                        "$.balancesByCurrency[0].currency"
                ).value("EUR"))
                .andExpect(jsonPath(
                        "$.balancesByCurrency[0].totalBalance"
                ).value(100.00))
                .andExpect(jsonPath(
                        "$.balancesByCurrency[1].currency"
                ).value("USD"))
                .andExpect(jsonPath(
                        "$.balancesByCurrency[1].totalBalance"
                ).value(50.00));
    }

    @Test
    void blockedAccountsAreNotCountedAsActive()
            throws Exception {

        TestUser user = createCustomer();

        createAccount(
                user.customer(),
                "EUR", "25.00", "ACTIVE"
        );

        createAccount(
                user.customer(),
                "EUR", "10.00", "BLOCKED"
        );

        mockMvc.perform(
                get("/api/me/summary")
                        .with(httpBasic(user.email(), PASSWORD))
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountsCount").value(2))
                .andExpect(jsonPath("$.activeAccounts").value(1))
                .andExpect(jsonPath(
                        "$.balancesByCurrency[0].totalBalance"
                ).value(35.00));
    }
}
