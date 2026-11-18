
package com.vallabank.backend.customer;

import com.vallabank.backend.account.AccountResponse;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.UUID;

@RestController
@RequestMapping("/api/me/accounts")
public class CustomerAccountOpeningController {

    private final CustomerAccountOpeningService openingService;

    public CustomerAccountOpeningController(
            CustomerAccountOpeningService openingService
    ) {
        this.openingService = openingService;
    }

    @PostMapping
    public ResponseEntity<AccountResponse> openAccount(
            Authentication authentication,
            @RequestHeader("Idempotency-Key")
            UUID idempotencyKey
    ) {

        var result = openingService.openAccount(
                authentication.getName(),
                idempotencyKey
        );

        if (!result.created()) {
            return ResponseEntity.ok(result.account());
        }

        URI location = URI.create(
                "/api/accounts/" + result.account().id()
        );

        return ResponseEntity
                .created(location)
                .body(result.account());
    }
}
