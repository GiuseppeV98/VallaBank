
package com.vallabank.backend.account;

import com.vallabank.backend.customer.Customer;
import com.vallabank.backend.customer.CustomerRepository;
import com.vallabank.backend.security.AccountOwnershipGuard;

import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.UUID;

@Service
public class AccountService {

    private final AccountRepository accountRepository;
    private final CustomerRepository customerRepository;
    private final AccountOwnershipGuard ownershipGuard;

    public AccountService(
            AccountRepository accountRepository,
            CustomerRepository customerRepository,
            AccountOwnershipGuard ownershipGuard
    ) {
        this.accountRepository = accountRepository;
        this.customerRepository = customerRepository;
        this.ownershipGuard = ownershipGuard;
    }

    public Account createAccount(UUID customerId, String iban) {

        ownershipGuard.requireProvisioningAccess();

        if (accountRepository.existsByIban(iban)) {
            throw new DuplicateIbanException();
        }

        Customer customer = customerRepository.findById(customerId)
                .orElseThrow(CustomerNotFoundException::new);

        Account account = new Account(customer, iban);

        return accountRepository.save(account);
    }

    public Optional<Account> getAccountById(UUID id) {

        Optional<Account> account = accountRepository.findById(id);

        if (account.isPresent()) {
            ownershipGuard.requireAccountOwner(id);
        }

        return account;
    }
}
