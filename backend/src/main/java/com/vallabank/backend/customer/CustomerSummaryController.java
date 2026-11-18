
package com.vallabank.backend.customer;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/me/summary")
public class CustomerSummaryController {

    private final CustomerSummaryService summaryService;

    public CustomerSummaryController(
            CustomerSummaryService summaryService
    ) {
        this.summaryService = summaryService;
    }

    @GetMapping
    public ResponseEntity<CustomerSummaryResponse> getMySummary(
            Authentication authentication
    ) {

        CustomerSummaryResponse response =
                summaryService.getMySummary(
                        authentication.getName()
                );

        return ResponseEntity.ok(response);
    }
}
