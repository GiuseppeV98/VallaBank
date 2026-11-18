
package com.vallabank.backend.account;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/me/accounts")
public class AccountReconciliationController {

    private final AccountReconciliationService service;

    public AccountReconciliationController(
            AccountReconciliationService service
    ) {
        this.service = service;
    }

    @GetMapping("/{accountId}/reconciliation")
    public ResponseEntity<AccountReconciliationResponse>
            reconcileAccount(
            @PathVariable UUID accountId
    ) {

        AccountReconciliationResponse response =
                service.reconcile(accountId);

        return ResponseEntity.ok(response);
    }
}
