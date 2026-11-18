
package com.vallabank.backend.transaction;

import com.jayway.jsonpath.JsonPath;
import com.vallabank.backend.account.Account;
import com.vallabank.backend.account.AccountRepository;
import com.vallabank.backend.account.DemoIbanGenerator;
import com.vallabank.backend.customer.Customer;
import com.vallabank.backend.customer.CustomerRepository;
import com.vallabank.backend.security.CustomerCredentials;
import com.vallabank.backend.security.CustomerCredentialsRepository;

import jakarta.persistence.EntityManager;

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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class BankingLedgerIntegrityIntegrationTest {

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
    private DemoIbanGenerator ibanGenerator;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManager entityManager;

    @MockitoBean
    private JavaMailSender mailSender;

    // ===================================================
    // 1. RECORD DI SUPPORTO
    // ===================================================

    private record TestUser(
            Customer customer,
            String email
    ) {}

    private record LedgerRow(
            UUID id,
            String type,
            BigDecimal amount,
            BigDecimal balanceAfter,
            UUID transferId
    ) {}

    private record TransferData(
            UUID source,
            UUID destination,
            BigDecimal amount
    ) {}

    private record TransferMovementRow(
            UUID accountId,
            String type,
            BigDecimal amount
    ) {}

    // ===================================================
    // 2. CREAZIONE DATI DI TEST
    // ===================================================

    private TestUser createUser() {

        String email = "ledger-"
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

        Account account = new Account(
                user.customer(),
                ibanGenerator.nextDemoIban()
        );

        return accountRepository.saveAndFlush(account);
    }

    // ===================================================
    // 3. OPERAZIONI BANCARIE
    // ===================================================

    private void deposit(
            TestUser user,
            Account account,
            String amount
    ) throws Exception {

        moneyOperation(
                user,
                account,
                amount,
                "deposits"
        ).andExpect(status().isCreated());
    }

    private void withdraw(
            TestUser user,
            Account account,
            String amount
    ) throws Exception {

        moneyOperation(
                user,
                account,
                amount,
                "withdrawals"
        ).andExpect(status().isCreated());
    }

    private ResultActions moneyOperation(
            TestUser user,
            Account account,
            String amount,
            String operation
    ) throws Exception {

        return mockMvc.perform(
                post(
                        "/api/accounts/{id}/{operation}",
                        account.getId(),
                        operation
                )
                        .with(httpBasic(
                                user.email(),
                                PASSWORD
                        ))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                "{\"amount\":" + amount + "}"
                        )
        );
    }

    private ResultActions transfer(
            TestUser user,
            Account source,
            Account destination,
            String amount,
            UUID idempotencyKey
    ) throws Exception {

        String body = """
                {
                    "fromAccountId": "%s",
                    "toAccountId": "%s",
                    "amount": %s
                }
                """.formatted(
                        source.getId(),
                        destination.getId(),
                        amount
                );

        return mockMvc.perform(
                post("/api/transfers")
                        .with(httpBasic(
                                user.email(),
                                PASSWORD
                        ))
                        .with(csrf())
                        .header(
                                "Idempotency-Key",
                                idempotencyKey.toString()
                        )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
        );
    }

    private UUID successfulTransfer(
            TestUser user,
            Account source,
            Account destination,
            String amount,
            UUID key
    ) throws Exception {

        String json = transfer(
                user,
                source,
                destination,
                amount,
                key
        )
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();

        return UUID.fromString(
                (String) JsonPath.read(json, "$.transferId")
        );
    }

    // ===================================================
    // 4. SINCRONIZZAZIONE JPA
    // ===================================================

    private void synchronize() {
        entityManager.flush();
    }

    // ===================================================
    // 5. LETTURA MOVIMENTI E SALDI
    // ===================================================

    private List<LedgerRow> movements(UUID accountId) {

        return jdbcTemplate.query(
                """
                SELECT
                    id,
                    transaction_type,
                    amount,
                    balance_after,
                    transfer_id
                FROM account_transactions
                WHERE account_id = ?
                ORDER BY created_at ASC, id ASC
                """,
                (rs, rowNum) -> new LedgerRow(
                        rs.getObject("id", UUID.class),
                        rs.getString("transaction_type"),
                        rs.getBigDecimal("amount"),
                        rs.getBigDecimal("balance_after"),
                        rs.getObject("transfer_id", UUID.class)
                ),
                accountId
        );
    }

    private BigDecimal recordedBalance(UUID accountId) {

        return jdbcTemplate.queryForObject(
                """
                SELECT balance
                FROM accounts
                WHERE id = ?
                """,
                BigDecimal.class,
                accountId
        );
    }

    // ===================================================
    // 6. CONTROLLO DEI SALDI E DEI MOVIMENTI
    // ===================================================

    private List<String> accountIssues(UUID accountId) {

        List<String> issues = new ArrayList<>();

        BigDecimal runningBalance =
                new BigDecimal("0.00");

        for (LedgerRow movement : movements(accountId)) {

            if (movement.amount() == null
                    || movement.amount().signum() <= 0) {

                issues.add(
                        "Importo non valido: " + movement.id()
                );

                continue;
            }

            switch (movement.type()) {

                case "DEPOSIT", "TRANSFER_IN" ->
                        runningBalance = runningBalance.add(
                                movement.amount()
                        );

                case "WITHDRAWAL", "TRANSFER_OUT" ->
                        runningBalance = runningBalance.subtract(
                                movement.amount()
                        );

                default -> {
                    issues.add(
                            "Tipo non riconosciuto: " + movement.id()
                    );
                    continue;
                }
            }

            if (movement.balanceAfter() == null
                    || movement.balanceAfter()
                            .compareTo(runningBalance) != 0) {

                issues.add(
                        "balance_after incoerente: "
                                + movement.id()
                );
            }

            boolean isTransfer =
                    "TRANSFER_IN".equals(movement.type())
                    || "TRANSFER_OUT".equals(movement.type());

            if (isTransfer && movement.transferId() == null) {

                issues.add(
                        "Bonifico senza transfer_id: "
                                + movement.id()
                );
            }

            if (!isTransfer && movement.transferId() != null) {

                issues.add(
                        "Movimento ordinario con transfer_id: "
                                + movement.id()
                );
            }
        }

        BigDecimal storedBalance =
                recordedBalance(accountId);

        if (storedBalance == null
                || storedBalance.compareTo(runningBalance) != 0) {

            issues.add(
                    "Saldo finale non coerente con i movimenti"
            );
        }

        return issues;
    }

    // ===================================================
    // 7. CONTROLLO INTEGRITA' DEI BONIFICI
    // ===================================================

    private List<String> transferIssues(UUID transferId) {

        List<String> issues = new ArrayList<>();

        // Recuperiamo il bonifico principale.

        List<TransferData> transfers = jdbcTemplate.query(
                """
                SELECT
                    from_account_id,
                    to_account_id,
                    amount
                FROM transfers
                WHERE id = ?
                """,
                (rs, rowNum) -> new TransferData(
                        rs.getObject(
                                "from_account_id",
                                UUID.class
                        ),
                        rs.getObject(
                                "to_account_id",
                                UUID.class
                        ),
                        rs.getBigDecimal("amount")
                ),
                transferId
        );

        if (transfers.size() != 1) {

            issues.add(
                    "Bonifico inesistente o duplicato"
            );

            return issues;
        }

        TransferData transfer = transfers.getFirst();

        // Recuperiamo i movimenti associati al bonifico.
        // Qui utilizziamo TransferMovementRow.

        List<TransferMovementRow> rows = jdbcTemplate.query(
                """
                SELECT
                    account_id,
                    transaction_type,
                    amount
                FROM account_transactions
                WHERE transfer_id = ?
                """,
                (rs, rowNum) -> new TransferMovementRow(
                        rs.getObject("account_id", UUID.class),
                        rs.getString("transaction_type"),
                        rs.getBigDecimal("amount")
                ),
                transferId
        );

        // Ogni bonifico deve avere due movimenti.

        if (rows.size() != 2) {

            issues.add(
                    "Il bonifico non possiede esattamente 2 movimenti"
            );
        }

        int outgoingCount = 0;
        int incomingCount = 0;

        for (TransferMovementRow row : rows) {

            if ("TRANSFER_OUT".equals(row.type())) {

                outgoingCount++;

                // L'uscita deve appartenere
                // al conto di origine.

                if (!transfer.source().equals(row.accountId())) {

                    issues.add(
                            "TRANSFER_OUT associato al conto errato"
                    );
                }

            } else if ("TRANSFER_IN".equals(row.type())) {

                incomingCount++;

                // L'entrata deve appartenere
                // al conto destinatario.

                if (!transfer.destination().equals(row.accountId())) {

                    issues.add(
                            "TRANSFER_IN associato al conto errato"
                    );
                }

            } else {

                issues.add(
                        "Tipo di movimento non valido nel bonifico"
                );
            }

            // L'importo di ogni movimento deve
            // coincidere con l'importo del bonifico.

            if (row.amount() == null
                    || row.amount().compareTo(
                            transfer.amount()
                    ) != 0) {

                issues.add(
                        "Importo del movimento diverso dal bonifico"
                );
            }
        }

        // Deve esserci esattamente un'uscita
        // ed esattamente un'entrata.

        if (outgoingCount != 1 || incomingCount != 1) {

            issues.add(
                    "Coppia TRANSFER_OUT / TRANSFER_IN non valida"
            );
        }

        return issues;
    }

    // ===================================================
    // TEST 1 - SALDI INTERMEDI
    // ===================================================

    @Test
    void sequentialMovementsHaveCorrectBalances()
            throws Exception {

        TestUser user = createUser();
        Account account = createAccount(user);

        deposit(user, account, "100.00");
        withdraw(user, account, "37.25");
        deposit(user, account, "10.05");

        synchronize();

        assertEquals(
                3,
                movements(account.getId()).size()
        );

        assertEquals(
                0,
                new BigDecimal("72.80").compareTo(
                        recordedBalance(account.getId())
                )
        );

        List<String> issues =
                accountIssues(account.getId());

        assertTrue(
                issues.isEmpty(),
                "Anomalie: " + issues
        );
    }

    // ===================================================
    // TEST 2 - COPPIA CONTABILE DEL BONIFICO
    // ===================================================

    @Test
    void transferCreatesMatchingLedgerEntries()
            throws Exception {

        TestUser user = createUser();

        Account source = createAccount(user);
        Account destination = createAccount(user);

        deposit(user, source, "100.00");

        UUID transferId = successfulTransfer(
                user,
                source,
                destination,
                "30.00",
                UUID.randomUUID()
        );

        synchronize();

        List<String> issues = transferIssues(transferId);

        assertTrue(
                issues.isEmpty(),
                "Bonifico non coerente: " + issues
        );

        assertEquals(
                2,
                movements(source.getId()).size()
        );

        assertEquals(
                1,
                movements(destination.getId()).size()
        );

        assertTrue(
                accountIssues(source.getId()).isEmpty()
        );

        assertTrue(
                accountIssues(destination.getId()).isEmpty()
        );
    }

    // ===================================================
    // TEST 3 - IDEMPOTENZA DEL BONIFICO
    // ===================================================

    @Test
    void replayDoesNotDuplicateTransferMovements()
            throws Exception {

        TestUser user = createUser();

        Account source = createAccount(user);
        Account destination = createAccount(user);

        deposit(user, source, "60.00");

        UUID key = UUID.randomUUID();

        // Prima richiesta: viene creato il bonifico.

        UUID firstId = successfulTransfer(
                user,
                source,
                destination,
                "15.00",
                key
        );

        // Seconda richiesta con la stessa chiave:
        // deve recuperare il bonifico esistente.

        
        String secondJson = transfer(
                user,
                source,
                destination,
                "15.00",
                key
        )
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();

        UUID secondId = UUID.fromString(
                (String) JsonPath.read(
                        secondJson,
                        "$.transferId"
                )
        );

        synchronize();

        assertEquals(firstId, secondId);

        Long numberOfTransfers =
                jdbcTemplate.queryForObject(
                        """
                        SELECT COUNT(*)
                        FROM transfers
                        WHERE id = ?
                        """,
                        Long.class,
                        firstId
                );

        assertNotNull(numberOfTransfers);

        assertEquals(
                1L,
                numberOfTransfers.longValue()
        );

        assertEquals(
                2,
                movements(source.getId()).size()
        );

        assertEquals(
                1,
                movements(destination.getId()).size()
        );

        assertTrue(
                transferIssues(firstId).isEmpty()
        );

        assertTrue(
                accountIssues(source.getId()).isEmpty()
        );

        assertTrue(
                accountIssues(destination.getId()).isEmpty()
        );
    }

    // ===================================================
    // TEST 4 - FONDI INSUFFICIENTI
    // ===================================================

    @Test
    void rejectedTransferDoesNotModifyLedger()
            throws Exception {

        TestUser user = createUser();

        Account source = createAccount(user);
        Account destination = createAccount(user);

        deposit(user, source, "5.00");

        // Tentiamo un bonifico da 8 euro,
        // ma il conto possiede soltanto 5 euro.

        transfer(
                user,
                source,
                destination,
                "8.00",
                UUID.randomUUID()
        ).andExpect(status().isConflict());

        synchronize();

        // Verifichiamo che non sia stato creato
        // alcun bonifico nella tabella transfers.

        Long transferCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM transfers
                WHERE from_account_id = ?
                  AND to_account_id = ?
                """,
                Long.class,
                source.getId(),
                destination.getId()
        );

        assertNotNull(transferCount);

        assertEquals(
                0L,
                transferCount.longValue()
        );

        // Deve rimanere soltanto il deposito iniziale.

        assertEquals(
                1,
                movements(source.getId()).size()
        );

        assertEquals(
                0,
                movements(destination.getId()).size()
        );

        assertEquals(
                0,
                new BigDecimal("5.00").compareTo(
                        recordedBalance(source.getId())
                )
        );

        assertEquals(
                0,
                BigDecimal.ZERO.compareTo(
                        recordedBalance(destination.getId())
                )
        );

        assertTrue(
                accountIssues(source.getId()).isEmpty()
        );
    }

    // ===================================================
    // TEST 5 - SALDO INTERMEDIO ALTERATO
    // ===================================================

    @Test
    void alteredIntermediateBalanceIsDetected()
            throws Exception {

        TestUser user = createUser();
        Account account = createAccount(user);

        deposit(user, account, "100.00");
        withdraw(user, account, "25.00");

        synchronize();

        // Simuliamo un errore nei dati contabili.

        int updated = jdbcTemplate.update(
                """
                UPDATE account_transactions
                SET balance_after = balance_after + 5.00
                WHERE account_id = ?
                  AND transaction_type = 'DEPOSIT'
                """,
                account.getId()
        );

        assertEquals(1, updated);

        List<String> issues =
                accountIssues(account.getId());

        assertTrue(
                issues.stream().anyMatch(
                        issue -> issue.contains("balance_after")
                ),
                "L'alterazione non è stata rilevata"
        );
    }

    // ===================================================
    // TEST 6 - BONIFICO ALTERATO
    // ===================================================

    @Test
    void alteredTransferPairIsDetected()
            throws Exception {

        TestUser user = createUser();

        Account source = createAccount(user);
        Account destination = createAccount(user);

        deposit(user, source, "40.00");

        UUID transferId = successfulTransfer(
                user,
                source,
                destination,
                "10.00",
                UUID.randomUUID()
        );

        synchronize();

        // Modifichiamo artificialmente l'importo
        // del movimento di entrata.

        int updated = jdbcTemplate.update(
                """
                UPDATE account_transactions
                SET amount = amount + 1.00
                WHERE transfer_id = ?
                  AND transaction_type = 'TRANSFER_IN'
                """,
                transferId
        );

        assertEquals(1, updated);

        List<String> issues =
                transferIssues(transferId);

        assertFalse(
                issues.isEmpty(),
                "La coppia alterata non è stata rilevata"
        );
    }
}
