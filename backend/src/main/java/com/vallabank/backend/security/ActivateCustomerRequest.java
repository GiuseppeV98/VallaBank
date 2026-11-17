
package com.vallabank.backend.security;

import jakarta.validation.constraints.NotBlank;

public record ActivateCustomerRequest(

        @NotBlank
        String token

) {}
