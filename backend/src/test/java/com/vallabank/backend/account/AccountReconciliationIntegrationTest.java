
package com.vallabank.backend.account;

import com.vallabank.backend.customer.Customer;
import com.vallabank.backend.customer.CustomerRepository;
import com.vallabank.backend.security.CustomerCredentials;
import com.vallabank.backend.security.CustomerCredentialsRepository;
import com.vallabank.backend.transaction.AccountTransaction;
import com.vallabank.backend.transaction.AccountTransactionRepository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AccountReconciliationIntegrationTest {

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
    private AccountTransactionRepository transactionRepository;

    @Autowired
    private DemoIbanGenerator ibanGenerator;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @MockitoBean
    private JavaMailSender mailSender;

    private record TestUser(
            Customer customer,
            String email
    ) {}

    private TestUser createUser() {

        String email = "reconciliation-"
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

    private void deposit(Account account, String amount) {

        BigDecimal value = new BigDecimal(amount);

        account.deposit(value);
        accountRepository.saveAndFlush(account);

        transactionRepository.saveAndFlush(
                new AccountTransaction(
                        account,
                        value,
                        account.getBalance()
                )
        );
    }

    private void withdraw(Account account, String amount) {

        BigDecimal value = new BigDecimal(amount);

        account.withdraw(value);
        accountRepository.saveAndFlush(account);

        transactionRepository.saveAndFlush(
                AccountTransaction.withdrawal(
                        account,
                        value,
                        account.getBalance()
                )
        );
    }

    @Test
    void unauthenticatedRequestIsRejected()
            throws Exception {

        mockMvc.perform(
                get(
                        "/api/me/accounts/{id}/reconciliation",
                        UUID.randomUUID()
                )
                        .with(request -> {
                            request.setRemoteAddr("203.0.113.71");
                            return request;
                        })
        ).andExpect(status().isUnauthorized());
    }

    @Test
    void newAccountHasConsistentZeroBalance()
            throws Exception {

        TestUser user = createUser();
        Account account = createAccount(user);

        mockMvc.perform(
                get(
                        "/api/me/accounts/{id}/reconciliation",
                        account.getId()
                )
                        .with(httpBasic(user.email(), PASSWORD))
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.consistent").value(true))
                .andExpect(jsonPath("$.movementCount").value(0))
                .andExpect(jsonPath("$.calculatedBalance").value(0))
                .andExpect(jsonPath("$.recordedBalance").value(0))
                .andExpect(jsonPath("$.difference").value(0));
    }

    @Test
    void depositsAndWithdrawalsAreReconciled()
            throws Exception {

        TestUser user = createUser();
        Account account = createAccount(user);

        deposit(account, "100.00");
        deposit(account, "50.00");
        withdraw(account, "35.00");

        mockMvc.perform(
                get(
                        "/api/me/accounts/{id}/reconciliation",
                        account.getId()
                )
                        .with(httpBasic(user.email(), PASSWORD))
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.consistent").value(true))
                .andExpect(jsonPath("$.movementCount").value(3))
                .andExpect(jsonPath("$.totalCredits").value(150.00))
                .andExpect(jsonPath("$.totalDebits").value(35.00))
                .andExpect(jsonPath("$.calculatedBalance").value(115.00))
                .andExpect(jsonPath("$.recordedBalance").value(115.00));
    }

    @Test
    void transfersAreReconciledOnBothAccounts()
            throws Exception {

        TestUser user = createUser();

        Account source = createAccount(user);
        Account destination = createAccount(user);

        deposit(source, "100.00");

        String json = """
                {
                    "fromAccountId": "%s",
                    "toAccountId": "%s",
                    "amount": 30.00
                }
                """.formatted(
                        source.getId(),
                        destination.getId()
                );

        mockMvc.perform(
                post("/api/transfers")
                        .with(httpBasic(user.email(), PASSWORD))
                        .with(csrf())
                        .header(
                                "Idempotency-Key",
                                UUID.randomUUID().toString()
                        )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json)
        ).andExpect(status().isCreated());
        
        transactionRepository.flush();

        mockMvc.perform(
                get(
                        "/api/me/accounts/{id}/reconciliation",
                        source.getId()
                )
                        .with(httpBasic(user.email(), PASSWORD))
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.consistent").value(true))
                .andExpect(jsonPath("$.movementCount").value(2))
                .andExpect(jsonPath("$.totalDebits").value(30.00))
                .andExpect(jsonPath("$.calculatedBalance").value(70.00));

        mockMvc.perform(
                get(
                        "/api/me/accounts/{id}/reconciliation",
                        destination.getId()
                )
                        .with(httpBasic(user.email(), PASSWORD))
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.consistent").value(true))
                .andExpect(jsonPath("$.movementCount").value(1))
                .andExpect(jsonPath("$.totalCredits").value(30.00))
                .andExpect(jsonPath("$.calculatedBalance").value(30.00));
    }

    @Test
    void inconsistentBalanceIsDetected()
            throws Exception {

        TestUser user = createUser();
        Account account = createAccount(user);

        deposit(account, "100.00");

        // Corruzione simulata esclusivamente nel test.
        // Alteriamo il saldo senza creare un movimento.
        jdbcTemplate.update(
                """
                UPDATE accounts
                SET balance = balance + 5.00
                WHERE id = ?
                """,
                account.getId()
        );

        mockMvc.perform(
                get(
                        "/api/me/accounts/{id}/reconciliation",
                        account.getId()
                )
                        .with(httpBasic(user.email(), PASSWORD))
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.consistent").value(false))
                .andExpect(jsonPath("$.calculatedBalance").value(100.00))
                .andExpect(jsonPath("$.recordedBalance").value(105.00))
                .andExpect(jsonPath("$.difference").value(5.00));
    }

    @Test
    void customerCannotReconcileAnotherCustomersAccount()
            throws Exception {

        TestUser mario = createUser();
        TestUser luca = createUser();

        Account lucaAccount = createAccount(luca);

        mockMvc.perform(
                get(
                        "/api/me/accounts/{id}/reconciliation",
                        lucaAccount.getId()
                )
                        .with(httpBasic(mario.email(), PASSWORD))
        ).andExpect(status().isForbidden());

        mockMvc.perform(
                get(
                        "/api/me/accounts/{id}/reconciliation",
                        UUID.randomUUID()
                )
                        .with(httpBasic(mario.email(), PASSWORD))
        ).andExpect(status().isNotFound());
    }
}
