
package com.vallabank.backend.customer;

import java.math.BigDecimal;

public record CurrencyBalanceResponse(
        String currency,
        int accounts,
        BigDecimal totalBalance
) {}
