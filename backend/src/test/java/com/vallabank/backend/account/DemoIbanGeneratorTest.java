
package com.vallabank.backend.account;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DemoIbanGeneratorTest {

    @Test
    void matchesKnownItalianIbanExample() {

        String iban = DemoIbanGenerator.buildIban(
                "05428",
                "11101",
                "000000123456"
        );

        assertEquals(
                "IT60X0542811101000000123456",
                iban
        );
    }

    @Test
    void demoIbanHasCorrectLengthAndCheckDigits() {

        String iban = DemoIbanGenerator.buildIban(
                "00000",
                "00000",
                "000000000001"
        );

        assertEquals(27, iban.length());
        assertTrue(iban.startsWith("IT"));

        assertTrue(
                new IbanValidator().isValid(iban, null)
        );
    }

    @Test
    void rejectsInvalidAccountCoordinates() {

        assertThrows(
                IllegalArgumentException.class,
                () -> DemoIbanGenerator.buildIban(
                        "123",
                        "00000",
                        "000000000001"
                )
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> DemoIbanGenerator.buildIban(
                        "00000",
                        "00000",
                        "INVALID"
                )
        );
    }
}
