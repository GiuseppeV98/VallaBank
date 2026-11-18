
package com.vallabank.backend.customer;

import com.vallabank.backend.account.AccountResponse;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/me")
public class CustomerDashboardController {

    private final CustomerDashboardService dashboardService;

    public CustomerDashboardController(
            CustomerDashboardService dashboardService
    ) {
        this.dashboardService = dashboardService;
    }

    @GetMapping
    public ResponseEntity<CustomerProfileResponse> getMyProfile(
            Authentication authentication
    ) {
        return ResponseEntity.ok(
                dashboardService.getMyProfile(
                        authentication.getName()
                )
        );
    }

    @GetMapping("/accounts")
    public ResponseEntity<List<AccountResponse>> getMyAccounts(
            Authentication authentication
    ) {
        return ResponseEntity.ok(
                dashboardService.getMyAccounts(
                        authentication.getName()
                )
        );
    }
}
