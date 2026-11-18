
package com.vallabank.backend.customer;

import com.vallabank.backend.account.Account;
import com.vallabank.backend.account.AccountRepository;
import com.vallabank.backend.account.AccountResponse;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
public class CustomerDashboardService {

    private final CustomerRepository customerRepository;
    private final AccountRepository accountRepository;

    public CustomerDashboardService(
            CustomerRepository customerRepository,
            AccountRepository accountRepository
    ) {
        this.customerRepository = customerRepository;
        this.accountRepository = accountRepository;
    }

    @Transactional(readOnly = true)
    public CustomerProfileResponse getMyProfile(String email) {

        Customer customer = customerRepository
                .findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "Cliente non disponibile"
                ));

        return new CustomerProfileResponse(
                customer.getId(),
                customer.getFirstName(),
                customer.getLastName(),
                customer.getEmail()
        );
    }

    @Transactional(readOnly = true)
    public List<AccountResponse> getMyAccounts(String email) {

        return accountRepository
                .findAllByOwnerEmail(email)
                .stream()
                .map(this::toAccountResponse)
                .toList();
    }

    private AccountResponse toAccountResponse(Account account) {

        return new AccountResponse(
                account.getId(),
                account.getCustomer().getId(),
                account.getIban(),
                account.getAccountType(),
                account.getCurrency(),
                account.getBalance(),
                account.getStatus()
        );
    }
}
