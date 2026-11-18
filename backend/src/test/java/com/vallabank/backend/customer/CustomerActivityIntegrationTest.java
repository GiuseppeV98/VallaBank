
package com.vallabank.backend.customer;

import com.vallabank.backend.account.Account;
import com.vallabank.backend.account.AccountRepository;
import com.vallabank.backend.security.CustomerCredentials;
import com.vallabank.backend.security.CustomerCredentialsRepository;
import com.vallabank.backend.transaction.AccountTransaction;
import com.vallabank.backend.transaction.AccountTransactionRepository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CustomerActivityIntegrationTest {

    private static final String PASSWORD = "PasswordValida123!";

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
    private PasswordEncoder passwordEncoder;

    @MockitoBean
    private JavaMailSender mailSender;

    private record TestUser(Customer customer, String email) {}

    private TestUser createCustomer() {

        String email = "activity-"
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

    private Account createAccount(Customer customer) {

        String iban = "IT"
                + UUID.randomUUID().toString()
                        .replace("-", "")
                        .substring(0, 25);

        return accountRepository.saveAndFlush(
                new Account(customer, iban)
        );
    }

    private AccountTransaction addDeposit(
            Account account,
            String amount
    ) {

        BigDecimal value = new BigDecimal(amount);

        account.deposit(value);

        accountRepository.saveAndFlush(account);

        return transactionRepository.saveAndFlush(
                new AccountTransaction(
                        account,
                        value,
                        account.getBalance()
                )
        );
    }

    @Test
    void unauthenticatedRequestsAreRejected()
            throws Exception {

        mockMvc.perform(
                get("/api/me/transactions")
                        .with(request -> {
                            request.setRemoteAddr("192.0.2.81");
                            return request;
                        })
        ).andExpect(status().isUnauthorized());
    }

    @Test
    void customerWithoutMovementsGetsEmptyPage()
            throws Exception {

        TestUser user = createCustomer();

        mockMvc.perform(
                get("/api/me/transactions")
                        .with(httpBasic(user.email(), PASSWORD))
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transactions.length()").value(0))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.totalPages").value(0));
    }

    @Test
    void customerCanOnlySeeOwnMovements()
            throws Exception {

        TestUser mario = createCustomer();
        TestUser luca = createCustomer();

        Account firstAccount = createAccount(mario.customer());
        Account secondAccount = createAccount(mario.customer());
        Account otherAccount = createAccount(luca.customer());

        addDeposit(firstAccount, "100.00");
        addDeposit(secondAccount, "200.00");
        addDeposit(otherAccount, "999.00");

        mockMvc.perform(
                get("/api/me/transactions")
                        .with(httpBasic(mario.email(), PASSWORD))
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.transactions.length()").value(2))
                .andExpect(jsonPath(
                        "$.transactions[*].iban",
                        containsInAnyOrder(
                                firstAccount.getIban(),
                                secondAccount.getIban()
                        )
                ));
    }

    @Test
    void paginationWorksAcrossMultipleAccounts()
            throws Exception {

        TestUser user = createCustomer();

        Account first = createAccount(user.customer());
        Account second = createAccount(user.customer());

        addDeposit(first, "10.00");
        addDeposit(second, "20.00");
        addDeposit(first, "30.00");

        mockMvc.perform(
                get("/api/me/transactions")
                        .param("page", "0")
                        .param("size", "2")
                        .with(httpBasic(user.email(), PASSWORD))
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transactions.length()").value(2))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.page").value(0));

        mockMvc.perform(
                get("/api/me/transactions")
                        .param("page", "1")
                        .param("size", "2")
                        .with(httpBasic(user.email(), PASSWORD))
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transactions.length()").value(1))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.page").value(1));
    }

    @Test
    void invalidPaginationIsRejected()
            throws Exception {

        TestUser user = createCustomer();

        mockMvc.perform(
                get("/api/me/transactions")
                        .param("page", "-1")
                        .with(httpBasic(user.email(), PASSWORD))
        ).andExpect(status().isBadRequest());

        mockMvc.perform(
                get("/api/me/transactions")
                        .param("size", "0")
                        .with(httpBasic(user.email(), PASSWORD))
        ).andExpect(status().isBadRequest());

        mockMvc.perform(
                get("/api/me/transactions")
                        .param("size", "101")
                        .with(httpBasic(user.email(), PASSWORD))
        ).andExpect(status().isBadRequest());
    }
}
