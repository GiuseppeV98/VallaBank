
package com.vallabank.backend.account;

import java.math.BigDecimal;
import java.util.UUID;

public record AccountReconciliationResponse(
        UUID accountId,
        String currency,
        String accountStatus,
        long movementCount,
        BigDecimal totalCredits,
        BigDecimal totalDebits,
        BigDecimal calculatedBalance,
        BigDecimal recordedBalance,
        BigDecimal difference,
        boolean consistent
) {}
