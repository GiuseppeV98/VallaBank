
package com.vallabank.backend.customer;

import com.vallabank.backend.account.Account;
import com.vallabank.backend.account.AccountRepository;
import com.vallabank.backend.account.IbanValidator;
import com.vallabank.backend.security.CustomerCredentials;
import com.vallabank.backend.security.CustomerCredentialsRepository;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CustomerAccountOpeningIntegrationTest {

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

    private TestUser createCustomer(boolean enabled) {

        String email = "opening-"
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

        if (enabled) {
            credentials.activate();
        }

        credentialsRepository.saveAndFlush(credentials);

        return new TestUser(customer, email);
    }

    private ResultActions open(
            String email,
            UUID key,
            String ip
    ) throws Exception {

        return mockMvc.perform(
                post("/api/me/accounts")
                        .with(httpBasic(email, PASSWORD))
                        .with(csrf())
                        .with(request -> {
                            request.setRemoteAddr(ip);
                            return request;
                        })
                        .header(
                                "Idempotency-Key",
                                key.toString()
                        )
        );
    }

    @Test
    void unauthenticatedCustomerCannotOpenAccount()
            throws Exception {

        mockMvc.perform(
                post("/api/me/accounts")
                        .with(csrf())
                        .header(
                                "Idempotency-Key",
                                UUID.randomUUID().toString()
                        )
        ).andExpect(status().isUnauthorized());
    }

    @Test
    void csrfProtectionIsRequired()
            throws Exception {

        TestUser user = createCustomer(true);

        mockMvc.perform(
                post("/api/me/accounts")
                        .with(httpBasic(
                                user.email(),
                                PASSWORD
                        ))
                        .header(
                                "Idempotency-Key",
                                UUID.randomUUID().toString()
                        )
        ).andExpect(status().isForbidden());

        assertEquals(
                0,
                accountRepository.findAllByOwnerEmail(
                        user.email()
                ).size()
        );
    }

    @Test
    void missingOrInvalidIdempotencyKeyIsRejected()
            throws Exception {

        TestUser user = createCustomer(true);

        mockMvc.perform(
                post("/api/me/accounts")
                        .with(httpBasic(
                                user.email(),
                                PASSWORD
                        ))
                        .with(csrf())
        ).andExpect(status().isBadRequest());

        mockMvc.perform(
                post("/api/me/accounts")
                        .with(httpBasic(
                                user.email(),
                                PASSWORD
                        ))
                        .with(csrf())
                        .header(
                                "Idempotency-Key",
                                "not-a-uuid"
                        )
        ).andExpect(status().isBadRequest());
    }

    @Test
    void createsAccountForAuthenticatedCustomer()
            throws Exception {

        TestUser user = createCustomer(true);

        open(
                user.email(),
                UUID.randomUUID(),
                "192.0.2.101"
        )
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.customerId").value(
                        user.customer().getId().toString()
                ))
                .andExpect(jsonPath("$.accountType")
                        .value("CHECKING"))
                .andExpect(jsonPath("$.currency")
                        .value("EUR"))
                .andExpect(jsonPath("$.balance")
                        .value(0))
                .andExpect(jsonPath("$.status")
                        .value("ACTIVE"));

        List<Account> accounts =
                accountRepository.findAllByOwnerEmail(
                        user.email()
                );

        assertEquals(1, accounts.size());

        Account saved = accounts.getFirst();

        assertEquals(
                user.customer().getId(),
                saved.getCustomer().getId()
        );

        assertEquals(27, saved.getIban().length());

        assertTrue(
                new IbanValidator().isValid(
                        saved.getIban(),
                        null
                )
        );
    }

    @Test
    void repeatedRequestDoesNotCreateAnotherAccount()
            throws Exception {

        TestUser user = createCustomer(true);

        UUID key = UUID.randomUUID();

        String firstResponse = open(
                user.email(),
                key,
                "192.0.2.102"
        )
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();

        String secondResponse = open(
                user.email(),
                key,
                "192.0.2.102"
        )
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertEquals(firstResponse, secondResponse);

        assertEquals(
                1,
                accountRepository.findAllByOwnerEmail(
                        user.email()
                ).size()
        );
    }

    @Test
    void cannotExceedThreeAccounts()
            throws Exception {

        TestUser user = createCustomer(true);

        for (int i = 0; i < 3; i++) {

            open(
                    user.email(),
                    UUID.randomUUID(),
                    "192.0.2.103"
            ).andExpect(status().isCreated());
        }

        open(
                user.email(),
                UUID.randomUUID(),
                "192.0.2.103"
        ).andExpect(status().isConflict());

        assertEquals(
                3,
                accountRepository.findAllByOwnerEmail(
                        user.email()
                ).size()
        );
    }

    @Test
    void sameKeyIsScopedToEachCustomer()
            throws Exception {

        TestUser mario = createCustomer(true);
        TestUser luca = createCustomer(true);

        UUID sharedKey = UUID.randomUUID();

        open(
                mario.email(),
                sharedKey,
                "192.0.2.104"
        ).andExpect(status().isCreated());

        open(
                luca.email(),
                sharedKey,
                "192.0.2.105"
        ).andExpect(status().isCreated());

        Account marioAccount = accountRepository
                .findAllByOwnerEmail(mario.email())
                .getFirst();

        Account lucaAccount = accountRepository
                .findAllByOwnerEmail(luca.email())
                .getFirst();

        assertNotEquals(
                marioAccount.getId(),
                lucaAccount.getId()
        );

        assertNotEquals(
                marioAccount.getIban(),
                lucaAccount.getIban()
        );
    }

    @Test
    void disabledCustomerCannotOpenAccount()
            throws Exception {

        TestUser user = createCustomer(false);

        open(
                user.email(),
                UUID.randomUUID(),
                "192.0.2.106"
        ).andExpect(status().isUnauthorized());

        assertEquals(
                0,
                accountRepository.findAllByOwnerEmail(
                        user.email()
                ).size()
        );
    }
}
    