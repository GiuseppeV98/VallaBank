
package com.vallabank.backend.security;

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
public class CustomerPasswordService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final CustomerCredentialsRepository credentialsRepository;
    private final PasswordEncoder passwordEncoder;
    private final JdbcTemplate jdbcTemplate;
    private final JavaMailSender mailSender;
    private final String mailFrom;

    public CustomerPasswordService(
            CustomerCredentialsRepository credentialsRepository,
            PasswordEncoder passwordEncoder,
            JdbcTemplate jdbcTemplate,
            JavaMailSender mailSender,
            @Value("${vallabank.mail.from}") String mailFrom
    ) {
        this.credentialsRepository = credentialsRepository;
        this.passwordEncoder = passwordEncoder;
        this.jdbcTemplate = jdbcTemplate;
        this.mailSender = mailSender;
        this.mailFrom = mailFrom;
    }

    // 1. CAMBIO PASSWORD CON CLIENTE AUTENTICATO

    @Transactional
    public void changePassword(
            String authenticatedEmail,
            ChangePasswordRequest request
    ) {
        CustomerCredentials credentials = credentialsRepository
                .lockByEmail(authenticatedEmail)
                .filter(CustomerCredentials::isEnabled)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED,
                        "Credenziali non valide"
                ));

        if (!passwordEncoder.matches(
                request.currentPassword(),
                credentials.getPasswordHash()
        )) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Password corrente non valida"
            );
        }

        validateNewPassword(request.newPassword());

        if (passwordEncoder.matches(
                request.newPassword(),
                credentials.getPasswordHash()
        )) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "La nuova password deve essere diversa"
            );
        }

        credentials.changePasswordHash(
                passwordEncoder.encode(request.newPassword())
        );

        // Invalida gli eventuali codici di recupero esistenti.
        jdbcTemplate.update(
                """
                DELETE FROM customer_password_reset_tokens
                WHERE customer_id = ?
                """,
                credentials.getCustomerId()
        );
    }

    // 2. RICHIESTA DI RECUPERO PASSWORD

    @Transactional
    public void requestReset(ForgotPasswordRequest request) {

        String email = request.email()
                .trim()
                .toLowerCase(Locale.ROOT);

        // Risposta uniforme anche per indirizzi inesistenti.
        CustomerCredentials credentials = credentialsRepository
                .lockByEmail(email)
                .orElse(null);

        if (credentials == null || !credentials.isEnabled()) {
            return;
        }

        String token = generateToken();
        String tokenHash = hashToken(token);

        // Un nuovo codice sostituisce quello precedente.
        jdbcTemplate.update(
                """
                INSERT INTO customer_password_reset_tokens
                    (customer_id, token_hash, expires_at)
                VALUES (
                    ?,
                    ?,
                    CURRENT_TIMESTAMP + INTERVAL '30 minutes'
                )
                ON CONFLICT (customer_id)
                DO UPDATE SET
                    token_hash = EXCLUDED.token_hash,
                    expires_at = EXCLUDED.expires_at,
                    used_at = NULL,
                    created_at = CURRENT_TIMESTAMP
                """,
                credentials.getCustomerId(),
                tokenHash
        );

        SimpleMailMessage message = new SimpleMailMessage();

        message.setFrom(mailFrom);
        message.setTo(email);
        message.setSubject(
                "VallaBank - Recupero password"
        );

        message.setText(
                "Codice per reimpostare la password VallaBank:\n"
                + token
                + "\nIl codice scade tra 30 minuti."
        );

        mailSender.send(message);
    }

    // 3. CONFERMA DEL RECUPERO PASSWORD

    @Transactional
    public void resetPassword(ResetPasswordRequest request) {

        String token = request.token();

        if (token == null ||
                !token.matches("[A-Za-z0-9_-]{43}")) {
            throw invalidToken();
        }

        validateNewPassword(request.newPassword());

        String tokenHash = hashToken(token);

        // Primo controllo: individuiamo il proprietario del token.
        List<UUID> customerIds = jdbcTemplate.query(
                """
                SELECT customer_id
                FROM customer_password_reset_tokens
                WHERE token_hash = ?
                """,
                (rs, rowNumber) ->
                        rs.getObject("customer_id", UUID.class),
                tokenHash
        );

        if (customerIds.isEmpty()) {
            throw invalidToken();
        }

        UUID customerId = customerIds.getFirst();

        // Blocchiamo prima le credenziali del cliente.
        CustomerCredentials credentials = credentialsRepository
                .lockByCustomerId(customerId)
                .filter(CustomerCredentials::isEnabled)
                .orElseThrow(this::invalidToken);

        // Poi rileggiamo il token con lock,
        // per gestire richieste concorrenti.
        List<ResetTokenRow> rows = jdbcTemplate.query(
                """
                SELECT token_hash, expires_at, used_at
                FROM customer_password_reset_tokens
                WHERE customer_id = ?
                FOR UPDATE
                """,
                (rs, rowNumber) -> new ResetTokenRow(
                        rs.getString("token_hash"),
                        rs.getObject(
                                "expires_at",
                                OffsetDateTime.class
                        ),
                        rs.getObject(
                                "used_at",
                                OffsetDateTime.class
                        )
                ),
                customerId
        );

        if (rows.isEmpty()) {
            throw invalidToken();
        }

        ResetTokenRow row = rows.getFirst();

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        if (!row.tokenHash().equals(tokenHash)
                || row.usedAt() != null
                || !row.expiresAt().isAfter(now)) {
            throw invalidToken();
        }

        if (passwordEncoder.matches(
                request.newPassword(),
                credentials.getPasswordHash()
        )) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "La nuova password deve essere diversa"
            );
        }

        // Aggiornamento della password.
        credentials.changePasswordHash(
                passwordEncoder.encode(request.newPassword())
        );

        // Consumo del token: una sola volta.
        int updated = jdbcTemplate.update(
                """
                UPDATE customer_password_reset_tokens
                SET used_at = ?
                WHERE customer_id = ?
                  AND token_hash = ?
                  AND used_at IS NULL
                """,
                now,
                customerId,
                tokenHash
        );

        if (updated != 1) {
            throw invalidToken();
        }
    }

    // 4. METODI PRIVATI DI SUPPORTO

    private void validateNewPassword(String password) {
        if (password == null
                || password.isBlank()
                || password.length() < 12
                || password.length() > 72
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "La password deve avere almeno 12 caratteri "
                    + "e non superare 72 byte UTF-8"
            );
        }
    }

    private String generateToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);

        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(bytes);
    }

    private String hashToken(String token) {
        try {
            MessageDigest digest =
                    MessageDigest.getInstance("SHA-256");

            return HexFormat.of().formatHex(
                    digest.digest(
                            token.getBytes(StandardCharsets.US_ASCII)
                    )
            );
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(
                    "SHA-256 non disponibile", ex
            );
        }
    }

    private ResponseStatusException invalidToken() {
        return new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Codice di recupero non valido o scaduto"
        );
    }

    private record ResetTokenRow(
            String tokenHash,
            OffsetDateTime expiresAt,
            OffsetDateTime usedAt
    ) {}
}
