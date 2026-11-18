
package com.vallabank.backend.account;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Locale;

@Component
public class DemoIbanGenerator {

    private static final String DEMO_ABI = "00000";
    private static final String DEMO_CAB = "00000";

    private static final int[] ODD_VALUES = {
            1, 0, 5, 7, 9,
            13, 15, 17, 19, 21
    };

    private final JdbcTemplate jdbcTemplate;

    public DemoIbanGenerator(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public String nextDemoIban() {

        Long sequenceNumber = jdbcTemplate.queryForObject(
                "SELECT nextval('demo_account_number_seq')",
                Long.class
        );

        if (sequenceNumber == null) {
            throw new IllegalStateException(
                    "Impossibile generare il numero del conto"
            );
        }

        String accountNumber = String.format(
                Locale.ROOT,
                "%012d",
                sequenceNumber
        );

        return buildIban(
                DEMO_ABI,
                DEMO_CAB,
                accountNumber
        );
    }

    static String buildIban(
            String abi,
            String cab,
            String accountNumber
    ) {

        if (abi == null || !abi.matches("[0-9]{5}")
                || cab == null || !cab.matches("[0-9]{5}")
                || accountNumber == null
                || !accountNumber.matches("[0-9]{12}")) {

            throw new IllegalArgumentException(
                    "Coordinate di conto non valide"
            );
        }

        // BBAN senza CIN: 5 + 5 + 12 = 22 caratteri.
        String body = abi + cab + accountNumber;

        // CIN nazionale italiano.
        char cin = calculateCin(body);

        String bban = cin + body;

        // Calcolo dei due check digit internazionali.
        int remainder = mod97(bban + "IT00");
        int checkDigits = 98 - remainder;

        return String.format(
                Locale.ROOT,
                "IT%02d%s",
                checkDigits,
                bban
        );
    }

    private static char calculateCin(String body) {

        int sum = 0;

        for (int i = 0; i < body.length(); i++) {

            int digit = body.charAt(i) - '0';

            // Le posizioni si contano a partire da 1.
            if (i % 2 == 0) {
                sum += ODD_VALUES[digit];
            } else {
                sum += digit;
            }
        }

        return (char) ('A' + (sum % 26));
    }

    private static int mod97(String text) {

        int remainder = 0;

        for (int i = 0; i < text.length(); i++) {

            char character = text.charAt(i);

            if (character >= '0' && character <= '9') {

                remainder = (
                        remainder * 10 + character - '0'
                ) % 97;

            } else if (character >= 'A' && character <= 'Z') {

                int value = character - 'A' + 10;

                remainder = (
                        remainder * 100 + value
                ) % 97;

            } else {
                throw new IllegalArgumentException(
                        "Carattere IBAN non valido"
                );
            }
        }

        return remainder;
    }
}
