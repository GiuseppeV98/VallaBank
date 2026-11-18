
package com.vallabank.backend.account;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/me/accounts")
public class AccountStatusHistoryController {

    private final AccountStatusHistoryService historyService;

    public AccountStatusHistoryController(
            AccountStatusHistoryService historyService
    ) {
        this.historyService = historyService;
    }

    @GetMapping("/{accountId}/status-history")
    public ResponseEntity<AccountStatusHistoryResponse>
            getStatusHistory(

            @PathVariable UUID accountId,

            @RequestParam(defaultValue = "0")
            int page,

            @RequestParam(defaultValue = "20")
            int size
    ) {

        AccountStatusHistoryResponse response =
                historyService.getHistory(
                        accountId,
                        page,
                        size
                );

        return ResponseEntity.ok(response);
    }
}
