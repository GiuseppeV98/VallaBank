
package com.vallabank.backend.security;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/onboarding")
public class CustomerOnboardingController {

    private final CustomerOnboardingService onboardingService;

    public CustomerOnboardingController(
            CustomerOnboardingService onboardingService
    ) {
        this.onboardingService = onboardingService;
    }

    @PostMapping("/register")
    public ResponseEntity<Void> register(
            @Valid @RequestBody RegisterCustomerRequest request
    ) {
        onboardingService.register(request);

        return ResponseEntity.accepted().build();
    }

    @PostMapping("/activate")
    public ResponseEntity<Void> activate(
            @Valid @RequestBody ActivateCustomerRequest request
    ) {
        onboardingService.activate(request.token());

        return ResponseEntity.noContent().build();
    }
}
