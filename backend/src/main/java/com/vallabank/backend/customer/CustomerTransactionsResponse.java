
package com.vallabank.backend.customer;

import java.util.List;

public record CustomerTransactionsResponse(
        List<CustomerTransactionResponse> transactions,
        int page,
        int size,
        long totalElements,
        int totalPages
) {}
