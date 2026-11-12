
package com.vallabank.backend.security;

import com.vallabank.backend.account.Account;
import com.vallabank.backend.account.AccountRepository;
import com.vallabank.backend.customer.Customer;
import com.vallabank.backend.customer.CustomerRepository;

import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
public class AccountOwnershipGuard {

    private final CustomerRepository customerRepository;
    private final AccountRepository accountRepository;

    public AccountOwnershipGuard(
            CustomerRepository customerRepository,
            AccountRepository accountRepository
    ) {
        this.customerRepository = customerRepository;
        this.accountRepository = accountRepository;
    }

    @Transactional(readOnly = true)
    public void requireAccountOwner(UUID accountId) {

        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Account not found"
                ));

        requireCustomerOwner(account.getCustomer().getId());
    }

    @Transactional(readOnly = true)
    public void requireCustomerOwner(UUID customerId) {

        Authentication authentication =
                SecurityContextHolder.getContext()
                        .getAuthentication();

        if (customerId == null
                || authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {

            throw accessDenied();
        }

        Customer authenticatedCustomer = customerRepository
                .findByEmail(authentication.getName())
                .orElseThrow(this::accessDenied);

        if (!authenticatedCustomer.getId().equals(customerId)) {
            throw accessDenied();
        }
    }

    public void requireProvisioningAccess() {

        throw new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "Customer and account creation is not available"
        );
    }

    private ResponseStatusException accessDenied() {

        return new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "Access denied"
        );
    }
}
