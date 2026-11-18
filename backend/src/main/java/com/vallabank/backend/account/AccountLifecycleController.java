
package com.vallabank.backend.account;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/me/accounts")
public class AccountLifecycleController {

    private final AccountLifecycleService lifecycleService;

    public AccountLifecycleController(
            AccountLifecycleService lifecycleService
    ) {
        this.lifecycleService = lifecycleService;
    }

    @PostMapping("/{accountId}/block")
    public ResponseEntity<Void> blockAccount(
            @PathVariable UUID accountId
    ) {

        lifecycleService.blockAccount(accountId);

        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{accountId}/unblock")
    public ResponseEntity<Void> unblockAccount(
            @PathVariable UUID accountId
    ) {

        lifecycleService.unblockAccount(accountId);

        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{accountId}/close")
    public ResponseEntity<Void> closeAccount(
            @PathVariable UUID accountId
    ) {

        lifecycleService.closeAccount(accountId);

        return ResponseEntity.noContent().build();
    }
}
