
package com.vallabank.backend.account;

import java.time.OffsetDateTime;

public record AccountStatusEventResponse(
        long id,
        String oldStatus,
        String newStatus,
        OffsetDateTime occurredAt
) {}
