
package com.vallabank.backend.security;

import com.vallabank.backend.customer.Customer;
import com.vallabank.backend.customer.CustomerRepository;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class CustomerOnboardingService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final CustomerRepository customerRepository;
    private final CustomerCredentialsRepository credentialsRepository;
    private final PasswordEncoder passwordEncoder;
    private final JdbcTemplate jdbcTemplate;
    private final JavaMailSender mailSender;
    private final String mailFrom;

    public CustomerOnboardingService(
            CustomerRepository customerRepository,
            CustomerCredentialsRepository credentialsRepository,
            PasswordEncoder passwordEncoder,
            JdbcTemplate jdbcTemplate,
            JavaMailSender mailSender,
            @Value("${vallabank.mail.from}") String mailFrom
    ) {
        this.customerRepository = customerRepository;
        this.credentialsRepository = credentialsRepository;
        this.passwordEncoder = passwordEncoder;
        this.jdbcTemplate = jdbcTemplate;
        this.mailSender = mailSender;
        this.mailFrom = mailFrom;
    }

    @Transactional
    public void register(RegisterCustomerRequest request) {

        String email = request.email()
                .trim()
                .toLowerCase(Locale.ROOT);

        String password = request.password();

        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Password troppo lunga per BCrypt"
            );
        }

        
        String passwordHash = passwordEncoder.encode(password);

        if (customerRepository.existsByEmailIgnoreCase(email)) {
                // Risposta HTTP identica alla registrazione accettata.
                // Non creiamo credenziali e non inviamo altre email.
        return;
        }


        // 1. Creazione dell'anagrafica
        Customer customer = new Customer(
                request.firstName().trim(),
                request.lastName().trim(),
                email
        );

        customer = customerRepository.saveAndFlush(customer);

        // 2. Hash della password

        // 3. Creazione delle credenziali disabilitate
        CustomerCredentials credentials =
                new CustomerCredentials(
                        customer,
                        passwordHash
                );

        credentialsRepository.saveAndFlush(credentials);

        // 4. Generazione del token casuale
        byte[] randomBytes = new byte[32];
        RANDOM.nextBytes(randomBytes);

        String token = Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(randomBytes);

        String tokenHash = hashToken(token);

        OffsetDateTime expiresAt =
                OffsetDateTime.now(ZoneOffset.UTC)
                        .plusMinutes(30);

        // 5. Nel database salviamo solo l'hash
        jdbcTemplate.update(
                """
                INSERT INTO customer_activation_tokens
                    (customer_id, token_hash, expires_at)
                VALUES (?, ?, ?)
                """,
                customer.getId(),
                tokenHash,
                expiresAt
        );

        // 6. Invio del token all'indirizzo registrato
        SimpleMailMessage message = new SimpleMailMessage();

        message.setFrom(mailFrom);
        message.setTo(email);
        message.setSubject("VallaBank - Attivazione account");

        message.setText(
                "Codice di attivazione VallaBank:\n"
                + token
                + "\nIl codice scade tra 30 minuti."
        );

        mailSender.send(message);
    }

    @Transactional
    public void activate(String token) {

        if (token == null
                || !token.matches("[A-Za-z0-9_-]{43}")) {

            throw invalidToken();
        }

        String tokenHash = hashToken(token);

        // Blocchiamo la riga durante l'attivazione
        List<ActivationRow> rows = jdbcTemplate.query(
                """
                SELECT customer_id, expires_at, used_at
                FROM customer_activation_tokens
                WHERE token_hash = ?
                FOR UPDATE
                """,
                (rs, rowNumber) -> new ActivationRow(
                        rs.getObject("customer_id", UUID.class),
                        rs.getObject(
                                "expires_at",
                                OffsetDateTime.class
                        ),
                        rs.getObject(
                                "used_at",
                                OffsetDateTime.class
                        )
                ),
                tokenHash
        );

        if (rows.isEmpty()) {
            throw invalidToken();
        }

        ActivationRow activation = rows.getFirst();

        OffsetDateTime now =
                OffsetDateTime.now(ZoneOffset.UTC);

        // Un token usato o scaduto non è valido
        if (activation.usedAt() != null
                || !activation.expiresAt().isAfter(now)) {

            throw invalidToken();
        }

        CustomerCredentials credentials =
                credentialsRepository
                        .findById(activation.customerId())
                        .orElseThrow(this::invalidToken);

        if (credentials.isEnabled()) {
            throw invalidToken();
        }

        // Attivazione delle credenziali
        credentials.activate();

        // Contrassegniamo il token come consumato
        int updated = jdbcTemplate.update(
                """
                UPDATE customer_activation_tokens
                SET used_at = ?
                WHERE customer_id = ?
                  AND used_at IS NULL
                """,
                now,
                activation.customerId()
        );

        if (updated != 1) {
            throw invalidToken();
        }
    }

    private String hashToken(String token) {

        try {
            MessageDigest digest =
                    MessageDigest.getInstance("SHA-256");

            byte[] hash = digest.digest(
                    token.getBytes(StandardCharsets.US_ASCII)
            );

            return HexFormat.of().formatHex(hash);

        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(
                    "SHA-256 non disponibile",
                    ex
            );
        }
    }

    private ResponseStatusException invalidToken() {
        return new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Token non valido o scaduto"
        );
    }

    private record ActivationRow(
            UUID customerId,
            OffsetDateTime expiresAt,
            OffsetDateTime usedAt
    ) {}
}
