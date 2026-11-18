
package com.vallabank.backend.customer;

import java.util.UUID;

public record CustomerProfileResponse(
        UUID id,
        String firstName,
        String lastName,
        String email
) {}
