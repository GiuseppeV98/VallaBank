
package com.vallabank.backend.customer;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record CustomerTransactionResponse(
        UUID transactionId,
        UUID accountId,
        String iban,
        String type,
        BigDecimal amount,
        BigDecimal balanceAfter,
        OffsetDateTime createdAt,
        UUID transferId
) {}
