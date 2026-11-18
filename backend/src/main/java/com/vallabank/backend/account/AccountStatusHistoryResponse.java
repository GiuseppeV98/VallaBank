
package com.vallabank.backend.account;

import java.util.List;

public record AccountStatusHistoryResponse(
        List<AccountStatusEventResponse> events,
        int page,
        int size,
        long totalElements,
        int totalPages
) {}
