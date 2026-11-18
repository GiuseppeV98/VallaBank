
package com.vallabank.backend.customer;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/me/transactions")
public class CustomerActivityController {

    private final CustomerActivityService activityService;

    public CustomerActivityController(
            CustomerActivityService activityService
    ) {
        this.activityService = activityService;
    }

    @GetMapping
    public ResponseEntity<CustomerTransactionsResponse>
            getMyTransactions(

            Authentication authentication,

            @RequestParam(defaultValue = "0")
            int page,

            @RequestParam(defaultValue = "20")
            int size
    ) {

        CustomerTransactionsResponse response =
                activityService.getMyTransactions(
                        authentication.getName(),
                        page,
                        size
                );

        return ResponseEntity.ok(response);
    }
}
