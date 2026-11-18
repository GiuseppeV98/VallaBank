
package com.vallabank.backend.customer;

import java.util.List;

public record CustomerSummaryResponse(
        int accountsCount,
        int activeAccounts,
        List<CurrencyBalanceResponse> balancesByCurrency
) {}
